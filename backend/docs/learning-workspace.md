# 学习工作台：接入与验收

工作台复用项目的 Java 17、Spring Boot、MyBatis-Plus、JDBC、Flyway 和已有 Bearer 登录会话。服务端从 `CurrentUser` 获取用户，不接收客户端指定的用户归属。天气、AI 建议、机器人状态与首屏统计独立请求。

## 启动与排查

1. **先核对目标库并备份**。未设置 `DB_URL` 时，项目配置可能指向内网库。通过现有启动环境设置 `DB_URL`、`DB_USERNAME`、`DB_PASSWORD`，JDBC 使用 UTC。沿用原有 `MODEL_ENCRYPTION_KEY`，不要为工作台重新生成。没有新增必填环境变量。
2. MySQL 按根目录 README 使用 `utf8mb4` 和 `utf8mb4_unicode_ci`。迁移前可用下方前两条查询核对默认排序规则与 V18 的 `knowledge_document.id`；V23 的 `document_id` 继承数据库默认值，两者不兼容会导致外键创建失败。若不一致，先在副本验证，勿在业务库反复尝试迁移。
3. 在 `backend` 目录重新启动 `mvn spring-boot:run`，或重新构建并部署服务。Flyway 会执行尚未应用的迁移。检查启动日志和下方第三条查询，工作台相关版本应各有一条 `success=1` 的记录。勿重复手动建表，不要改写已执行的迁移或删除迁移历史。
4. 在 `frontend` 目录执行 `npm.cmd run dev`，或重新部署 `npm.cmd run build` 生成的静态资源。开发环境 `VITE_API_BASE_URL=/api`，`VITE_BACKEND_URL` 为后端根地址，不带 `/api`。生产环境反向代理保留 `/api` 前缀和 `Authorization` 请求头，公网使用 HTTPS。
5. 登录后查看浏览器网络面板，`GET /api/workspace/overview` 应返回当前账号的数据。404 先查后端包版本和代理路径，401 检查登录状态，500 先确认连库及迁移日志。建议显示“规则生成”时按错误提示排查。实际运行日志记录了 `DEFAULT_CHAT_MODEL_REQUIRED`，表明该次尝试没有解析到默认对话模型，不代表 API Key 无效。应在模型服务页面选定默认文本模型，再按提示重新生成；系统不会自行改用其他供应商。使用返回的 `X-Trace-ID` 对照 `studyflow-app.log` 和 `studyflow-ai.log`，不要把凭据放进日志或工单。

```sql
SELECT DATABASE(), @@collation_database, @@session.time_zone;
SELECT CHARACTER_SET_NAME, COLLATION_NAME FROM information_schema.columns
WHERE table_schema=DATABASE() AND table_name='knowledge_document' AND column_name='id';
SELECT version, script, success FROM flyway_schema_history
WHERE version IN ('23','26','28','42','43') ORDER BY installed_rank;
```

## 表与统计口径

V23 建立基础表和索引，V42 建立建议行动与待办的幂等关联，V43 给每日建议增加可空的 `data_version`。旧建议不回填版本，在满足刷新条件时更新。时间点存 UTC 毫秒，接口使用 ISO 8601；工作台按北京时间（`Asia/Shanghai`）划日，周一为每周起点。不会补造历史学习时长。

| 表 | 用途 |
| --- | --- |
| `learning_todo` | 计划时间、截止时间、完成状态、优先级、软删除和关联资源 |
| `learning_session` | 会话所有权、心跳序号、过期和结束状态 |
| `learning_interval` | 服务端确认的有效时段，按北京时间午夜拆分 |
| `learning_daily_suggestion` | 每位用户每天一条建议，保存生成尝试时间、数据版本和建议内容 |
| `learning_document_activity` | 文档、版本、活动类型联合去重；删除文档时级联移除 |
| `learning_suggestion_todo` | 以用户、日期、建议生成时间和行动索引为主键，记录已有待办 ID |

- 完成率按计划落在对应时段的有效待办计算，分母排除取消和删除项。没有计划时完成率为 `null`。实际完成数按 `completedAt` 统计，可能包含更早安排的任务。取消完成或删除会修正统计。逾期按截止时间和当前状态计算，不是独立写入状态。提醒与待办分开显示，定时任务执行成功或通知送达不算学习完成。
- 学习页面前台聚焦时，从有效交互开始计时，不采集输入内容。支持文档主动阅读（单次最多 15 分钟）和录音页面前台实际录制。每 15 秒发送心跳，交互空闲达到 30 秒停止；后台、失焦、离开路由或退出登录时停止或尝试结束。队列提交前再次核对登录态、路由和活跃性。服务器按账号持有一条租约，拒绝同时活跃的第二条会话（409），按序号去重；45 秒未心跳则过期，结束请求不补计。异常关闭可能损失最后一个未确认时段。
- 个人中心与工作台共用学习时长和任务完成统计。区间在查询周期边缘裁剪，工作台按真实秒数和每日目标计算进度，显示上限为 100%，实际学习时长不封顶。时长是应用内有效活动的估计，不是注意力测量。
- 从聊天用户消息、知识库文档上传及解析/OCR、未删除笔记的创建和最近编辑、成功处理的聊天音频附件及已完成待办聚合活动。活动不是完整审计日志，笔记多次编辑只保留最近编辑时间。趋势补齐零值日期，时长不会按活动条数折算。
- 建议使用实际学习时长、目标、待办、近期活动与内容标题、可复习知识点、学习偏好，以及各自授权后的档案和记忆；不发送笔记正文或原始文档。`AI` 表示模型生成，`GENERIC` 表示资料不足，`RULE` 表示规则降级，`DISABLED` 表示关闭自动且本次不生成。手动生成失败保留已有建议。建议从不自动写入学习待办。
- 建议按账号和日期存储，版本基于业务数据、15 分钟粒度的时长、偏好修订及默认模型。相同版本复用缓存；已有结果时自动更新最短间隔 5 分钟，手动生成及没有结果时的重试最短间隔 60 秒，单实例最多 4 个并发模型调用。

