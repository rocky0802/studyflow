# 定时任务后端接口

所有接口使用现有 Bearer JWT，会从当前会话取得 `user_id`，请求体中的用户 ID 不参与授权。

## 任务

- `GET /api/tasks?search=&type=&status=&page=1&pageSize=10`
- `POST /api/tasks`
- `GET /api/tasks/{id}`
- `PUT /api/tasks/{id}`
- `DELETE /api/tasks/{id}`
- `PATCH /api/tasks/{id}/status`，请求体 `{ "enabled": true }`
- `POST /api/tasks/{id}/enable`
- `POST /api/tasks/{id}/pause`
- `POST /api/tasks/{id}/run`
- `POST /api/tasks/{id}/duplicate`
- `POST /api/tasks/batch`，请求体 `{ "ids": [], "action": "enable|pause|delete" }`

创建和更新使用前端 `ScheduledTask` 字段。调度支持 `once`、`interval`、`daily`、`weekly`、`monthly`、`cron`。Cron 使用 Spring 六字段格式。`nextRunAt` 由服务端按 `timezone` 重新计算。

## 调度和记录

- `POST /api/tasks/cron/validate`
- `POST /api/tasks/schedule/preview`
- `GET /api/tasks/calendar?from=<ISO>&to=<ISO>`，范围最多 93 天，最多返回 1000 个事件
- `GET /api/tasks/statistics`
- `GET /api/tasks/executions?search=&status=`
- `GET /api/tasks/executions/{executionId}`
- `POST /api/tasks/executions/{executionId}/retry`
- `GET /api/tasks/templates`

立即执行返回 `executionId` 后异步执行。普通提醒写入 `studyflow_notifications`。AI 任务复用现有 `ModelService` 和模型客户端。QQ Bot 和暂未接入的学习数据执行器会记录明确失败状态。

## 持久化调度

Flyway `V5__scheduled_tasks.sql` 创建任务、执行日志、模板和站内通知表。应用启动后由 `TaskScheduler` 每 15 秒轮询到期任务，使用数据库条件更新领取触发，避免多实例重复触发。暂停会清空 `next_run_at`，恢复会按任务时区重新计算。一次性任务执行后标记 `COMPLETED`，周期任务跳过已错过时间并计算下一次触发。
