# StudyFlow 智能体交付与部署说明

> 以下为 V32 历史说明。当前 V36 的模型兼容、邮件授权和部署步骤见 [专项修复说明](agent-repair.md)。

## 启用与试用

1. 备份 MySQL，在隔离环境先验证 Flyway 迁移至 V32，再部署配套的前后端。不要在已有库重复执行全量建表脚本。本次开发未操作实际部署库。
2. 在模型服务中选用实际支持流式工具调用的模型，协议选择 `OPENAI_CHAT_COMPLETIONS`，能力包含 `TOOL_CALLING`（工具调用）。标记能力不代表供应商一定兼容。公网应使用 HTTPS，反向代理需允许长连接并关闭 SSE 响应缓冲。
3. 登录真实后端，在 AI 智能对话输入栏选择「智能体」。默认「普通对话」不传 `agentMode`；「自动」在不支持工具调用的路由上回退普通对话；显式「智能体」会提示切换模型。演示和图片模式不展示该入口。
4. 先试「查询我本周的学习时长和已完成任务数」，再试「将刚才的统计整理成一篇学习笔记」。核对预览，确认后通过卡片打开笔记核实。可先拒绝一次，检查未写入。
5. 试用定时功能可输入「按我的时区，每周日 20:00 生成学习周报，连续 2 次，只保存笔记，不发邮件」。确认时核对执行时间、次数和范围，在定时任务页查看或撤销。

## 架构与现有模块

原有聊天链路已有用户认证、模型路由、偏好与记忆上下文、消息持久化、SSE 和停止生成能力。笔记、知识库、工作台、邮件、通知、机器人及调度已有独立业务服务。智能体复用这些服务及其归属检查，不通过模型生成 SQL，不提供任意 HTTP、文件系统或脚本执行工具。图片创作、联网搜索和提示词优化仍走已有入口。

`ChatService.prepare` 判断流式请求、模式和路由能力。`AgentOrchestrator` 在原系统上下文上加入工具使用规则、数据不可信规则与用户当地时间。第一轮只提供 `select_tools`，之后按所选模块提供工具及切换入口。模型可直接回答，也可多轮查询和写入；同一轮的多个调用按顺序执行。例：查询学习统计，切换到笔记模块，预览并确认保存，切换到调度模块，预览并确认提醒。每次切换也占用一步。

`ChatCompletionsAdapter` 发送 `tools`、`tool_choice=auto`，请求流式 `usage`。按索引拼接 `tool_calls` 参数并校验调用标识和结束原因，按原调用 ID 将 `tool` 结果送入下一轮。不会将普通文本中的伪工具调用当成指令。智能体对每轮文本先缓冲，只将无工具调用的最终回答送回聊天；步骤事件实时推送。普通对话保留原流式输出。未实现 Responses 等其他协议的智能体适配。

| Spring 配置键 | 默认值 | 含义 |
| --- | ---: | --- |
| `studyflow.agent.max-rounds` | 8 | 模型轮数，包含最终回答 |
| `studyflow.agent.max-steps` | 20 | 工具步骤数 |
| `studyflow.agent.timeout-seconds` | 480 | 整体执行时限，包含等待确认 |
| `studyflow.agent.max-tokens` | 64000 | 多轮预算，还受模型上下文与输出限制 |

每轮只累加真实上游 `usage`，缺报的字段不补零，缺失整轮时不显示虚构合计。上下文长度估算只用于控制预算。普通工具的准备或执行限时 30 秒，邮件和知识库为 90 秒，均受任务剩余时间限制。只有只读执行遇到临时数据库异常才退避重试，最多两次。

## 工具清单

下表按服务列出工具。只读调用不逐项确认，会把所需数据交给所选模型处理；选用外部供应商前应评估数据范围。所有非只读调用都经确认，周报授权后的固定执行另见下文。

