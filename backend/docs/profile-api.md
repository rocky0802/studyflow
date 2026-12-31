# Personal Center API

The `/api/users/me` endpoints require the existing `Authorization: Bearer <session-token>` header and take the user from the session, not the request body. JSON API responses use the project's `{ success, data }` envelope.

## Password Recovery

Both endpoints are available without a session. Successful responses have no body.

- `POST /api/auth/password-reset/request` with `{ email }` returns **202 Accepted** when queued, not proof of delivery. Unknown, inactive, unverified and rate-limited accounts receive the same response. Only active accounts with a verified address can receive a code. Missing mail configuration or a full queue returns 503.
- `POST /api/auth/password-reset/confirm` with `{ email, code, newPassword }` returns **204 No Content** after changing the password and revoking all sessions. Sign in again. The new password must have at least 8 characters and fit in 72 UTF-8 bytes.

Delivery requires `SMTP_HOST` and `SMTP_FROM`. Reset requests are limited per account to one issuance per minute and five per hour. The six-digit code is stored as a hash, expires after ten minutes and is invalidated after five failed attempts, replacement, password change or email change. The recovery queue is in memory; if delivery fails or the service restarts, request a new code after the cooldown. Never log the code or password.

## Profile

- `GET /api/users/me`
- `PATCH /api/users/me` with `username` and `bio`
- `POST /api/users/me/avatar` as multipart field `file`
- `DELETE /api/users/me/avatar`
- `GET /api/users/me/statistics`
- `GET /api/users/me/data/statistics`

Avatar uploads are decoded, dimension-checked, resized to a maximum 512px edge, and stored below `PROFILE_STORAGE_DIRECTORY` or `AVATAR_DIRECTORY`. The database contains only the generated file key. The profile edit action opens the existing personal form; avatar and name updates use the shared profile store.

The regular profile PATCH updates only name and bio; school, major and education stage belong to the learning profile. Email uses the verified email-change flow below. Personal statistics reuse the workspace study-time and completed-todo queries. Data statistics count conversations, knowledge bases and documents, non-deleted notes and non-deleted scheduled tasks for the current account. `ocr` counts the subset of knowledge documents with `source_type='OCR'`, not standalone recognition history. `recordings` is null on the server; the UI counts audio actually stored in this browser for the current account.

## Learning And Security

- `GET|PUT /api/users/me/learning-profile`
- `POST /api/users/me/password/change`
- `GET /api/users/me/sessions`
- `DELETE /api/users/me/sessions/{id}`
- `DELETE /api/users/me/sessions/others`
- `GET /api/users/me/login-history?page=1&pageSize=5`
- `POST /api/users/me/email/verification-code`
- `POST /api/users/me/email/verify`
- `POST /api/users/me/email/change/request`
- `POST /api/users/me/email/change/confirm`

`GET /api/users/me/learning-profile` returns the authenticated user's profile, or an empty form with `personalizationEnabled: false`. `PUT` replaces the form, including consent (omitted means off); it does not accept an owner override. Empty optional text and `dailyTargetMinutes: null` clear stored values. The API uses the existing Flyway V2 table with one row per user; no new migration is required.

Saving consent permits the current chat provider to receive education level, major, grade, directions, goals and description, study time and periods, knowledge level, styles and tutoring preferences. School and account fields are excluded. Do not enter credentials in free text. Saving consent as false stops new profile injection but cannot retract prior requests or erase personal details already present in conversations.

Password changes and successful email changes revoke all sessions, including the current one. Verifying the existing email address updates the profile without signing out. Email challenges are hashed, expire after ten minutes, and are rate limited. Email delivery requires `SMTP_HOST` and `SMTP_FROM`.

`GET|PUT /api/settings/learning` reads or saves account learning preferences. It includes `dailyGoalMinutes` (5-600, in increments of 5), teaching style, summary detail, output format, review time and the automatic knowledge-point and suggestion switches. Save/reset operations check the revision; `POST /api/settings/learning/reset?revision=...` restores defaults. The workspace reads the daily goal; it is never treated as actual time. Learning chat and supported summary/generation paths consume prompt preferences. Review preview and creation accept the Beijing-time default for new `review` tasks with no explicit `runTime`; changing the preference neither creates nor edits reminders.

`GET /api/settings/memory`, `PUT /api/settings/memory/enabled`, `PUT /api/settings/memory/summary`, `POST /api/settings/memory/refresh?version=...` and `DELETE /api/settings/memory?version=...` are the separate memory management API. Disabling memory stops new injection; clearing it removes the stored summary, not the original conversation messages or prompts already delivered. Learning profile consent, memory consent and ordinary conversation context are separate. See [learning-memory.md](learning-memory.md) for details.

## Data Management

- `POST /api/users/me/data/export`
- `GET /api/users/me/data/export/{id}`
- `GET /api/users/me/data/export/{id}/download`
- `POST /api/users/me/data/delete`
- `POST /api/users/me/deletion/request`
- `POST /api/users/me/deletion/confirm`

JSON exports accept `conversations`, `notes`, `knowledge` and `tasks`, limited to the authenticated user, and expire after 24 hours. They include document source types and exclude soft-deleted notes and tasks. This is not a file backup. Each section is limited to 100 rows and approximately 400 KB, with up to 8,000 characters per message, note body or extracted document text. Inspect `truncatedSections` for clipped sections. System password, token, API key and mailbox credential fields are not selected; user-entered text is not a secret redaction boundary.

The bulk cleanup API only accepts `type=conversations`, `scope=all`, `confirmation=DELETE_CONVERSATIONS`. It handles up to 100 conversations per request, skips live generations, reports remaining records and does not delete independent notes. Browser recording cleanup is local only: after two confirmations, the UI removes saved audio and its chunks from IndexedDB and updates the current account's recording index. Manage imported OCR documents in the knowledge base.

Account deactivation takes two steps. Send `{ currentPassword }` to `/api/users/me/deletion/request`, then `{ requestId, confirmation: '注销账号' }` to `/api/users/me/deletion/confirm` from the same session within five minutes. A running QQ bot or a claimed scheduled task causes HTTP 409 and rolls back confirmation. On success (HTTP 204), the account is disabled pending further processing, all sessions are revoked, scheduled tasks are paused, QQ is unbound and QQ notifications are disabled. This does not erase learning data or local recordings.

## Personal QQ Binding

- `GET /api/users/me/bindings/qq/bots` lists the current user's official bots with `botId`, `botName`, `available` and an optional `reason`. Availability requires a live gateway and private chat.
- `POST /api/users/me/bindings/qq/code?botId=...` returns `code`, `command`, `botId`, `botName`, `expiresAt` and `serverNow`. Omit `botId` only when exactly one bot is available. Send the full command in a private QQ message to that bot. Never log the command or code.
- `GET /api/users/me/bindings/qq/status` returns `bound` or `unbound` in `data.status`. The dialog checks every five seconds while the code is valid.
- `DELETE /api/users/me/bindings/qq` removes the binding, disables QQ notifications and returns HTTP 204.

The single-use code expires after five minutes, ten incorrect attempts, replacement or process restart. Only an official private message with the matching bot, AppID and sender OpenID can complete binding. The resulting association persists in `studyflow_user_bindings`; it does not grant permission to send proactive messages.
