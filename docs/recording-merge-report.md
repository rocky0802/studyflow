# StudyFlow 智能录音合并报告

日期：2026-12-28。交付范围：当前工作区增量实现和隔离联调，未部署、未连接业务 MySQL、未调用付费服务。真实模型和 MySQL 验收仍是上线前置条件。

## 1. 根目录、基线和结构差异

- 来源：`F:\学习\全国大学生软件创新大赛\studyflow-feat-recording-module\studyflow-feat-recording-module`，只读参考，未在其中安装、构建或编辑。
- 目标：`F:\学习\全国大学生软件创新大赛\studyflow`。合并前 HEAD `dba2963ebf17e6bd1132fabc65bcd30b96030135`，工作树已有 360 项变化，不能直接用 HEAD 覆盖。未发现项目级 AGENTS.md。
- 本机合并前检查点：`C:\Users\ROCKYQ~1\AppData\Local\Temp\studyflow-pre-recording-01a2bcbc-97c0-718a-b941-782246bb4ffd.tar`（742 项，21,092,864 字节，排除实际 .env、密钥等）。临时目录可能被系统清理，归档不是数据库和音频备份。
- 两端均为 Java 17、Spring Boot 3.3.5、Vue 3、TypeScript、Pinia、Vite。来源 MyBatis-Plus 3.5.7，目标 3.5.19。目标已有本机录音、聊天音频转写和模型路由，来源增加独立云录音后端及兼容 faster-whisper 的客户端。保留目标模块分层、菜单、权限和组件，不移植来源整套应用。

## 2. 来源能力盘点

来源具备浏览器麦克风、录音/暂停/继续/停止、计时、波形、书签、分片及本机保存、导入、播放、下载、历史检索和删除；云端创建记录后上传音频，可同步历史、统计数量/时长/转写数/总结数，选择语言，提交离线转写、轮询状态、自动转写及自动总结，在 AI 区域展示结果。

来源未形成实时字幕、独立的知识点/学习提纲生成、可编辑转写、重命名和真实学习笔记闭环。未将占位操作计为可用功能。新增能力见下节，未提供的能力见第 11 节。

## 3. 合入结果

沿用左侧“智能录音”和 `/recording/:recordingId` 详情。录音先保存在当前账号的 IndexedDB，默认不上传。新建时可单次开启云保存、自动转写、自动总结，也可稍后手动上传。录音中可打书签，停止后可播放、调整倍速、定位书签、下载和管理历史。回声消除和降噪显示浏览器实际报告值；未报告时不宣称已启用。

历史按 UUID 合并本机和云端，列表分页读取，选中后加载正文。云端支持重命名、转写编辑、AI 总结、知识点、学习提纲、笔记、指定知识库、Markdown/TXT/JSON 导出。转写变更会清空过时的 AI 结果，不覆盖已存笔记。总结和提纲共用结果栏，知识点独立保留。任务按实际阶段轮询，无虚构百分比。云端失败仍保留本机副本；刷新后恢复已保存记录及服务端任务状态。

## 4. 新增和修改文件

以下相对目标项目列出本次涉及的文件，不把原工作树其他变更归为本次交付。

| 路径前缀 | 文件及作用 |
| --- | --- |
| `backend/src/main/java/com/studyflow/recording/` | 新增 `controller/RecordingController.java`、`service/RecordingService.java`、`service/impl/RecordingServiceImpl.java`、`service/RecordingWorker.java`、`mapper/RecordingMapper.java`、`entity/Recording.java`、`dto/RecordingDtos.java`、`vo/RecordingView.java` |
| `backend/src/main/java/com/studyflow/` | 调整 `common/ApiExceptionHandler.java`、`model/adapter/TranscriptionAdapter.java`、`user/UserProfileService.java`、`notification/event/NoticeKind.java`、`notification/service/impl/NotificationServiceImpl.java`、`agent/BusinessTools.java`；`knowledge/task/KnowledgeWorker.java` 清理首次延时可配置，默认不变 |
| `backend/src/main/resources/` | 新增 `db/migration/V44__recording_module.sql`，扩充 `schema-h2.sql` |
| `frontend/src/modules/recording/` | `api/recording.api.ts`、`types/recording.types.ts`、`stores/recording.store.ts`、`components/RecordingTranscription.vue`、`views/RecordingView.vue` |
| `frontend/src/` | `shared/api/client.ts`、`modules/notification/utils/notification.utils.ts`、`modules/profile/components/DataManagementPanel.vue`、`modules/chat/components/AgentSteps.vue`、`modules/settings/components/LearningPanel.vue`、`modules/settings/components/NotificationPreferences.vue` |
| 测试与文档 | `backend/src/test/java/com/studyflow/{AiChatIntegrationTest,MySqlMigrationTest}.java`、`frontend/tests/profile.test.mjs`、`frontend/tests/image-ui.test.mjs`、新增 `frontend/tests/recording-browser.mjs`、本报告 |