| 服务 / 模块 | 只读或选择 | 需确认 |
| --- | --- | --- |
| `ToolRegistry` | `select_tools` | 无 |
| `NoteService` / `NotesService` | `search_notes`、`get_note`、`search_note_tags` | `create_note`、`append_note`、`update_note`、`delete_note`（回收站） |
| `KnowledgeService` | `list_knowledge_bases`、`list_documents`、`retrieve_document_chunks`、`get_document_processing_status` | `create_knowledge_base`、`delete_document`（含分块与索引） |
| `RetrievalService` + `KnowledgeService` | `search_knowledge_base`（文档、块号、可用页码） | 无 |
| `AttachmentService` + `KnowledgeService` | `list_attachments` | `add_document_to_knowledge_base`（仅当前消息附件，提交不代表索引完成） |
| `AttachmentService` | `list_recordings`、`get_recording_transcript` | 无 |
| `KnowledgeService` 的 OCR 来源文档 | `list_ocr_records`、`get_ocr_result` | 无 |
| `LearningPreferences` | `get_learning_preferences` | 无 |
| `WorkspaceService` | `get_weekly_learning_stats`、`get_learning_progress`、`list_learning_tasks` | 无 |
| `LearningTodos` + `LearningPreferences` | 无 | `create_learning_task`、`complete_learning_task` |
| `LearningMemory` + `LearningPreferences` | `get_memory_summary` | `save_user_memory`、`update_user_memory`、`delete_user_memory` |
| `NotificationService` | `list_notifications` | `mark_notification_read` |
| `BotService` | `get_qq_bot_status` | 无 |
| `MailService` | `list_mail_accounts`、`search_emails`、`get_email` | `sync_mail`、`mark_email_read`、`flag_email`、`send_email` |
| `ScheduledTaskService` + `LearningPreferences` | `list_scheduled_tasks`、`get_scheduled_task`、`get_task_executions` | `create_scheduled_task`、`pause_scheduled_task`、`resume_scheduled_task`、`delete_scheduled_task` |
| `ScheduledTaskService` + `WeeklyReportService` | 无 | `schedule_weekly_report`，执行时调用工作台、笔记和可选的邮件服务 |

## 权限、确认和异常处理

- 用户身份来自后端登录态，工具参数不能指定用户。注册表使用同一份字段定义生成 JSON Schema 并校验必填项、类型、长度、枚举、数组和范围，拒绝额外字段、重复键、尾随 JSON 及未开放工具。记忆模块受用户同意状态限制。
- 先准备操作预览，再等待本人批准。确认绑定用户、任务、步骤、确认 ID 和有效期（180 秒与剩余任务时限取短）。客户端只提交是否批准，不提交替换参数。数据库条件更新仅允许消费一次，单任务还会阻止相同工具和参数重复写入。新任务不是上次操作的幂等重试。
- 修改笔记、记忆、文档使用版本信息；完成待办时对照预览快照并锁行检查。邮件、网页、文档、OCR 和工具返回内容都不是授权。工具输出进行疑似凭证过滤和限长，含疑似凭证的写入被阻止。模式匹配不能识别所有隐私信息，不能代替权限控制。
- 已完成的跨服务写入不整体回滚。后续失败或中止时，如已有成功写入，状态为 `partial`；已提交但结果无法确认的写入优先标为 `uncertain`，先核实目标业务记录，不自动重放。拒绝、过期分别为 `rejected`、`expired`。停止阻止未开始的步骤，不能撤回已被外部服务接受的操作。

### 邮件

`search_emails` 查询本地已同步收件箱，可按未读过滤；获取新邮件先确认 `sync_mail`。账号工具只提供 ID、地址、默认标记与连接状态。仅读取邮件时，正文取限长纯文本。只要求起草时在回答中展示，不写入邮箱草稿箱。

`send_email` 要求本条用户消息明确包含每个收件人、抄送地址，去重并校验格式。预览列出发件人、收件人、抄送、主题、正文及无附件提示。「取消并编辑」先拒绝原请求，再将草稿放回输入框，重提后需重新确认。批准后复核发件账号，再调用 `MailService.send`。SMTP 接受不等于最终送达；本地落库失败或结果不明需核实发件箱，不自动重发。

### 定时与周报

