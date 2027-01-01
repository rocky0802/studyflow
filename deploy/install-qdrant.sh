#!/usr/bin/env bash
set -Eeuo pipefail

INSTALL_DIR="${QDRANT_INSTALL_DIR:-$HOME/docker/qdrant}"
SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
COMPOSE_SOURCE="${QDRANT_COMPOSE_SOURCE:-${SCRIPT_DIR}/compose.qdrant.yml}"
ENV_FILE="${INSTALL_DIR}/.env"
die() { printf 'ERROR: %s\n' "$*" >&2; exit 1; }
validate_bind() {
  [[ "$1" == 127.0.0.1 ]] && return
  [[ "${QDRANT_LAN_ACCESS_CONFIRMED:-}" == 1 && "$1" == "${QDRANT_BIND_IP:-}" ]] ||
    die 'confirm the Docker-aware LAN allowlist and set QDRANT_BIND_IP explicitly'
  [[ "$1" =~ ^(10\.[0-9]{1,3}|192\.168|172\.(1[6-9]|2[0-9]|3[01]))\.[0-9]{1,3}\.[0-9]{1,3}$ ]] ||
    die 'only loopback or a private IPv4 address is supported'
  ip -4 -o addr show | awk '{split($4,a,"/"); print a[1]}' | grep -Fx "$1" >/dev/null ||
    die 'QDRANT_BIND_IP must be assigned to this host'
}
for command in docker openssl curl ss sed df awk realpath; do
  command -v "$command" >/dev/null || die "missing command: $command"
done
docker compose version >/dev/null 2>&1 || die "Docker Compose v2 is required"
[[ -f "$COMPOSE_SOURCE" ]] || die "compose file not found: $COMPOSE_SOURCE"
[[ -f "$SCRIPT_DIR/verify-qdrant.sh" ]] || die 'keep verify-qdrant.sh next to this script'
[[ "$INSTALL_DIR" == /* ]] || die 'QDRANT_INSTALL_DIR must be an absolute path'
mkdir -p "$INSTALL_DIR"
if [[ ! -f "$ENV_FILE" ]]; then
  generated_key="${QDRANT_API_KEY:-$(openssl rand -hex 32)}"
  requested_ip="${QDRANT_BIND_IP:-127.0.0.1}"
  [[ "$generated_key" =~ ^[A-Za-z0-9_-]{32,}$ ]] || die 'invalid QDRANT_API_KEY'
  validate_bind "$requested_ip"
  (umask 077; set -o noclobber; cat >"$ENV_FILE" <<EOF
QDRANT_BIND_IP=${requested_ip}
QDRANT_DATA_DIR=${INSTALL_DIR}/storage
QDRANT_API_KEY=${generated_key}
EOF
  )
fi
chmod 600 "$ENV_FILE"
read_setting() { sed -n "s/^$1=//p" "$ENV_FILE"; }
api_key="$(read_setting QDRANT_API_KEY)"
bind_ip="$(read_setting QDRANT_BIND_IP)"
data_dir="$(read_setting QDRANT_DATA_DIR)"
bind_ip="${bind_ip:-127.0.0.1}"
data_dir="${data_dir:-$INSTALL_DIR/storage}"
[[ "$api_key" =~ ^[A-Za-z0-9_-]{32,}$ && "$api_key" != replace-with-a-long-random-secret ]] ||
  die "$ENV_FILE must contain one real QDRANT_API_KEY (at least 32 letters, digits, underscores or hyphens)"
validate_bind "$bind_ip"
[[ "$data_dir" == /* && "$data_dir" != *$'\n'* ]] || die 'QDRANT_DATA_DIR must be one absolute path'
echo 'Preflight: existing containers, ports, and disks'
docker ps --format 'table {{.Names}}\t{{.Image}}\t{{.Ports}}'
df -h "$INSTALL_DIR"
existing="$(docker ps -a --format '{{.Names}} {{.Image}}')"
conflict="$(awk '$1 != "studyflow-qdrant" && $2 ~ /(^|\/)qdrant\/qdrant([:@]|$)/ {print $1}' <<<"$existing")"
[[ -z "$conflict" ]] || die "another Qdrant container exists: $conflict"
listeners="$(ss -H -lnt 'sport = :6333')"
if grep -q '^studyflow-qdrant ' <<<"$existing"; then
  current_dir="$(docker inspect -f '{{index .Config.Labels "com.docker.compose.project.working_dir"}}' studyflow-qdrant)"
  current_mount="$(docker inspect -f '{{range .Mounts}}{{if eq .Destination "/qdrant/storage"}}{{.Type}}:{{.Source}}{{end}}{{end}}' studyflow-qdrant)"
  [[ "$current_dir" == "$(realpath "$INSTALL_DIR")" && "$current_mount" == "bind:$(realpath -m "$data_dir")" ]] ||
    die 'existing studyflow-qdrant has another Compose directory or storage mount; inspect it without recreating it'
else
  [[ -z "$listeners" ]] || die 'TCP 6333 is already listening; investigate before installing'
fi
if [[ ! -d "$data_dir" ]]; then (umask 077; mkdir -p "$data_dir"); fi
if [[ ! "$COMPOSE_SOURCE" -ef "$INSTALL_DIR/compose.yml" ]]; then cp "$COMPOSE_SOURCE" "$INSTALL_DIR/compose.yml"; fi
compose=(docker compose --env-file "$ENV_FILE" -f "$INSTALL_DIR/compose.yml")
# Make Compose use the same validated values as the health probe.
export QDRANT_BIND_IP="$bind_ip" QDRANT_DATA_DIR="$data_dir" QDRANT_API_KEY="$api_key"
"${compose[@]}" config --quiet
"${compose[@]}" up -d --wait --wait-timeout 120
"${compose[@]}" ps
QDRANT_URL="http://${bind_ip}:6333" bash "$SCRIPT_DIR/verify-qdrant.sh"