## 5. 冲突处理

- 来源的 V7 与目标 QQ 迁移编号冲突，目标已有 V43，改为新增 V44，不更改已执行脚本。
- 不保留独立 ASR 地址或第二套认证、文件目录、模型配置。兼容原聊天附件转写方法及智能体读取路径，录音与附件分别校验归属。
- 不照搬来源的自动补传所有缺失记录，避免用户未授权上传或云端删除后被自动恢复。不把云端正文及临时 URL 存入本机录音索引。
- 测试按用例重建 H2 表，定时工作线程可能碰到 DDL 窗口。测试环境延后运行，按需显式触发真实 worker；原聊天 UI 测试也需驱动知识库解析，保留其原断言。
- 通知重启用例仅将指定测试消息的投递时间设为已到期，避免毫秒舍入造成首次扫描时机不确定。聊天附件用例退出时取消未完成的请求并关闭 JSDOM 窗口，避免长连接阻止 Node 退出。未放宽超时或业务断言。

## 6. 依赖

使用现有依赖与本地缓存，无需新增运行时依赖或变更 `pom.xml`、`package.json`、锁文件、实际环境文件。浏览器测试用 Node 22 的 WebSocket 和本机 Chrome，无额外 Playwright 包。应用不要求本地 Python、FFmpeg；如部署独立 ASR 服务，由供应商侧负责解码和模型运行。

## 7. 数据库与文件

Flyway V44 只新增 `studyflow_recordings`，UUID 主键、`user_id` 外键、用户时间索引和任务时间索引。记录标题、课程、场景、语言、毫秒时长、字节数、MIME、音频键、书签 JSON、转写及语言、总结、知识点、笔记 ID、任务状态/类型/令牌/开始时间、最后错误、实际模型标识、最近耗时、创建及更新时间。复用 `Instant`、`TIMESTAMP(3)`，页面使用北京时间工具。云记录创建时间为建档时间，可能晚于本机采集时间。

音频经既有 `AttachmentStorage` 按用户存储，校验文件内容、类型、大小和声明长度，上传回滚清理新文件。无音频的草稿不进云端历史/统计，超过 24 小时清理。删除录音在数据库提交后清理文件，独立笔记和知识库文档保留；删除账号时需核对文件清理策略。H2 验证了业务读写，不等于执行过 MySQL Flyway。

## 8. API

统一前缀 `/api/recordings`，身份从主项目当前登录会话获取，不能用请求体指定归属。除音频、导出外使用 `ApiResponse`。列表不含长正文，详情提供 `taskType`、`lastError` 和结果。

| 方法与相对路径 | 说明 |
| --- | --- |
| `GET /`、`POST /` | 用 `keyword/scene/limit/offset` 查本人历史，每页至多 100 条；创建传 `id`（可选 UUID）、`title/course/scene/language/durationMs/sizeBytes/mimeType/bookmarks`。实际请求用前缀本身，不加尾斜杠 |
| `GET /statistics`、`GET /capabilities` | 云端数量、时长、转写及总结数量；当前可用模型能力和上传上限 |
| `GET/PATCH/DELETE /{id}` | 本人详情、更新元数据/书签/转写、删除 |
| `POST/GET /{id}/audio` | 直接提交二进制音频；登录后读取音频资源 |
| `POST /{id}/transcription` | `modelId/language/autoSummary/summaryModelId`，异步转写，约每 3 秒查询详情 |
| `POST /{id}/ai/summary` | `modelId`、`type` 为 `summary/points/outline` |
| `POST /{id}/note`、`POST /{id}/knowledge/{baseId}` | 返回笔记 ID 或文档 ID。提交文档不等于索引成功 |
| `POST /{id}/export` | `format` 为 `md/markdown/txt/json`，返回文件内容 |

