# StudyFlow Qdrant deployment

## Current status

The application integration is implemented and the isolated knowledge tests pass. The Ubuntu host was not changed in this session: SSH to `192.168.1.211:22` is reachable, but the configured `jing` account returned `Permission denied (publickey,password)`. The database password supplied in chat was not used as an SSH password.

From Windows, `6333` and `6334` time out. This does not prove that no Qdrant container exists. The `2026-12-30 13:03` backend logs show 39 saved chunks followed by `NO_QDRANT`: the running backend did not have `QDRANT_URL` and had not yet attempted an Embedding or Qdrant request.

## Server deployment

Use the repository on Ubuntu or transfer `compose.qdrant.yml`, `install-qdrant.sh`, and `verify-qdrant.sh` together. From the repository root run:

```bash
cd /path/to/studyflow
QDRANT_INSTALL_DIR=/home/jing/docker/qdrant bash deploy/install-qdrant.sh
```

The script:

- keeps Qdrant at `qdrant/qdrant:v1.16.3`;
- refuses to proceed on detected Qdrant or TCP 6333 conflicts, and refuses to replace an existing `studyflow-qdrant` with an incompatible storage mount;
- stores vectors under `/home/jing/docker/qdrant/storage`;
- creates a random API key only in `/home/jing/docker/qdrant/.env` when no environment file exists;
- waits for health, checks authenticated and unauthenticated collection access, and enables automatic restart and JSON log rotation;
- does not modify MySQL, New API, 1Panel, or existing application data.

Only HTTP 6333 is published; the Java backend does not use gRPC. The default is `127.0.0.1:6333` on Ubuntu. Use an SSH tunnel from Windows to avoid opening another port on the LAN. If direct LAN access is required, first configure a Docker-aware source allowlist for the backend host (for example `DOCKER-USER` on an iptables-based Docker setup) and test that other sources are blocked. Docker-published ports can bypass ordinary UFW input rules. Do not expose Qdrant through a public reverse proxy. Set `QDRANT_BIND_IP=192.168.1.211` in the server `.env` and run the installer with `QDRANT_LAN_ACCESS_CONFIRMED=1` only after this review.

## Backend configuration

On Windows, keep this tunnel running while using StudyFlow (requires a working SSH login):

```powershell
ssh -N -o ExitOnForwardFailure=yes -L 127.0.0.1:16333:127.0.0.1:6333 jing@192.168.1.211
```

In the ignored `backend/.env`, set:

```dotenv
QDRANT_URL=http://127.0.0.1:16333
QDRANT_API_KEY=<the value from the Ubuntu .env>
```

For an approved direct LAN setup, use `QDRANT_URL=http://192.168.1.211:6333` instead. Transfer the key privately; do not paste it into chat or put it in frontend variables. Restart the Windows Java backend from `backend/` so it loads `.env`, then choose **Reindex** on the existing document. Refreshing the browser alone will not retry an old index job.

## Verification

On Ubuntu:

```bash
QDRANT_URL=http://127.0.0.1:6333 \
QDRANT_API_KEY="$(sed -n 's/^QDRANT_API_KEY=//p' /home/jing/docker/qdrant/.env)" \
bash deploy/verify-qdrant.sh
```

The backend creates collections lazily after the first real embedding response. Collection names include the model route key and the returned vector dimension, and use Cosine distance. Each point contains user, knowledge base, document, chunk, index version, file name, page, section, model, content hash and timestamps. MySQL remains the source of truth for text and permissions.

The real-server acceptance still requires a test account, an enabled Qwen embedding model, a chat model, the SSH access above, and authorization to create and clean an isolated test knowledge base. Those tests were not claimed as passed here.
