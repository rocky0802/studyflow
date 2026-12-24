# 学习笔记接口

所有接口使用当前登录用户，不信任请求体中的 `user_id`。

## 笔记

- `GET /api/notes?filter=all&keyword=&sort=updated&page=1&pageSize=30`
- `GET /api/notes/{id}`
- `POST /api/notes`
- `PATCH /api/notes/{id}`，必须携带详情中的 `version`
- `POST /api/notes/{id}/duplicate`
- `DELETE /api/notes/{id}`，移入回收站
- `POST /api/notes/{id}/restore`
- `DELETE /api/notes/{id}/permanent`
- `DELETE /api/notes/trash`
- `GET /api/notes/trash`
- `GET /api/notes/statistics`
- `GET /api/notes/{id}/versions`
- `POST /api/notes/{id}/versions/{versionId}/restore`
- `GET /api/notes/{id}/export?format=md|txt`

列表返回摘要，不返回正文。正文详情返回 `content`、`contentFormat`、`version`、`tags`。更新使用版本号乐观锁，版本不匹配返回 `409 NOTE_VERSION_CONFLICT`。

## 文件夹和标签

- `GET /api/note-folders`
- `POST /api/note-folders`
- `PATCH /api/note-folders/{id}`
- `DELETE /api/note-folders/{id}`
- `GET /api/note-tags`
- `POST /api/note-tags`
- `PATCH /api/note-tags/{id}`
- `DELETE /api/note-tags/{id}`

## 数据库

Flyway `V6__notes_module.sql` 创建笔记、文件夹、标签、标签关联和历史版本表。普通删除只设置 `deleted_at`，永久删除在数据库级联清理标签关联和版本记录。自动保存按版本号进行乐观锁校验，并以 5 分钟间隔保存历史快照。AI 接口复用现有模型服务，通过 SSE 返回结果，不会直接覆盖笔记。
