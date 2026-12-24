#!/bin/bash
# StudyFlow ASR 服务启动脚本（OpenAI 兼容，端口 17860）
export HF_ENDPOINT=https://hf-mirror.com
export HF_HUB_DISABLE_TELEMETRY=1
export LD_LIBRARY_PATH="$HOME/asr-venv/lib/python3.10/site-packages/nvidia/cudnn/lib:/usr/local/cuda-12.2/lib64:${LD_LIBRARY_PATH:-}"
export WHISPER_MODEL="${WHISPER_MODEL:-large-v3}"
export WHISPER_DEVICE="${WHISPER_DEVICE:-cuda}"
export WHISPER_COMPUTE="${WHISPER_COMPUTE:-float16}"
cd "$HOME/asr-server" || exit 1
exec "$HOME/asr-venv/bin/uvicorn" main:app --host 0.0.0.0 --port 17860 --workers 1
