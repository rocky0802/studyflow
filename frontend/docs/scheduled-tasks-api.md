# 定时任务接口约定

定时任务页面默认使用 `localStorage` Mock 数据，适合开发和界面联调。设置 `VITE_TASKS_MODE=api` 后，模块会通过共享 `apiRequest` 调用后端接口。Mock 执行结果会明确写入“模拟执行完成。正式执行由后端调度服务负责”，不会在浏览器中启动定时器。

## 接口

| 方法 | 路径 | 请求或返回内容 |
| --- | --- | --- |
| GET | `/api/tasks` | `search`、`type`、`status`、`page`、`pageSize`，返回 `{ items, total }` |
| GET | `/api/tasks/statistics` | `{ all, enabled, paused, failed }` |
| GET | `/api/tasks/{id}` | 返回一个 `ScheduledTask` |
| POST | `/api/tasks` | 创建任务，返回保存后的 `ScheduledTask` |
| PUT | `/api/tasks/{id}` | 更新任务，返回保存后的 `ScheduledTask` |
| DELETE | `/api/tasks/{id}` | 删除任务，返回 204 |
| PATCH | `/api/tasks/{id}/status` | `{ enabled }`，返回任务 |
| POST | `/api/tasks/{id}/run` | 手动触发，返回 `TaskExecution` |
| POST | `/api/tasks/{id}/duplicate` | 返回复制后的任务 |
| GET | `/api/tasks/executions` | `search`、`status`、`from`、`to`，返回 `TaskExecution[]` |
| GET | `/api/tasks/executions/{id}` | 返回执行详情，输出内容不包含密钥或 Token |
| GET | `/api/tasks/templates` | 返回 `TaskTemplate[]` |
| POST | `/api/tasks/schedule/preview` | 接收任务调度配置，返回未来五个 ISO 8601 时间 |
| GET | `/api/tasks/calendar` | `from`、`to`，返回日历日期和任务 occurrence |
| POST | `/api/tasks/batch` | `{ ids, action }`，`action` 为 `enable`、`pause` 或 `delete` |

## 调度约定

`cronExpression` 使用 Spring 六字段格式，字段顺序为秒、分、时、日、月、周。`nextRunAt`、`lastRunAt`、`startedAt` 和 `finishedAt` 使用带时区的 ISO 8601 字符串。后端应根据 `timezone` 计算预览时间和真实下一次执行时间，并在任务暂停时返回空的 `nextRunAt`。

`qqbot` 和 `email` 通知渠道需要后端返回配置状态。未配置时前端保留任务设置并提示不可用，不生成发送成功记录。实时资讯模板需要后端提供联网检索能力后才可以执行。
