"""SenseVoice-Small (sherpa-onnx) 转写服务 —— OpenAI 兼容 /v1/audio/transcriptions。

设计要点：
- 纯 CPU 推理（int8 模型，24 核机器 RTF 约 0.05~0.1），不占 3090 显存；
- 用 imageio-ffmpeg 自带的 ffmpeg 解码任意格式（webm/opus、mp3、m4a、wav 都行），
  解决浏览器 MediaRecorder 录的 webm 在多数云端接口吃不下、且服务器没装系统 ffmpeg 的问题；
- 长音频（课堂录音动辄 40 分钟）用 silero VAD 切成 <=25s 的语音段再逐段识别，
  SenseVoice 本身是针对短句训练的，不切段直接喂长音频质量会崩；
- 对上层后端只暴露 OpenAI 兼容接口，与 faster-whisper 服务完全同构，改 env 即可互换。
"""
import os
import subprocess
import tempfile
import time

import numpy as np
import sherpa_onnx
from fastapi import FastAPI, File, Form, UploadFile
from fastapi.responses import JSONResponse

import imageio_ffmpeg

MODEL_DIR = os.environ.get("SV_MODEL_DIR", os.path.expanduser("~/asr-sv-models/sense-voice"))
MODEL = os.path.join(MODEL_DIR, "model.int8.onnx")
TOKENS = os.path.join(MODEL_DIR, "tokens.txt")
VAD_MODEL = os.path.join(MODEL_DIR, "silero_vad.onnx")
THREADS = int(os.environ.get("SV_THREADS", "8"))
MAX_SEG = float(os.environ.get("SV_MAX_SEG", "25"))
SAMPLE_RATE = 16000

print(f"[init] loading SenseVoice: {MODEL}", flush=True)
_t0 = time.time()
recognizer = sherpa_onnx.OfflineRecognizer.from_sense_voice(
    model=MODEL, tokens=TOKENS, num_threads=THREADS,
    use_itn=True, language="zh", debug=False,
)

vad_config = sherpa_onnx.VadModelConfig()
vad_config.silero_vad.model = VAD_MODEL
vad_config.silero_vad.threshold = 0.5
vad_config.silero_vad.min_silence_duration = 0.35
vad_config.silero_vad.min_speech_duration = 0.25
vad_config.silero_vad.max_speech_duration = MAX_SEG
vad_config.silero_vad.window_size = 512
vad_config.sample_rate = SAMPLE_RATE
print(f"[init] ready in {time.time() - _t0:.1f}s, threads={THREADS}", flush=True)

FFMPEG = imageio_ffmpeg.get_ffmpeg_exe()
app = FastAPI(title="StudyFlow SenseVoice ASR")


def decode_audio(path: str) -> np.ndarray:
    cmd = [FFMPEG, "-v", "error", "-i", path,
           "-f", "f32le", "-ac", "1", "-ar", str(SAMPLE_RATE), "-"]
    proc = subprocess.run(cmd, capture_output=True)
    if proc.returncode != 0:
        raise RuntimeError("decode failed: " + proc.stderr.decode("utf-8", "ignore")[:300])
    return np.frombuffer(proc.stdout, dtype=np.float32)


def _join(texts) -> str:
    out = ""
    tail_punct = "。！？，、；：,.!?;:"
    for t in texts:
        t = t.strip()
        if not t:
            continue
        if out and out[-1] not in tail_punct and t[0] not in tail_punct:
            out += "，"
        out += t
    return out


def _recognize(samples: np.ndarray) -> str:
    s = recognizer.create_stream()
    s.accept_waveform(SAMPLE_RATE, samples)
    recognizer.decode_stream(s)
    return s.result.text


def transcribe(samples: np.ndarray):
    dur = len(samples) / SAMPLE_RATE
    if dur <= MAX_SEG:
        return [{"start": 0.0, "end": dur, "text": _recognize(samples)}]

    vad = sherpa_onnx.VoiceActivityDetector(vad_config, buffer_size_in_seconds=300)
    segs, idx = [], 0
    while idx < len(samples):
        chunk = samples[idx: idx + 512]
        vad.accept_waveform(chunk)
        idx += 512
        while not vad.empty():
            seg = vad.front
            if len(seg.samples) > 0:
                segs.append({"start": seg.start / SAMPLE_RATE, "end": (seg.start + len(seg.samples)) / SAMPLE_RATE,
                             "text": _recognize(np.asarray(seg.samples, dtype=np.float32))})
            vad.pop()
    vad.flush()
    while not vad.empty():
        seg = vad.front
        if len(seg.samples) > 0:
            segs.append({"start": seg.start / SAMPLE_RATE, "end": (seg.start + len(seg.samples)) / SAMPLE_RATE,
                         "text": _recognize(np.asarray(seg.samples, dtype=np.float32))})
        vad.pop()
    return segs


@app.get("/health")
def health():
    return {"status": "ok", "model": "sensevoice-small-int8", "device": "cpu", "threads": THREADS}


@app.get("/v1/models")
def models():
    return {"object": "list", "data": [{"id": "sensevoice-small", "object": "model", "owned_by": "local"}]}


@app.post("/v1/audio/transcriptions")
async def transcriptions(file: UploadFile = File(...), model: str = Form(default="sensevoice-small"),
                         language: str = Form(default=None), response_format: str = Form(default="json"),
                         temperature: str = Form(default=None), prompt: str = Form(default=None)):
    raw = await file.read()
    suffix = os.path.splitext(file.filename or "audio.webm")[1] or ".webm"
    fd, path = tempfile.mkstemp(suffix=suffix)
    try:
        with os.fdopen(fd, "wb") as fh:
            fh.write(raw)
        t0 = time.time()
        samples = decode_audio(path)
        segs = transcribe(samples)
        text = _join([s["text"] for s in segs])
        print(f"[asr] {file.filename} {len(samples)/SAMPLE_RATE:.1f}s -> {len(segs)} segs, "
              f"{time.time()-t0:.1f}s, {len(text)} chars", flush=True)
        if response_format == "verbose_json":
            return JSONResponse({"task": "transcribe", "text": text,
                                 "duration": round(len(samples) / SAMPLE_RATE, 2),
                                 "segments": [{"id": i, "start": round(s["start"], 2), "end": round(s["end"], 2),
                                               "text": s["text"].strip()} for i, s in enumerate(segs)]})
        if response_format == "text":
            return text
        return {"text": text}
    finally:
        try:
            os.remove(path)
        except OSError:
            pass
