#!/usr/bin/env bash
set -Eeuo pipefail
BASE_URL="${QDRANT_URL:-http://127.0.0.1:6333}"
API_KEY="${QDRANT_API_KEY:?Set QDRANT_API_KEY}"
[[ "$API_KEY" != *$'\n'* && "$API_KEY" != *$'\r'* ]] || exit 1
BASE_URL="${BASE_URL%/}"
curl -fsS --max-time 10 "${BASE_URL}/readyz" >/dev/null
printf 'api-key: %s\n' "$API_KEY" | curl -fsS --max-time 10 -H @- "${BASE_URL}/collections" >/dev/null
status="$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "${BASE_URL}/collections")"
if [[ "$status" != 401 && "$status" != 403 ]]; then
  printf 'Expected HTTP 401 or 403 without an API key, got %s\n' "$status" >&2
  exit 1
fi
echo "Qdrant health and API-key authentication passed."