学习待办不是后台提醒。站内提醒支持 `once`（指定日期且 `maxRuns=1`）、`daily`、`weekly`，按用户时区预览并在保存前复算。后台 `TaskScheduler` 轮询数据库，浏览器关闭不影响已创建的任务，后端及数据库需保持可用。

周报是限定范围的模板流程，不调用模型：每周日按授权时区和时间汇总本周学习统计及最多 10 篇更新笔记的标题与摘要，保存周报笔记，按设置站内通知，可选通过已连接邮箱发给该邮箱本人。授权 1 至 12 次，保留截止时间、范围和邮箱绑定。执行前复核授权、时区、账号、调度领取标识及本期时间，先占用本期再执行，不跨日补发。发送失败保留已保存的笔记并报告结果。可暂停、恢复或删除撤销；不允许复制、编辑、手工重跑周报。变更范围需重新授权。

## 接口与恢复

以下接口均需登录。步骤查询及确认沿用 `ApiResponse`，流式接口为 `text/event-stream`。

| 方法与路径 | 用途 |
| --- | --- |
| `POST /api/chat/stream` | 原聊天请求增加可选 `agentMode`：`normal`、`auto`、`agent` |
| `POST /api/chat/regenerate`、`POST /api/chat/messages/{id}/edit` | 重新生成、编辑后重新生成，支持相同模式 |
| `GET /api/chat/agent/{conversation}/steps` | 本人会话最近 500 步，按时间倒序，包括步骤状态、任务状态、摘要、资源 ID、卡片和仍有效的确认预览 |
| `POST /api/chat/agent/{task}/confirm/{id}` | `{"approve":true}` 批准，`{"approve":false}` 拒绝。接口成功仅表示决定已接收，执行结果看步骤 |
| `POST /api/chat/stop` | `{"taskId":"任务ID"}` 主动停止 |
| `GET /api/chat/conversations/{id}/generation?taskId=...` | 恢复生成状态，配合步骤查询使用 |

SSE 事件：`agent_started`、`agent_planning`、`tool_started`、`tool_confirmation_required`、`tool_progress`、`tool_completed`、`tool_failed`、`agent_completed`、`agent_cancelled`、`agent_failed`。事件包含 `taskId`、`conversationId`、`messageId`、`sequence`、`step`、`toolExecutionId`、`tool`、`status`、`timestamp`，不广播预览正文。前端根据事件刷新，生成期间约每 2.5 秒补查，按消息分组；切换会话清空旧预览并丢弃迟到响应。

浏览器断开不等于停止。后台执行与待确认参数在当前 JVM，刷新页面可恢复记录及仍有效的内存预览。多实例需将同一任务请求路由到原实例。进程重启不会恢复敏感参数或继续原写操作；失效任务清理时待确认失效，未结束步骤标记 `interrupted`，已批准且执行中的写入标记 `uncertain`。这不同于已成功创建并持久化的定时任务。

## 迁移与运维

- `V30__agent_executions.sql`：`agent_execution` 关联用户、会话、回答及轮次；`agent_tool_execution` 记录步骤、状态、摘要和资源；`agent_confirmation` 记录决定及时间，不存批准参数原文。
- `V31__agent_authorization.sql`：`agent_authorization` 记录周报范围、用户、时区、次数、邮箱及地址、到期、撤销和最近执行期次。邮箱地址属于业务数据，需限制数据库访问。
- `V32__agent_result_cards.sql`：步骤表新增可空 `result_json TEXT`。只持久化显式选择的卡片字段，超过 6000 字符不保存卡片；旧记录或损坏 JSON 回退到摘要。卡片可包含标题、短摘要或引用位置，不作为完整工具响应存档。
- `schema.sql`、`schema-h2.sql` 同步智能体结构。H2 定时测试另加载定时表及授权脚本，不能替代 MySQL 迁移验收。部署时确认 Flyway 历史无失败且已到 V32。
- 运行日志沿用 `logback-spring.xml` 和 `RuntimeFiles`，默认保留 5 天，控制台保留启动摘要。以 `taskId`、`conversationId`、步骤号关联 `decision`、`confirmation_closed`、`tool_completed`、`tool_failed`，结合状态、耗时、重试次数与异常定位。不要把正文、授权码或 API Key 加入日志。运行日志清理不删除聊天、笔记、邮件、步骤、授权或调度记录。

