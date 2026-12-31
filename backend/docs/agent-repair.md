# StudyFlow 智能体和模型偏好（V36）

备份数据库，在隔离库先验证 Flyway 至 V36，再同时更新前后端。V35 扩展 `ai_user_preferences`，V36 新增 `agent_qq_dispatch`。已有数据库不要重跑全量 schema。

- 系统设置中的七类默认模型通过 `GET/PUT /api/ai/models/preferences` 维护。未指定模型的文本业务继承默认聊天模型；显式模型不可用时不切换供应商。旧智能体策略不再读取，旧 `/api/chat/agent/settings` 已移除。
- 对话右上角选择实际模型，智能体只需开关。原生协议不支持工具时使用同模型受限 JSON。仅首轮拒绝工具或明确发信却只返回文字时可改用兼容模式；格式纠正最多一次。普通模式不解析任何工具指令。
- 邮件模块先配置默认账户并测试 SMTP。在对话设置里可选配限定账户、单收件人、间隔和期限的授权。免确认还需当前原文精确匹配 `发送邮件给 peer@example.test，主题：学习，正文：周报`，否则核对卡片后确认。SMTP 接受不等于送达；结果不确定时先核对发件箱，不要重新发起请求。
- 主动 QQ 消息需本人运行的 OneBot 11、明确号码及逐次确认。官方 QQ 事件回复不等于主动推送。定时任务编辑工具限站内提醒，不通过编辑改变外发授权。

## V33 历史记录（以下旧策略和接口不适用于当前版本）

## 部署与试用

1. 备份 MySQL，先在隔离库验证 Flyway 升级至 V33，再部署配套后端和前端。已有库不要重跑全量建表脚本。
2. 在「模型服务」编辑文本模型，按上游实际能力选择协议并勾选「工具调用」，保存后点击「测试工具调用」。测试会向配置的上游发起请求，可能产生费用。切换协议、端点或凭据后请重新测试。
3. 在「系统设置 → 模型偏好」选择智能体执行策略并保存。默认只跟随当前模型。指定其他模型或允许自动选择前，要确认该供应商可以处理相关会话和业务数据。
4. 先在邮件模块绑定自己的测试邮箱、配置默认账户并验证 SMTP。进入「AI 智能对话」，选择「智能体」，明确提供可控的收件地址。先试起草，再试发送。核对卡片中的发件人、收件人、主题与正文，确认后从结果卡片打开已发送记录。普通对话不会执行业务工具。
5. 自动发送不是必需配置。只在需要时授权一对发件账户和收件地址，设置最短间隔与有效期，用严格格式 `发送邮件给 peer@example.test，主题：学习，正文：周报`（替换成授权地址）测试。授权可随时撤销。不要以提示词优化代替发送确认。

## 1. 邮件为什么退化成文本

原来 `ChatService.prepare` 要求流式入口、工具能力标记和 Chat Completions 同时成立。自动模式条件不满足时可直接走普通对话，模型收不到业务工具。即便进入智能体，原先首轮只暴露 `select_tools`，模型没有选择邮件模块就可能以正文或链接结束。原 Responses 适配也缺少函数调用及结果回传链路。以上是源码中可定位的故障路径，并非对某个线上 New API 实例的归因。

现在对明确的非定时邮件请求首轮开放邮件工具，执行结果回传模型。识别为明确发送请求但未调用发送工具时返回错误，不能用 `mailto:` 或模型自述作为发送凭据。自动模式识别到业务请求却没有合适模型时给出配置提示。

## 2. 智能体为什么发不出去

`ChatPage` 原先在提交前按当前模型能力和 Chat Completions 协议拦截，后端也有同类限制。优化结束并不会改变模型能力，因此即使编辑器恢复可用也可能根本没有发起请求。不是所有情况都能归因于优化的 loading 状态。

按钮与键盘现在共用输入校验和提交入口，保留上传中、正在提交、生成中等保护。普通发送与重新生成在后端按真实消息文本使用同一路由决策。对话保留用户选中的模型，助手消息和任务使用实际执行模型；SSE 返回实际模型和诊断标识。失败时可从对话进入模型配置和执行偏好。

## 3. 优化状态与原意

