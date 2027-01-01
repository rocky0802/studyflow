#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../deploy"
umask 077
set -C
if [[ -e .env || -L .env ]]; then
  echo 'deploy/.env already exists. Keep the existing keys.' >&2
  exit 1
fi
command -v openssl >/dev/null
config=()
while IFS= read -r line || [[ -n "$line" ]]; do
  line="${line%$'\r'}"
  case "$line" in
    MYSQL_ROOT_PASSWORD=|DB_PASSWORD=|QDRANT_API_KEY=) line+="$(openssl rand -hex 32)" ;;
    MODEL_ENCRYPTION_KEY=|MAIL_CREDENTIAL_ENCRYPTION_KEY=) line+="$(openssl rand -base64 32)" ;;
  esac
  config+=("$line")
done < .env.example
printf '%s\n' "${config[@]}" > .env
echo 'Created deploy/.env. Back it up securely before starting StudyFlow.'
