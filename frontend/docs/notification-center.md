# StudyFlow 统一消息中心

## 部署

1. 备份数据库，使用项目已有 Flyway 流程随后端启动升级至 `V19__unified_notifications.sql`。不要把 `schema*.sql` 叠加到已迁移的库上。V19 保留 V5 消息及其阅读时间，在用户偏好表增加 `notification_options`，扩充消息表、投递任务表和邮箱 INBOX 水位。旧的 `email_notification=1` 不代表已授权邮件外发。
2. 前端 `VITE_API_BASE_URL=/api`，Vite 的 `VITE_BACKEND_URL` 指向后端。无需 `VITE_NOTIFICATION_MODE`、轮询变量或额外消息中间件。生产环境参照 `deploy/nginx-studyflow-api.conf`，保留 `/api` 和 Authorization，关闭缓冲、压缩与缓存，读取超时应超过 20 秒心跳。单实例运行；多实例之间没有共享实时广播总线。
3. 公网域名及公网 IP 必须使用覆盖实际访问地址的有效 HTTPS 证书，在反向代理拒绝公网明文 API 请求。通知客户端允许 localhost、回环及 RFC1918 IPv4 内网 HTTP；只有在可信网络中使用。浏览器桌面提醒要求安全上下文、当前设备授权和页面在线。未使用 Service Worker、Web Push 或 VAPID。
4. 站内消息不需要第三方密钥。邮件使用邮件收发中保存的发件账户，沿用 `MAIL_CREDENTIAL_ENCRYPTION_KEY` 和 `MAIL_ALLOWED_SERVER_HOSTS` 的既有配置，不要更换已有密钥。在个人中心验证本人收件邮箱，进入「系统设置 → 通知设置」选择发件账户并明确开启邮件。账户状态来自最后一次同步或连接检查。点击测试并确认后会真正提交邮件，单用户每 10 分钟最多 3 次。不会向任意未验证地址试发。

## API

统一使用 `Authorization: Bearer …`，不将凭证放入 URL。JSON 返回 `ApiResponse`，SSE 使用 `text/event-stream`。所有记录和设置都以当前登录账号为准。

| 方法 | 路径 | 参数或效果 |
|---|---|---|
| GET | `/api/notifications` | `page`、`pageSize`（默认 1 / 10，最大 100）、`type`、`level`、`read`、`keyword`，时间及 ID 降序 |
| GET | `/api/notifications/summary`、`/api/notifications/statistics`、`/api/notifications/unread-count` | 全局计数，不随筛选变化 |
| GET | `/api/notifications/{id}` | 正文、关联对象可用性、受控站内路径、邮件状态 |
| PATCH | `/api/notifications/{id}/read`、`/api/notifications/{id}/unread` | 单条阅读状态 |
| POST 或 PATCH | `/api/notifications/read-all` | 仅修改未读记录 |
| POST | `/api/notifications/batch-read`、`batch-unread`、`batch-delete` | `{ "ids": ["…"] }`，1 至 100 条，混入非本人 ID 整批失败 |
| DELETE | `/api/notifications/{id}`、`/api/notifications/read`、`/api/notifications/all?confirm=true` | 单条、所有已读、全部，软删除且保留去重键，不删除业务数据 |
| GET | `/api/notifications/stream` | `ready`、`heartbeat`、`notification.created/updated/deleted/preferences`；断开重连后重新查询，失败每 30 秒轮询 |
| GET、PUT | `/api/notification-preferences` | 查询、合并更新；`events` 键及展示名称见返回的 `labels` |
| PATCH | `/api/notification-preferences/channels`、`events`、`quiet-hours` | 与 PUT 同样的局部设置对象，例如 `{ "events": { "INDEXED": false } }` |
| POST | `/api/notification-preferences/reset` | 恢复账号默认通知偏好，保留历史消息 |
| GET | `/api/notification-channels/status` | 本人邮箱、机器人及其记录的连接状态、已验证收件地址、QQ 主动消息可用性 |
| POST、GET | `/api/notification-channels/test`、`/api/notification-channels/test/{id}` | POST `{ "channel": "email" }` 返回任务 ID；GET 查询实际状态。浏览器测试在设备本地执行 |

