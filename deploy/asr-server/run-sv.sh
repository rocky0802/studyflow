#!/usr/bin/env bash
# SenseVoice-Small（sherpa-onnx int8）转写服务，OpenAI 兼容 /v1/audio/transcriptions
# 默认端口 17863（17862 是早期 httptools 实例，已废弃）
#
# 必须显式用 --http h11：Java HttpClient 会带 h2c 升级头，
# uvicorn 默认的 httptools 解析器会把这类请求的 body 丢掉，后端会收到 422 missing file。
cd "$(dirname "$0")" || exit 1
export SV_THREADS="${SV_THREADS:-8}"
exec "$HOME/asr-sv-venv/bin/python" -m uvicorn sensevoice_main:app \
  --host 0.0.0.0 --port "${SV_PORT:-17863}" --http h11 --log-level warning >> "$HOME/asr-sv.log" 2>&1
