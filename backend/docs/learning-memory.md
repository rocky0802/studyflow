# StudyFlow 学习偏好与长期记忆交付说明

## 原有实现与启用方式

原项目已有通用用户偏好、学习档案及档案授权、会话历史、模型路由、附件解析、知识库、工作台统计与建议、定时任务和通知。原学习偏好界面的一部分值只在前端生效，档案有每日目标，但没有独立的长期事实、摘要版本或遗忘机制。档案授权与本次的长期记忆授权相互独立。

1. 先备份数据库，在隔离的 MySQL 环境验证 Flyway 迁移，再按项目原启动流程部署后端及前端。不要手工重复执行 V26 或 V28，也不要对已有数据库重放 `schema.sql`。
2. 在模型服务中设置可用的默认文本模型。普通偏好保存及手动编辑记忆不依赖模型；自动提取、主动整理摘要、知识点及 AI 建议会向所选上游发送相关数据，可能产生费用。录音转写还需要可用的语音识别模型。
3. 在「系统设置 → 学习偏好」保存配置。长期记忆默认关闭，需单独开启，开关即时生效。可在新对话中提出明确偏好，再到此页面核对实际保存的条目。其他会话重新读取时获取新值，不是实时推送。

## 迁移与持久化

`src/main/resources/db/migration/` 下的 `V26__learning_preferences_and_memory.sql` 为原始学习偏好和记忆迁移，`V28__extend_learning_preferences_and_memory.sql` 在其基础上增量升级。V26 默认开启自动知识点，不能区分默认值和显式授权，升级时统一关闭，用户如需自动处理文档，请在学习偏好中重新开启。`src/main/resources/schema.sql` 与 `src/main/resources/schema-h2.sql` 同步新结构，后者用于本地测试，不能替代 MySQL 迁移验证。

| 表 | 变更及用途 |
| --- | --- |
| `studyflow_user_preferences` | 复用已有 `user_id` 唯一约束、时区和时间戳。增加每日分钟数、教学方式、详略、格式、复习时间、三个开关和 `learning_revision`。缺省为 60 分钟、分步、适中、分层提纲、20:00、自动知识点关、自动建议开、长期记忆关。 |
| `studyflow_user_learning_profiles` | 升级时仅在偏好缺失或目标为默认 60 分钟时从档案回填，按 5 分钟取整并限制在 5 至 600，再将最终偏好目标同步至已有非空档案目标。保存偏好时同步已有档案，档案提交非空目标也更新偏好。 |
| `user_memory` | 按用户保存分类、原文、来源、来源会话和消息、权重、置信度、状态和时间。`(user_id, normalized_key)` 唯一，按用户、状态、重要性和更新时间索引。 |
| `user_memory_summary` | 用户 ID 作主键，每人一份摘要。`version` 拦截过期编辑，`generation` 作废旧提取任务，`last_attempt` 限频，`status` 记录整理状态。 |
| `knowledge_document`、`studyflow_attachments` | 增加 `learning_points`、`points_status`、`points_attempt`，保存生成结果并防止并发重复写入。 |
| `learning_daily_suggestion` | 复用已有按日建议缓存，偏好、授权、有效记忆发生变化时删除该用户的旧缓存。 |

后端按认证用户锁定和短事务写入。普通设置保存不接受通过 `memoryConsent` 间接授权，时区沿用账户设置，缺省 `Asia/Shanghai`。目标必须是 5 至 600 的 5 的倍数。恢复默认会关闭记忆，保留原有内容。前端不将学习偏好或记忆授权作为可导入的本地配置。

## 接口

统一前缀 `/api/settings`，从 `CurrentUser.require` 取身份，成功返回 `ApiResponse.ok`。无需也不能指定目标用户。先 GET 获取版本，提交时使用对应版本；遇到 `409 LEARNING_CHANGED` 应重新读取后再确认，不能自动覆盖。

| 方法及相对路径 | 输入与结果 |
| --- | --- |
| `GET /learning` | 返回偏好及 `revision`、`timezone`、`memoryConsent`。 |
| `PUT /learning` | 提交 `dailyGoalMinutes`、`teachingStyle`、`summaryDetail`、`knowledgeFormat`、`reviewTime`、`autoKnowledgePoints`、`autoReviewSuggestions`、`revision`，返回保存后的偏好。 |
| `POST /learning/reset?revision=…` | 恢复默认值，返回新偏好。 |
| `GET /memory` | 返回 `summary`、`version`、`generation`、`status`、`updatedAt`、`enabled`、`revision`。 |
| `PUT /memory/enabled` | JSON `{enabled, version}`，独立授权或关闭。 |
| `PUT /memory/summary` | JSON `{summary, version}`，按行编辑，必须已开启。清空全部内容走 DELETE。 |
| `POST /memory/refresh?version=…` | 同步等待模型重分类，调用期间可 GET 查询 `GENERATING`。失败保留旧内容。 |
| `DELETE /memory?version=…` | 清空当前账号的长期记忆与摘要，关闭状态也能清空。重复提交相同清空版本且仍为空时可安全返回。 |
| `GET /learning/points/{kind}/{id}` | 读取本人资料的 `{status, content}`，`kind` 为 `document` 或 `audio`。 |
| `POST /learning/points/{kind}/{id}` | 已有解析正文或转写结果后可手动生成；已有结果直接复用，正在生成不重复提交。 |

