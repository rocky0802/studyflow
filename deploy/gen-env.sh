#!/usr/bin/env bash
# 生成 studyflow-deploy/.env（幂等：已存在则跳过，避免覆盖已用的 MODEL_ENCRYPTION_KEY）
set -euo pipefail
cd "$(dirname "$0")"

if [ -f .env ]; then
  echo "ENV_EXISTS_SKIP"
  exit 0
fi

PW_DB="$(openssl rand -hex 16)"
PW_ROOT="$(openssl rand -hex 16)"
ENC_KEY="$(openssl rand -base64 32 | tr -d '\n')"

umask 077
cat > .env <<EOF
MYSQL_DATABASE=studyflow
MYSQL_USER=studyflow
MYSQL_PASSWORD=${PW_DB}
MYSQL_ROOT_PASSWORD=${PW_ROOT}
MODEL_ENCRYPTION_KEY=${ENC_KEY}
FRONTEND_URL=http://127.0.0.1:13000
EOF
chmod 600 .env
echo "ENV_CREATED len_key=${#ENC_KEY}"
