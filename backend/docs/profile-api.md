# Personal Center API

All endpoints below require the existing `Authorization: Bearer <session-token>` header. Responses use the project's `{ success, data }` envelope.

## Profile

- `GET /api/users/me`
- `PATCH /api/users/me` with `username` and `bio`
- `POST /api/users/me/avatar` as multipart field `file`
- `DELETE /api/users/me/avatar`
- `GET /api/users/me/statistics`

Avatar uploads are decoded, dimension-checked, resized to a maximum 512px edge, and stored below `PROFILE_STORAGE_DIRECTORY` or `AVATAR_DIRECTORY`. The database contains only the generated file key.

## Learning And Security

- `GET|PUT /api/users/me/learning-profile`
- `POST /api/users/me/password/change`
- `GET /api/users/me/sessions`
- `DELETE /api/users/me/sessions/{id}`
- `GET /api/users/me/login-history?page=1&pageSize=5`
- `POST /api/users/me/email/verification-code`
- `POST /api/users/me/email/verify`
- `POST /api/users/me/email/change/request`
- `POST /api/users/me/email/change/confirm`

Password changes revoke other sessions. Email challenges are hashed, expire after ten minutes, and are rate limited. Email delivery requires `SMTP_HOST` and `SMTP_FROM`.

## Data Management

- `POST /api/users/me/data/export`
- `GET /api/users/me/data/export/{id}`
- `GET /api/users/me/data/export/{id}/download`
- `POST /api/users/me/data/delete`
- `POST /api/users/me/deletion/request`
- `POST /api/users/me/deletion/confirm`

Exports are scoped to the authenticated user and expire after 24 hours. Conversation cleanup is connected to the existing `chat_conversations` table. OCR, recordings, notes, knowledge base and scheduled-task cleanup remain unavailable until those modules expose their persistent tables.

QQ binding remains intentionally unavailable until the QQ Bot callback can verify a platform identity. The API returns `501 QQ_BINDING_UNAVAILABLE` instead of claiming a binding succeeded.