记忆写接口返回最新记忆状态。状态包括 `EMPTY`、`GENERATING`、`READY`、`FAILED`、`UNAVAILABLE`，生成状态超过 120 秒按失败展示。后台候选提取不是手动摘要刷新，不把排队当成保存成功。

## 记忆与对话

- `ChatService.prepare` 在普通聊天提交前取得授权代次，在消息事务提交后调用 `learning.submitted`。重新生成回答不会重新提取；定时聊天不接入私人长期记忆。聊天结果和 SSE 开始事件提供 `memoryNotice`。数值明确的每日目标修改通过 `LearningPreferences.goal` 执行，不依赖记忆开关。
- `MemoryRules` 对本人陈述、长期意图、资料引用、临时语句、常见敏感凭据和指令做筛选。高置信的显式要求直接事务保存，模糊但符合条件的第一人称请求提交模型判断。遗忘要求只能移除唯一匹配的条目，否则提示手工编辑。
- `LearningMemory` 按用户和代次合批，等待 1 秒，每批至多 5 条，最多 256 个待处理批次；复用 `aiExecutor`、`Trace.wrap`，数据库限制每用户每 30 秒一次提取。模型不可用、限频或队列满时可能跳过，不阻塞普通回答。只处理新提交的候选用户消息，不从助手回答、历史会话或上传文档自动提取。
- `LearningModel` 复用 `ModelService.available`、`chatProvider`、`stream`，不另设供应商地址或密钥。分类器只选输入索引、操作、分类、置信度和目标 ID，服务端核验结构、归属、来源和置信度（至少 0.85），只存符合条件的原文。模型不能直接删除记忆，普通自动更新只能替换同类自动来源；模糊显式请求仅接受无目标 ID 的新增确认。
- 来源区分 `MANUAL`、`EXPLICIT`、`PREFERENCE`、`AUTO`。常见语言、讲解风格、后端偏好及主要目标使用专用键，其余按规范化文本去重。手动编辑按行同步有效事实，缺失项移除正文和来源引用并标记 `FORGOTTEN`。单条最多 500 字，共 40 条、含分类最多 8000 字。所有有效变更按类别重建摘要；主动更新只允许模型重分类已知 ID，不能补写新事实。
- 关闭、清空、手动编辑等操作推进代次；后台写回前重新核对授权和代次。清空会删除本人事实、移除待处理批次、清除建议缓存并保留空的版本记录。不会删除历史聊天、学习档案、笔记、录音或知识库；同一会话仍可能包含原文。已经发送的上游请求无法撤回。
- `ChatService.execute` 在 `withWeb` 后、模型调用前执行 `LearningContextService.apply`。按问题、类别、关键词、重要性和剩余上下文选择最多 8 条有效记忆，按 UTF-8 字节保守估算预算，最多 3000 字节且不超过窗口的四分之一。以用户级参考数据传入，不替换系统指令，不把完整摘要写回聊天历史。当前明确任务优先；询问记忆或笔记权限时提供真实参考或能力限制。
- 复用现有 `Events`、Trace ID 和运行日志保留配置，记录计数、耗时、冲突和失败，不把完整记忆及资料作为事件字段。长期记忆是业务数据，不由 5 天运行日志清理策略删除。

## 模块联动

| 模块 | 实际行为 |
| --- | --- |
| 工作台 | 目标来自账号偏好，进度来自学习会话统计。按日建议使用待办及完成数、近期活动类型、实际秒数、非删除笔记数量、资料统计和已授权目标/档案，不读取全部笔记正文。自动关闭仍允许手动请求。区分 AI、规则降级、资料不足和已关闭。 |
| 知识库、学习笔记 | 文档解析后按开关异步提炼知识点，正文变化使旧结果失效；笔记 AI 总结使用教学、详略、格式和知识点选项。关闭自动生成仍可手动整理。 |
| 录音、聊天附件 | 本机录音由用户确认上传并选择转写模型。转写完成事件可触发课堂总结、知识点与复习重点；界面读取生成状态及结果。 |
| 复习任务、通知 | 新建复习任务缺省使用偏好时间和账号时区，预览及保存沿用已有调度，通知沿用已有设置。改变时间不会创建任务，也不改写已有计划。 |

## 变更文件清单

后端以 `backend/src/main/java/com/studyflow/` 为基准：