## 9. 业务联动

- 个人中心按登录用户及非空音频键计数，本机清理和云端删除分开。录音页合并统计可能大于云端计数。
- 学习工作台沿用 `useLearningSession` 活动互斥规则，不另外累加音频长度或播放长度。布局保留跨页录音控制。
- `NoteService.create` 使用 `RECORDING` 和录音 ID，保存转写、总结、知识点和书签快照。重复操作返回关联笔记；回收站保留关联，永久删除后可重建。`KnowledgeService.attach` 将转写交给现有解析、切分、向量索引流程。
- 任务提交在行锁内检查，提交事务后通过 `aiExecutor` 执行，完成按用户、记录、任务令牌条件更新。连续自动转写和总结只对终态发布通知，采用现有通知偏好、消息跳转和去重机制。超 30 分钟未结束标失败，需手动重试，不自动重复计费。
- 智能体 `list_recordings`、`get_recording_transcript` 读取本人云端数据并兼容聊天附件；`analyze_recording`、`save_recording_note` 走确认和实际服务，已排队不代表完成。
- ASR 走 `OPENAI_AUDIO_TRANSCRIPTIONS` 兼容协议，multipart 提交音频、模型、可选语言、JSON 格式及温度。显式模型优先，未选使用个人默认配置，不静默换供应商。文本生成复用模型流、超时控制和学习偏好。记录模型和耗时，可用 Token 信息依赖既有调用日志和上游返回，不推算缺失值。

## 10. 验收记录

- `frontend`：`npm run typecheck` 通过，`npm run build` 通过（415 模块），`node --test tests/*.test.mjs` 104 项通过、0 失败、0 跳过，含个人中心和学习会话回归。
- `backend`：Java 17 编译及测试编译通过。最终 Maven 回归共 23 个测试类、186 项，182 项通过、0 失败、0 错误，仅 `MySqlMigrationTest` 的 4 项因未配置隔离 MySQL 跳过。`AiChatIntegrationTest` 118 项全部通过，包含下列录音用例及聊天附件联调。使用隔离 Spring Boot、H2 和临时文件目录，不接生产配置。
- `recordingLifecycleAndOwnership`：实际 WAV 上传、重复请求、鉴权和跨账号隔离、下载、编辑、导出、个人计数、笔记与版本/回收站/重建、文档导入及重复冲突、删除。知识库真实 worker 跑到 READY，向量服务使用本地协议夹具。
- `recordingLocalModelProtocolAndRetry`：本地 HTTP 服务验证转写请求、错误响应、重试、重复任务、自动总结、知识点、偏好注入及通知数。验证的是协议和持久化，不是外部模型推理。`recordingRecoveryIsIdempotent` 将任务和草稿设为过期并连续执行恢复两次，检查一次失败通知、已上传保留和无音频草稿清理。
- `recordingBrowser`：真实 Chrome 无头浏览器、虚拟麦克风、Vite、Tomcat、H2，最终一轮生成 23,129 字节 WebM。覆盖拒绝权限后重试、录制/书签/暂停/继续/停止、断网上传失败与重试、手工录入转写、保存笔记、移除本机索引后刷新、云端播放下载、390px 视口及删除。后端核对删除后 0 条录音、1 条录音来源笔记。浏览器日志在 `backend/target/recording-browser.log`，回归报告在 `backend/target/surefire-reports/`，聊天 UI 日志在 `backend/target/attachment-ui.log`，均为本机构建产物。

## 11. 未实现和受阻项

