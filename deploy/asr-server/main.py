"""OpenAI 兼容的本地语音转写服务（faster-whisper）。

只实现 StudyFlow 需要的最小面：POST /v1/audio/transcriptions + GET /health。
模型在启动时预加载，首次启动会从 HF 镜像拉取权重。
"""
import io
import os
import tempfile
import threading

from fastapi import FastAPI, File, Form, HTTPException, UploadFile

MODEL_NAME = os.environ.get("WHISPER_MODEL", "large-v3")
DEVICE = os.environ.get("WHISPER_DEVICE", "cuda")
COMPUTE = os.environ.get("WHISPER_COMPUTE", "float16")
DOWNLOAD_ROOT = os.environ.get("WHISPER_DOWNLOAD_ROOT", os.path.expanduser("~/asr-models"))

app = FastAPI(title="StudyFlow ASR")
_model = None
_lock = threading.Lock()


def load_model():
    global _model
    if _model is None:
        from faster_whisper import WhisperModel
        _model = WhisperModel(MODEL_NAME, device=DEVICE, compute_type=COMPUTE, download_root=DOWNLOAD_ROOT)
    return _model


@app.on_event("startup")
def warmup():
    try:
        load_model()
        print(f"[asr] model {MODEL_NAME} ready on {DEVICE}/{COMPUTE}", flush=True)
    except Exception as error:  # 服务仍然起来，便于从 /health 观察错误
        print(f"[asr] model load failed: {type(error).__name__}: {error}", flush=True)


@app.get("/health")
def health():
    return {"status": "ok" if _model is not None else "loading", "model": MODEL_NAME, "device": DEVICE}


@app.post("/v1/audio/transcriptions")
async def transcriptions(
    file: UploadFile = File(...),
    model: str = Form("whisper-1"),
    language: str = Form(None),
    response_format: str = Form("json"),
    temperature: str = Form("0"),
):
    payload = await file.read()
    if not payload:
        raise HTTPException(status_code=400, detail="empty audio")
    suffix = os.path.splitext(file.filename or "audio.webm")[1] or ".webm"
    handle, path = tempfile.mkstemp(suffix=suffix)
    try:
        with os.fdopen(handle, "wb") as stream:
            stream.write(payload)
        with _lock:
            segments, info = load_model().transcribe(
                path,
                language=(language or None),
                beam_size=5,
                vad_filter=True,
                condition_on_previous_text=False,
            )
            collected = []
            collected_segments = []
            for segment in segments:
                if segment.text.strip():
                    collected.append(segment.text.strip())
                collected_segments.append(
                    {"start": segment.start, "end": segment.end, "text": segment.text}
                )
        text = " ".join(collected).strip()
        if response_format == "text":
            return text
        result = {"text": text, "language": info.language, "duration": info.duration}
        if response_format == "verbose_json":
            result["segments"] = collected_segments
        return result
    finally:
        try:
            os.unlink(path)
        except OSError:
            pass