## 本次相关文件

下列为智能体功能涉及的文件，不包含工作区中其他历史开发变更。Java 路径相对 `backend/src/main/java/com/studyflow/`。

- 新增核心：`agent/AgentController.java`、`agent/AgentOrchestrator.java`、`agent/AgentStore.java`、`agent/ToolRegistry.java`、`agent/BusinessTools.java`、`agent/MailTools.java`、`agent/ScheduleTools.java`、`tasks/WeeklyReportService.java`。
- 聊天与协议接入：`chat/dto/ChatDtos.java`、`chat/service/ChatService.java`、`chat/stream/GenerationTask.java`、`chat/repository/ChatRepository.java`、`model/client/AiModelClient.java`、`model/adapter/ChatCompletionsAdapter.java`。
- 业务接入：`notes/NoteService.java`、`notes/NotesService.java`、`tasks/ScheduledTaskService.java`、`workspace/service/LearningTodos.java`、`attachment/service/AttachmentService.java`、`attachment/service/impl/AttachmentServiceImpl.java`、`knowledge/service/KnowledgeService.java`、`knowledge/service/impl/KnowledgeServiceImpl.java`。
- 数据：`backend/src/main/resources/db/migration/` 下上述 V30、V31、V32 及 `backend/src/main/resources/` 下两份 schema。
- 前端聊天（`frontend/src/modules/chat/`）：新增 `components/AgentSteps.vue`、`composables/useAgentSteps.ts`；接入 `api/chat.api.ts`、`components/ChatComposer.vue`、`views/ChatPage.vue`、`composables/useRemoteChatConversations.ts`、`composables/useDemoChatConversations.ts`。
- 前端调度（`frontend/src/modules/tasks/`）：`types/tasks.ts`、`components/TaskFormDrawer.vue`、`components/ExecutionDetailDrawer.vue`、`views/ScheduledTasksView.vue`。
- 测试和说明：`backend/src/test/java/com/studyflow/AiChatIntegrationTest.java`、`frontend/tests/image-ui.test.mjs`、`backend/docs/agent.md`。

## 验证结果与边界

| 验证 | 本地结果 |
| --- | --- |
| 后端 Maven 编译及测试，启用 `studyflow.ui.integration=true` | 20 套件、135 项，132 通过、0 失败、0 错误、3 跳过 |
| `MySqlMigrationTest` | 未设置独立 `STUDYFLOW_MYSQL_TEST_URL`，3 项跳过，不代表实际 MySQL 已迁移 |
| `node --test --test-reporter=spec` | 76/76 通过，包括预览隔离、重复确认、重新挂载、拒绝后编辑 |
| `npm run typecheck`、`npm run build` | 均通过，生产构建处理 391 个模块 |

后端使用 H2 和本地模拟上游验证工具协议、笔记确认写入与查询、用户隔离、非法参数、取消、跨模块部分成功、未读查询与不可信收件人拦截、拒绝发送、待办变更、已有转写、一次性调度及周报授权与防重。Vue/JSDOM 与本地 Tomcat 联测覆盖附件上传及重新加载，邮件审批界面测试使用模拟请求，并非真正投递。

未验证真实模型供应商、真实 IMAP/SMTP 收发、QQ Bot 对接、生产反向代理和公网 HTTPS，也未在部署环境连续观察 5 天清理或完整跨周运行。不能将本地通过数解释为全部 28 项业务验收已通过。上线前应在独立库和受控测试账号下补测这些场景，验证重复确认只产生一次真实投递，并核对浏览器关闭后到期执行及服务重启后的状态。

当前工具范围不含 QQ 主动发信、邮件附件/密送/持久化草稿、浏览器本地录音、新转写或新 OCR 识别；仅能读取服务器已有音频转写和已导入知识库的 OCR 文档。未开放通用定时工作流、任意任务编辑或手工执行，避免把单次批准扩展为未限定的长期授权。