旧流程先生成预览再手动应用。现在成功只替换输入框，不自动发送，提供 6 秒撤销。独立取消控制器与 35 秒超时隔离优化和对话请求；用户继续输入、切换会话等会使旧请求失效，过期响应不能覆盖新输入或重置新请求状态。异常和超时保留输入，不清附件，不切模型、模式或工具。

后端要求仅改写，并对邮箱、时间、数字、文件名、部分人名和任务对象、执行动词及限制条件等做规则比对；关键参数改变或改写成自动发信指令时拒绝替换。这是保护性校验，不是自然语言语义等价证明。发送授权另由后端判断。

## 4. 模型服务白屏

布局已预加载供应商时，路由进入 `ProviderView` 会立即执行监听器。原 `structuredClone` 直接接收 Pinia 中的 Vue Proxy，会抛 `DataCloneError`，打断组件初始化。直接刷新时通常先拿到普通默认对象，因此首屏表现不同。根因不是 KeepAlive。

改为复制扁平的请求参数，保留未保存编辑；挂载时调用共享初始化，复用在途请求并按用户和请求代次丢弃过期响应。增加初始加载、刷新、失败重试、空列表添加入口。没有强制刷新或固定延迟。其他页面未发现相同的直接克隆路径，未逐页做实体浏览器验收。

## 5. 模型兼容与诊断

- 原生工具支持 Chat Completions 和 Responses，分别处理 `tool_calls` / `role=tool` 与 `function_call` / `function_call_output`，解析流式参数和非流式结果。模型能力可编辑，显式关闭推理不再被旧默认值覆盖。
- `POST /api/chat/agent/probes/{model}` 先要求模型调用无业务副作用的 `studyflow_probe`，严格校验 `ping` 参数，再回传随机校验值并检查最终回答。HTTP 200 不等于支持。按用户、模型和配置指纹记录结果，区分未测、支持、不支持、协议错误、参数错误、超时和上游错误。
- 当前模型优先。当前或用户指定的模型允许在已声明工具能力但尚未测试时尝试；已知失败的配置不按原生可用处理。只有用户选择自动择模才自动跨模型，候选必须测试通过。未配置兼容模型时不会静默转给其他供应商。
- 受限 JSON 模式默认关闭，需显式开启并声明结构化输出能力。按固定结构检查字段、类型、前置条件、重复键及尾随内容，再走相同的工具白名单、参数、用户权限与确认流程。非法任务直接失败，不能自动发信。
- 沿用现有 5 天运行日志与启动摘要，按 Trace ID 关联模型、协议、路由、工具步骤、优化和邮件状态。不要把密钥、授权码或邮件正文贴入诊断日志。

## 6. 真实邮件链路

`AgentOrchestrator` → `ToolRegistry` → `MailTools` → 用户确认或 `AgentMailPolicy` 限定授权 → 提交占位去重 → `MailService.send` → JavaMail SMTP → `studyflow_mail_messages` 已发送记录 → 按本地消息 ID 回读 → 对话结果卡片及详情入口。

账户查询、未读筛选、搜索、读取、提取供总结、对话草稿、发送、回复和纯文本转发复用现有邮件服务。省略发件账户时选默认或唯一账户。新发及转发的地址须来自本条用户消息。草稿保存在对话步骤，不等同于远程邮箱草稿箱。

默认逐封确认。自动授权限单账户、单收件人、间隔 1 至 1440 分钟、有效期 1 至 168 小时。仅本条指令明确给出且与工具参数匹配的收件人、主题、正文可自动发送；生成内容、抄送、群发、回复、转发、已读取不可信业务内容或超出授权范围均不能直接自动发送。智能体不支持附件，带附件请用邮件模块。

提交前按用户和源消息占位，同一源消息不能重复投递；重新输入形成的新消息不是同一幂等键。SMTP 已接受不代表到达或已读。发送结果不确定或 SMTP 接受后本地记录失败时不自动重发，应先核实发件箱。

## 7. 本次文件清单

以下按目录列出本次专项涉及的文件，不包含工作区其他历史改动。