## 链路和边界

后端 `com.studyflow.notification`：`controller` 解析请求，`NotificationService` 和 `service/PreferenceService` 接口由 `service/impl` 实现，`NotificationMapper` 与 `mapper` 使用 MyBatis-Plus / MyBatis；`entity`、`dto`、`vo` 分开。业务模块只发布 `event/Notice`。`listener/NotificationListener` 用事务保存点写入消息及邮件任务；上层事务回滚则一同回滚。没有上层事务的事件使用独立短事务。`service/NotificationStream` 在提交后通知当前账号的在线客户端；`task/EmailWorker` 在事务外领取已提交任务。事件入库本身失败会记录脱敏警告，不回滚核心业务；未入库的事件没有额外持久化重放源。

前端 `src/modules/notification` 中的 Pinia store 统一管理消息、最近五条、未读角标、连接与偏好；`MainLayout.vue` 负责会话切换和注销清理。`settings/components/NotificationPreferences.vue` 直接保存服务端偏好。消息中心不使用演示数据；测试夹具仅位于 `tests/fixtures`。默认显示时区 `Asia/Shanghai`，存储时间为 Instant，免打扰为用户时区的左闭右开区间，可跨午夜。只为新建事件提示，连接恢复不重播桌面提醒。

| 来源 | 实际处理 |
|---|---|
| 知识库、OCR | 文档解析、知识库图像/扫描件视觉识别、索引写入完成和失败；多份资料成功合并汇总，失败可单独查看。仅解析不代表可检索 |
| AI 对话 | 流式生成耗时至少 60 秒后完成、实际图像生成/编辑完成或失败、对话音频转录结果。普通同步对话、取消、模型测试请求不报生成成功 |
| 定时任务 | 用户明确设置的学习提醒、任务执行成功、失败、认证错误、连续三次失败。按任务条件和渠道与全局偏好取交集，自动任务同类事件按 5 分钟窗口聚合 |
| 邮箱 | IMAP 同步时只提醒新增 INBOX UID，首轮及 UIDVALIDITY 变化重设水位。发送失败、连接/认证异常可站内提醒。不转发邮件正文、附件或邮件类事件至 SMTP |
| 模型及 QQ | 模型认证、额度、持续失败和恢复；QQ 官方网关认证、重复重连及恢复。按对象和类型 10 分钟窗口去重。连续计数在进程内，不跨服务重启 |
| 安全 | 密码修改、邮箱验证/更换、QQ 解绑即使关闭站内通知仍保留记录。免打扰仍然有效 |

投递与已读独立。`PENDING`、`RETRY_WAITING` 重启后继续处理，领取后为 `SENDING`；重新校验账号状态、事件偏好、收件地址版本、静默期和有效期。普通提醒 1 小时、其他消息 12 小时过期，过期为 `SKIPPED`，关闭或变更目的地为 `CANCELLED`。明确未连接可在 1、5 分钟后重试；明确拒绝为 `FAILED`，超时或发送中断无法确认结果为 `UNKNOWN`，不自动重发。`SENT` 仅表示 SMTP 接受，不证明已送达或阅读。

**尚不可用**：QQ 当前只有被动回复链路，未验证主动权限和接收对象绑定，不能测试或发送主动 QQ 通知。独立智能录音总结、独立 OCR 批次、独立学习计划到期、系统公告、可信异常登录没有对应服务端事件，不根据本地界面或兴趣标签推断。不会在浏览器关闭后提醒。

## 验证入口

后端 `AiChatIntegrationTest`（启用 `-Dstudyflow.ui.integration=true` 可运行 Vue + Tomcat 联调）、`NotificationMigrationTest`、`MySqlMigrationTest`。后者需要显式配置独立 MySQL 测试环境。前端运行 `npm run typecheck`、`npm run build` 和 `node --test --test-timeout=30000 'tests/*.test.mjs'`。本地夹具不能代替真实 SMTP、QQ 或公网证书验证。