- 新增 `learning/LearningSettingsController.java`、`learning/LearningPreferences.java`、`learning/LearningMemory.java`、`learning/MemoryRules.java`、`learning/LearningModel.java`、`learning/LearningContextService.java`、`learning/KnowledgePoints.java`。
- 接口与聊天：`common/ApiExceptionHandler.java`、`chat/dto/ChatDtos.java`、`chat/stream/GenerationTask.java`、`chat/service/ChatService.java`。兼容当前工作树编译的修正涉及 `chat/service/ChatPreferences.java`、`model/service/ModelService.java`。
- 档案与工作台：`learningprofile/dto/LearningProfileUpdateDTO.java`、`learningprofile/service/impl/LearningProfileServiceImpl.java`、`workspace/mapper/WorkspaceReadRepository.java`、`workspace/service/DailySuggestionService.java`。
- 资料与任务：`knowledge/task/KnowledgeWorker.java`、`knowledge/mapper/DocumentMapper.java`、`attachment/service/impl/AttachmentServiceImpl.java`、`notes/NotesController.java`、`tasks/ScheduledTaskService.java`。
- 资源为上列 V26、V28 及两个 schema 文件；测试为 `backend/src/test/java/com/studyflow/AiChatIntegrationTest.java`、`backend/src/test/java/com/studyflow/MySqlMigrationTest.java`；文档为 `backend/docs/learning-memory.md`。

前端以 `frontend/src/modules/` 为基准：

- 新增 `settings/components/LearningPanel.vue`、`settings/components/LearningPoints.vue`、`recording/components/RecordingTranscription.vue`。
- 设置：`settings/views/SettingsView.vue`、`settings/api/settings.api.ts`、`settings/types/settings.types.ts`、`settings/stores/settings.store.ts`。
- 档案、工作台与任务：`profile/components/LearningProfileForm.vue`、`profile/composables/useLearningProfile.ts`、`dashboard/views/DashboardPage.vue`、`dashboard/api/workspace.ts`、`tasks/components/TaskFormDrawer.vue`。
- 对话与资料：`chat/api/chat.api.ts`、`chat/composables/useDemoChatConversations.ts`、`chat/composables/useRemoteChatConversations.ts`、`chat/views/ChatPage.vue`、`chat/components/MessageAttachment.vue`、`knowledge/views/KnowledgeDetailView.vue`、`recording/views/RecordingView.vue`。

## 验证记录与限制

| 检查 | 本次结果 |
| --- | --- |
| Maven 离线 `test` | 主代码及测试代码编译通过。全量 119 项：113 通过、2 断言失败、1 错误、3 跳过，整体构建失败。 |
| `AiChatIntegrationTest` 专项 | 14/14 通过，覆盖学习偏好、同账号第二登录会话、目标边界、档案授权、实际发送的教学指令、手动及显式记忆、模型确认、异步提取、跨用户隔离、停用、清空竞态、知识点与工作台建议等。 |
| 前端 | `npm.cmd run typecheck`、`npm.cmd run build` 通过，`node --test` 运行 `tests/*.test.mjs`，74/74 通过。 |

后端未通过的三项均位于 `AiChatIntegrationTest`，不把它们计作通过，也未为此放宽断言：

1. `realHttpTimeoutIsReportedSpecifically`：期望 `TIMEOUT`，实际为 `null`。测试设置旧超时字段，连接测试当前使用独立 `requestSettings.testTimeoutMs`。
2. `streamedChineseMarkdownAndUsageArePersisted`：期望请求发送 `stream_options.include_usage=true`，当前适配器未发送该选项。
3. `onlyExplicitEffortsAreSentToTheSelectedProtocol`：测试构造了含思考档位但缺少 `reasoningParameter` 的路由，当前路由校验拒绝该组合。

复测专项可在 `backend` 执行 `mvn -o "-Dtest=AiChatIntegrationTest#learning*+authorizedReferenceIsUserDataOnlyAndNeverPersisted+workspace*+failedWorkspaceQueryDoesNotBlockImmediateRetry" test`。本机 Windows JDK 17 还给 Surefire 传入了 `-DargLine=-Djdk.net.unixdomain.tmpdir=C:\no-such-dir\studyflow` 规避本地套接字初始化错误。

- 两项 MySQL 测试因未设置 `STUDYFLOW_MYSQL_TEST_URL` 跳过。应使用独立测试实例，配置该变量及测试账号 `STUDYFLOW_MYSQL_TEST_USERNAME`、`STUDYFLOW_MYSQL_TEST_PASSWORD` 后运行 `mvn -Dtest=MySqlMigrationTest test`。测试会创建并清理专用临时数据库，不能指向生产实例。另有一项 UI 测试因未启用 `studyflow.ui.integration` 跳过。
- 集成测试使用 H2 及受控本机 HTTP 上游，验证发送内容和数据库写入，不等于商业模型或真实语音供应商验收。未做浏览器、物理多设备、Ubuntu、Docker、1Panel 或公网 HTTPS 部署实测；上线前还需验证真实模型输出、转录、提醒送达与上述回归项。
- 自动候选队列驻留进程内，重启、限频或模型不可用时可能漏掉候选，不会重扫旧会话。规则和模型筛选不能保证识别所有敏感表述或同义冲突。超长资料仅提供截取的原文，过大的结构化输入会拒绝处理。对重要事实应核对摘要，必要时手动编辑。
- 未发现可安全用于读取私人记忆的 QQ 身份绑定链路，未接入 QQ 私人记忆；未接入不存在的错题数据。录音仍沿用本机 IndexedDB，原本机音频未按账号分库，不自动上传；此处未增加实时字幕、录音跨设备同步或转写视图跨刷新恢复。