| 目录（相对项目根） | 文件 |
| --- | --- |
| `frontend/src/modules/provider` | `views/ProviderView.vue`、`stores/provider.store.ts`、`components/ModelConfigDialog.vue` |
| `frontend/src/modules/chat` | `components/ChatComposer.vue`、`components/AgentSteps.vue`、`views/ChatPage.vue`、`api/chat.api.ts`、`composables/useRemoteChatConversations.ts` |
| `frontend/src/modules/settings` | `views/SettingsView.vue`、`components/AgentPreferences.vue`（新增） |
| `frontend/src/modules/mail` | `views/MailView.vue`、`composables/useMail.ts` |
| `frontend/tests` | `image-ui.test.mjs` |
| `backend/src/main/java/com/studyflow/agent` | `AgentSettings.java`、`AgentMailPolicy.java`（两者新增）、`AgentController.java`、`AgentOrchestrator.java`、`AgentStore.java`、`MailTools.java`、`ToolRegistry.java` |
| `backend/src/main/java/com/studyflow/model` | `adapter/ResponsesAdapter.java`、`service/ModelService.java`、`repository/ModelRepository.java` |
| `backend/src/main/java/com/studyflow/chat` | `service/ChatService.java`、`service/ChatToolService.java`、`stream/GenerationTask.java`、`dto/ChatDtos.java`、`repository/ChatRepository.java` |
| `backend/src/main/java/com/studyflow/mail` | `MailService.java`、`MailViews.java` |
| `backend/src/main/resources` | `db/migration/V33__agent_preferences.sql`（新增）、`schema.sql`、`schema-h2.sql` |
| `backend/src/test/java/com/studyflow` | `AiChatIntegrationTest.java`、`LocalSmtp.java`（新增）、`chat/service/PromptIntentTest.java`（新增） |
| `backend/docs` | `agent.md`、`agent-repair.md`（新增） |

## 8. 数据库迁移

新增 V33，未改历史 Flyway 脚本。`agent_preferences` 保存策略，`agent_probe` 保存能力验证结果，`agent_mail_grant` 保存限时授权和下一可发时间，`agent_mail_dispatch` 按 `(user_id, source_id)` 防重。同步 MySQL 和 H2 全量建表文件。未对用户部署库执行迁移或清理。

## 9. 验证结果

| 验证 | 结果与范围 |
| --- | --- |
| 前端 `npm.cmd run typecheck`、`npm.cmd run build` | 均通过，生产构建处理 394 个模块。 |
| 前端 `node --test --test-reporter=spec` | 78/78 通过。Vue + JSDOM 验证直接替换、撤销、编辑、键盘及按钮发送、失败、超时、迟到响应；真实模型服务组件配合 Pinia、内存路由、模拟数据和占位来源页验证导航、历史、重新挂载、快速切换、错误重试和空列表。 |
| 后端离线 Maven `test`，启用 `studyflow.ui.integration=true` | 编译通过，21 个测试套件，141 项中 138 通过，0 失败，0 错误，3 项 MySQL 测试跳过。包含 H2、回环模型协议服务、前端与本地 Tomcat 联调及提示词原意用例。 |
| 业务链路 | 双协议探测、错误参数、指定模型回退、无兼容模型、结构化草稿、笔记写入与按用户查询。测试使用可控模型响应，未调用外部模型。 |
| 邮件 | 本地 TLS SMTP 接收端收到两封测试信，分别来自确认和授权发送，已发送表对应两条。重复确认被拒绝，限频和撤销后进入确认，拒绝后未增加投递。未向外部地址投递。 |

## 10. 未完成与验收边界

- 未配置 `STUDYFLOW_MYSQL_TEST_URL`，未验证实际 MySQL 升级。上线前在隔离库执行 Flyway 并核对 V33 四张表及外键。
- 未用用户的 New API、第三方模型或外部邮箱进行有费用或外发副作用的操作。需按部署步骤实测上游转发、真实邮箱认证及目标收件箱；无法据此断言某一中转商丢弃了工具字段。
- 未用实体浏览器逐项走完所有业务页、前进后退、硬刷新和控制台网络排查；内存路由重挂不等同于浏览器硬刷新。需在部署环境复核静态资源和反向代理。
- 仅适配项目已接通的两种原生对话协议，未新增其他供应商专有协议。自动模式意图识别和优化参数校验基于规则，不能覆盖所有自然语言表达。重要操作建议显式选择智能体并核对确认卡片。
