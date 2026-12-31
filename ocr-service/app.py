"""Local inference only. StudyFlow handles authentication and file ownership."""
from io import BytesIO
from threading import Lock

from fastapi import FastAPI, HTTPException, Query, Request
from PIL import Image, ImageOps, ImageDraw, ImageFont
from handwriting import read_notes
from rapidocr import ModelType, OCRVersion, RapidOCR
from starlette.concurrency import run_in_threadpool

app = FastAPI(docs_url=None, redoc_url=None, openapi_url=None)
busy = Lock()
engine = RapidOCR(params={
    "Det.ocr_version": OCRVersion.PPOCRV6,
    "Det.model_type": ModelType.SMALL,
    "Rec.ocr_version": OCRVersion.PPOCRV6,
    "Rec.model_type": ModelType.SMALL,
    "Det.limit_side_len": 736,
})


@app.get("/health")
def health():
    return {"engine": "pp-ocrv6-small", "selfTest": True}


def recognize(data: bytes, split_ratio: float | None = None, handwriting: bool = False):
    try:
        with Image.open(BytesIO(data), formats=["JPEG", "PNG", "WEBP"]) as image:
            if max(image.size) > 16384 or image.width * image.height > 16_000_000:
                raise HTTPException(413, "Image dimensions exceed limit")
            rgb = ImageOps.exif_transpose(image).convert("RGB")
    except (OSError, ValueError, Image.DecompressionBombError) as exc:
        raise HTTPException(400, "Invalid image") from exc

    # Coordinates refer to the edited image displayed in the workspace.
    edges = [0, rgb.width]
    if split_ratio is not None:
        cut = round(rgb.width * split_ratio)
        if not 0 < cut < rgb.width:
            raise HTTPException(400, "Split leaves an empty column")
        edges.insert(1, cut)

    blocks = []
    for left, right in zip(edges, edges[1:]):
        region = rgb if split_ratio is None else rgb.crop((left, 0, right, rgb.height))
        if handwriting:
            lines = read_notes(engine, region)
        else:
            # RapidOCR retains per-call options, including the handwriting settings.
            result = engine(region, use_cls=True, text_score=.5)
            lines = ((result.boxes[i], line, result.scores[i], False) for i, line in enumerate(result.txts or ()))
        for polygon, line, confidence, needs_review in lines:
            block = {
                "id": str(len(blocks)), "text": line, "confidence": float(confidence),
                "polygon": [{"x": float(x) + left, "y": float(y)} for x, y in polygon],
            }
            if needs_review:
                block["needsReview"] = True
            blocks.append(block)
    response = {
        "originalText": "\n".join(block["text"] for block in blocks),
        "imageWidth": rgb.width, "imageHeight": rgb.height, "blocks": blocks,
    }
    if blocks:
        response["confidence"] = sum(b["confidence"] for b in blocks) / len(blocks)
    if len(blocks) > 2048 or len(response["originalText"]) > 96000:
        raise HTTPException(413, "Too many lines")
    return response


def self_test():
    # Fail startup rather than advertising an engine that cannot read a bitmap.
    label = "Study 2026"
    sample = Image.new("RGB", (480, 112), "white")
    ImageDraw.Draw(sample).text((20, 16), label, fill="black", font=ImageFont.load_default(size=60))
    data = BytesIO()
    sample.save(data, "PNG")
    output = recognize(data.getvalue())
    if label.replace(" ", "") not in "".join(output["originalText"].split()):
        raise RuntimeError("PP-OCRv6 startup recognition test failed")


self_test()


@app.post("/recognize")
async def predict(request: Request, handwriting: bool = False, split_ratio: float | None = Query(None, ge=0.05, le=0.95)):
    if request.headers.get("content-type") != "application/octet-stream":
        raise HTTPException(415)
    if not busy.acquire(blocking=False):
        raise HTTPException(429, "OCR busy")
    try:
        data = bytearray()
        async for chunk in request.stream():
            if len(data) + len(chunk) > 20 * 1024 * 1024:
                raise HTTPException(413)
            data.extend(chunk)
        return await run_in_threadpool(recognize, data, split_ratio, handwriting)
    finally:
        busy.release()