## 接口

统一前缀 `/api/workspace`，返回项目 `ApiResponse`。列表 `limit` 默认 20、范围 1 到 100，`offset` 默认 0。

| 方法 | 相对路径 | 参数 / 返回值 |
| --- | --- | --- |
| GET | `/overview` | 问候、今日进度、统计、今日前 20 项待办、7 日趋势、最近 5 条活动 |
| GET | `/statistics` | 本周与上周同期时长、文档状态、任务统计、连续学习天数 |
| GET | `/trends` | `days=7` 或 `30`；每日秒数、完成数、活动次数及周期总秒数 |
| GET | `/activities` | `limit`、`offset`，按时间倒序 |
| GET | `/daily-suggestion` | 读取缓存；只有启用自动建议时才自动生成 |
| POST | `/daily-suggestion/regenerate` | 主动重新生成 |
| POST | `/daily-suggestion/todos` | 传 `generatedAt` 和从 0 开始的 `actionIndex`，返回 `todoId`；同一行动重复提交返回同一 ID |
| GET | `/reminders` | `date=yyyy-MM-dd`，查询当日定时提醒，不修改待办 |
| GET | `/todos` | `date=yyyy-MM-dd` 默认今天；`overdue=true` 跨日期查已过截止时间的未完成项；支持分页 |
| POST | `/todos` | 创建待办，最小请求 `{"title":"复习笔记","priority":"NORMAL"}` |
| PUT | `/todos/{id}` | 编辑待办内容、优先级、计划和截止时间、资源关联 |
| PATCH | `/todos/{id}/status` | `{"status":"COMPLETED"}`，也可用 `OPEN`、`IN_PROGRESS`、`CANCELLED` |
| DELETE | `/todos/{id}` | 逻辑删除 |
| POST | `/sessions` | 创建学习会话 |
| POST | `/sessions/{id}/heartbeat` | `{"sequence":1,"active":true}`，序号从 1 递增 |
| POST | `/sessions/{id}/finish` | 结束会话，重复调用不追加时长 |

待办优先级为 `LOW`、`NORMAL`、`HIGH`。可传 `description`、`scheduledAt`、`dueAt`，截止时间不得早于计划时间。`sourceType` 与 `sourceId` 必须成对提交，支持 `NOTE`、`DOCUMENT`、`CHAT`、`SCHEDULED_TASK`，保存时校验资源归属。

## 文件与验证

- `backend/src/main/java/com/studyflow/workspace/`：`controller/WorkspaceController.java`、`dto/WorkspaceRequests.java`、`vo/WorkspaceViews.java`、`entity/LearningTodo.java`、`mapper/LearningTodoMapper.java`、`mapper/WorkspaceReadRepository.java`、`service/WorkspaceService.java`、`service/LearningTodos.java`、`service/LearningSessions.java`、`service/DailySuggestionService.java`。
- 后端接入点：`common/security/AiRequestFilter.java`、`common/ApiExceptionHandler.java`、`knowledge/task/KnowledgeWorker.java`。表结构：`backend/src/main/resources/db/migration/V23__learning_workspace.sql`。
- `frontend/src/modules/dashboard/`：`views/DashboardPage.vue`、`styles/dashboard.css`、`api/workspace.ts`、`components/WorkspaceTodos.vue`、`components/WorkspaceTrend.vue`、`utils/format.ts`、`composables/useLearningSession.ts`；在 `frontend/src/layouts/MainLayout.vue` 挂载学习计时。
- 后端测试：`AiChatIntegrationTest.java` 中的 `workspaceSessions`、`workspaceTodosAndIsolation`、`workspaceSuggestion` 及学习偏好相关用例使用 MockMvc、H2 和本机 HTTP 模型替身。覆盖待办变更和归属检查、心跳幂等与过期、活动聚合、模型请求内容、建议缓存与降级；`workspace/service/LearningCalendarTest.java` 使用固定时间验证北京时间跨日、跨周。
- 前端 `frontend/tests/workspace.test.mjs` 覆盖时间换算、写入失败、趋势切换和心跳顺序及路由变化。`node --test` 93 项通过，`npm.cmd run typecheck` 和 `npm.cmd run build` 通过。

**现场验收仍需执行**：在隔离 MySQL 上验证全新安装及旧库升级；用浏览器新增、刷新、完成、撤销待办，重启服务再次确认；双标签学习后对比时长；验证真实模型和内网 HTTP、公网 HTTPS 代理。这些未用实际部署环境验证。

**联动边界**：独立录音保存在浏览器 IndexedDB，不提供跨设备录音文件统计。独立 OCR 没有对应的后端活动记录或历史清理 API；知识库文档解析/OCR 是另一条已接入的链路。知识点的自动生成、失败状态和手动重试已接知识库文档；笔记总结使用总结偏好，但笔记、独立 OCR 和录音没有同样的自动知识点闭环。待办支持通过 API 指定关联资源，但页面没有通用资源选择器。
