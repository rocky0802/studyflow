#!/bin/bash
# 正式版 StudyFlow ASR 服务（large-v3，端口 17861）
export HF_ENDPOINT=https://hf-mirror.com
export HF_HUB_DISABLE_TELEMETRY=1
export LD_LIBRARY_PATH="$HOME/asr-venv/lib/python3.10/site-packages/nvidia/cudnn/lib:/usr/local/cuda-12.2/lib64:${LD_LIBRARY_PATH:-}"
export WHISPER_MODEL="${WHISPER_MODEL:-large-v3}"
export WHISPER_DEVICE="${WHISPER_DEVICE:-cuda}"
export WHISPER_COMPUTE="${WHISPER_COMPUTE:-float16}"
cd "$HOME/asr-server" || exit 1
exec "$HOME/asr-venv/bin/uvicorn" main:app --host 0.0.0.0 --port "${ASR_PORT:-17861}" --workers 1