- 仅离线转写，无边录实时字幕、长音频自动切片、断点续传或进程崩溃后无损续录。刷新可恢复已保存记录，不保证未完成的内存录音。单次 ASR 限 25 MB；云端支持 WAV、MP3、WebM、M4A，其他本机可播放格式需先自行转换。
- 物理麦克风、真实手机、跨浏览器和完整浅色/深色视觉验收待人工执行。请用 HTTPS 或 localhost，分别拒绝/允许权限，录制已知口述文本，暂停、恢复、拔出设备、检查保存和回放。
- 缺少获授权的外部模型、向量服务、搜索服务、邮箱和 QQ 沙箱联调条件。需用已知文本逐句比对 ASR、核对模型用量/偏好和总结事实，分别测试通知开关与送达，验证智能体确认及取消路径。没有用固定文本冒充真实推理或外发结果。
- 未提供隔离 MySQL 测试地址。上线前在授权的测试实例分别验证空库、旧版副本升级和重复启动，再复核笔记版本、用户计数、删除和并发任务。跨北京时间零点、双实例、进程中止重启、长录音及长时间稳定性尚未实测；需对照工作台会话、任务令牌、通知条数、内存及文件占用。断网上传重试不等于所有网络重连场景均已验证。

## 12. 配置

无新增必填环境变量。明确设置隔离 `DB_URL`、`DB_USERNAME`、`DB_PASSWORD`，不要依赖默认数据库地址；沿用安全保管的 `MODEL_ENCRYPTION_KEY`。`CHAT_ATTACHMENT_DIRECTORY` 默认为 `${PROFILE_STORAGE_DIRECTORY:./data}/chat-attachments`，确保目录可写且不对外静态公开；`CHAT_AUDIO_LIMIT` 默认 100 MB，不改变 ASR 单次限制。需要索引时配置主项目的向量模型及 `QDRANT_URL` 等既有配置。

在“模型服务”添加已授权的语音转写模型及兼容 `/audio/transcriptions` 的供应商，配置默认 ASR 和聊天模型。可使用已部署的兼容 faster-whisper 服务，地址、语言支持和可解码格式须按实际服务验证。未配置时可本机录音或手动维护转写，不产生模拟内容。

## 13. 启动与复测

1. 在隔离环境备份数据库和文件，核实连接目标、权限及 Flyway 状态后，在 `backend` 执行 `mvn spring-boot:run`。检查 V44 和启动日志；不要在不明连接上执行迁移。
2. 在 `frontend` 首次安装用 `npm ci`，已有匹配依赖可直接 `npm run dev`。必要时指定 `VITE_BACKEND_URL`。登录后进入“智能录音”，新建或导入，停止后上传，选择模型或手工输入，再保存笔记或导入知识库。
3. 后端常规回归运行 `mvn test`。Windows 本机有 Chrome 和 Node 22 时，在 `backend` 执行 `mvn "-Drecording.browser=true" "-Dstudyflow.ui.integration=true" test`，测试自行启动隔离服务，不需提供业务令牌。本次使用本机 Maven 缓存离线运行，另传 JVM 参数 `-Djdk.net.unixdomain.tmpdir=./target/unavailable-uds`。
4. MySQL 仅在获授权的独立测试实例设置 `STUDYFLOW_MYSQL_TEST_URL`、`STUDYFLOW_MYSQL_TEST_USERNAME`、`STUDYFLOW_MYSQL_TEST_PASSWORD` 后运行 `mvn "-Dtest=MySqlMigrationTest" test`。该套件会创建并删除随机测试库，不能指向生产实例。

## 14. 风险与回滚

多实例必须共享同一音频存储。文件系统和数据库不是同一事务，异常退出可能产生孤立文件，需对账；任务恢复只标记失败，不会重放。建议先备份数据库及对应音频，限制试用范围，核对账单、权限、通知、失败重试和文件增长后再推广。

如需回退，先停止新任务并等待在途处理，保留录音库表、文件与 Flyway 历史。部署配套前后端旧版本前先检查其对较新 Flyway 版本的兼容性。源码按检查点逐文件比较、只回退本次改动，不全量覆盖已有工作树；数据库需要修正时新增后续迁移，不删表、不修改 V44、不重置业务数据库。
