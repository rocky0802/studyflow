# AI 模型服务与智能对话接口

## V15 文件索引

后端 Java 路径相对于 `backend/src/main/java/com/studyflow`，前端相对于 `frontend/src`。

| 范围 | 新增或修改 |
| --- | --- |
| 模型路由 | `model/enums/{ModelTypeEnum,ModelCapabilityEnum,ModelProtocolEnum}.java`、`model/entity/{AiModel,AiProvider,ModelRouting}.java`、`model/router/{ModelCatalog,ModelRequestRouter}.java`、`model/resolver/EndpointResolver.java` |
| 模型管理与传输 | `model/controller/ModelController.java`、`model/dto/ModelDtos.java`、`model/service/ModelService.java`、`model/repository/ModelRepository.java`、`model/client/{AiHttpTransport,UrlPolicy}.java`、`model/adapter/ChatCompletionsAdapter.java` |
| 图片任务 | `model/controller/ImageController.java`、`model/service/{ImageService,impl/ImageServiceImpl,ImageStorage}.java`、`model/mapper/ImageTaskMapper.java`、`model/entity/ImageTask.java`、`model/dto/ImageGenerationRequestDTO.java`、`model/vo/ImageGenerationResultVO.java`、`model/adapter/{ImageAdapter,OpenAiImagesAdapter}.java` |
| 会话与公共服务 | `chat/entity/ChatMessage.java`、`chat/repository/ChatRepository.java`、`chat/service/{ChatService,ChatContextService}.java`、`config/AiConfiguration.java`、`common/{ImageDecoder,ApiExceptionHandler,security/AiRequestFilter}.java`、`user/{AvatarService,UserProfileController}.java`、`bot/BotService.java`、`notes/NotesController.java`、`tasks/ScheduledTaskService.java` |
| 数据库与配置 | `backend/src/main/resources/db/migration/V15__model_routes_and_images.sql`、`schema.sql`、`schema-h2.sql`、`application.yml`、`backend/.env.example` |
| 模型前端 | `modules/provider/` 下的 `api/provider.api.ts`、`types/provider.types.ts`、`utils/{api-url,routing}.ts`、`stores/provider.store.ts`、`views/ProviderView.vue`、`components/{CustomProviderDialog,ModelConfigDialog,RemoteModelsDialog,ImageParametersForm,ImageTestDialog}.vue` |
| 聊天前端 | `modules/chat/` 下的 `api/{chat,images}.api.ts`、`components/{ChatComposer,ImageTaskResult,ImageReferences}.vue`、`composables/{useDemoChatConversations,useRemoteChatConversations}.ts`、`views/ChatPage.vue`、`styles/chat.css` |
| 能力筛选 | `shared/components/ModelSelector.vue`，以及 `QQBotView.vue`、`TaskFormDrawer.vue`、`NoteAssistant.vue`、`OcrView.vue`、`OcrAiAssistant.vue`、`KnowledgeListView.vue`、`KnowledgeDetailView.vue`、`SettingsView.vue` 的模型选择 |
| 验证 | `backend/src/test/java/com/studyflow/{AiChatIntegrationTest,MySqlMigrationTest}.java`、`frontend/tests/{ai-api,image-ui}.test.mjs` |

## 约定

Java 17、Spring Boot 3.3.5、Spring MVC、JDBC。复用 `studyflow_tokens` 与 `studyflow_users`：请求头使用 `Authorization: Bearer <登录返回的 token>`，校验数据库有效期后以用户 BIGINT ID 隔离业务数据。原 auth、weather Controller 未改动。

正常 JSON：`{ "success": true, "data": ... }`。失败：`{ "success": false, "code": "...", "message": "可展示的错误" }`，同时返回对应 HTTP 状态。所有时间响应使用 UTC ISO 8601。资源 ID 为 UUID 字符串；`modelConfigId` 是本地配置 ID，不是上游 `modelId`。

Vite 保留 `/api` 前缀。前端 Base URL 默认 `/api`，Controller 也包含 `/api`，Service 不重复添加。JSON 请求体最大 256 KiB；单条用户文本最多 32000 字符，系统提示词最多 8000 字符。公网上游必须 HTTPS，禁止重定向与自动重试。

## 服务商

| 方法 | 路径 | 行为 |
| --- | --- | --- |
| GET | `/api/ai/providers` | 当前用户所有配置 |
| POST | `/api/ai/providers` | 新建 |
| PUT | `/api/ai/providers/{id}` | 更新；未传或空 apiKey 保留原密钥 |
| DELETE | `/api/ai/providers/{id}` | 删除服务商与所属模型，历史消息保留 |
| PATCH | `/api/ai/providers/{id}/status` | `{ "enabled": false }` |
| POST | `/api/ai/providers/{id}/test` | 访问模型列表，测试认证/发现；不代表推理可用 |
| GET | `/api/ai/providers/{id}/remote-models?keyword=...` | 远程发现，按 ID 去重与搜索 |

新增/更新请求：

```json
{
  "name": "我的模型服务",
  "providerType": "openai-compatible",
  "baseUrl": "https://your-provider.example/v1",
  "apiKey": "从安全配置输入真实值",
  "endpointType": "openai-chat-completions",
  "enabled": true,
  "timeoutMs": 30000
}
```

`providerType` 是品牌/预设标识。`endpointType` 只作为新建对话模型时的默认协议。V15 保存原 CHAT 配置的协议快照，改供应商默认值不改写已有模型。`defaultHeaders` 只允许非敏感的 `OpenAI-Organization`、`OpenAI-Project` 和 `X-Client-Name`。模型和测试共用原有加密密钥，不对图片下载转发 Authorization 或自定义头。

管理员用 `AI_ALLOWED_ORIGINS` 配置允许的精确来源，逗号分隔，不带路径或结尾 `/`。设置会替换 application.yml 的默认列表，部署前请加入所有现用来源。内网 New API 的来源是 `http://192.168.1.211:3000`，供应商 Base URL 可填 `http://192.168.1.211:3000/v1`。内网 HTTP 只接受明确允许的私网或回环 IP；公网上游使用 HTTPS。`AI_IMAGE_DOWNLOAD_ORIGINS` 为独立的文件来源列表，默认空，返回 URL 时必须加入实际的可信文件来源。禁止重定向。生产环境还应限制网络出口。

响应包含 `id/name/providerType/baseUrl/endpointType/enabled/timeoutMs/apiKeyConfigured/maskedApiKey/createdAt/updatedAt`，不包含明文或密文密钥。脱敏固定为八个圆点，不泄露密钥后缀。密钥使用 JCA AES-256-GCM、随机 12 字节 nonce、128 位认证标签，AAD 绑定用户与服务商。`MODEL_ENCRYPTION_KEY` 必须为 Base64 编码的 32 字节；未配置时可管理无密钥的本地服务，但不能保存/解密密钥。轮换主密钥需在旧密钥仍可用时迁移重加密，当前不提供自动轮换 API。

URL 拼接：空路径自动补 `/v1`；已存在 `/v1` 不重复添加；非空自定义前缀（例如 `/compatible-mode/v1`、`/api/paas/v4`）作为完整 API 前缀保留。若输入了 `/chat/completions`、`/responses` 或 `/models`，先移除末尾资源路径再生成目标地址。

## 模型

| 方法 | 路径 | 行为 |
| --- | --- | --- |
| GET | `/api/ai/models` | `[{ config: {...}, isDefault: false }]` |
| POST | `/api/ai/models` | 新增，返回模型配置 |
| PUT | `/api/ai/models/{id}` | 更新完整配置，包括 enabled |
| DELETE | `/api/ai/models/{id}` | 删除，保留历史消息中的 modelName |
| POST | `/api/ai/models/import` | `{ providerId, modelIds: [...] }`，最多 200 个；不覆盖已有本地配置 |
| POST | `/api/ai/models/{id}/test` | 最小推理请求，最多输出 1 Token |
| POST | `/api/ai/models/batch-test` | `{ ids: [...] }`，最多 20 个，批内顺序、全局最多 3 个并发测试/发现 |
| GET | `/api/ai/models/available` | 默认查询可对话模型，可传 `capability=IMAGE_EDIT` 和 `protocol=OPENAI_IMAGE_EDITS` 等枚举值 |
| PUT | `/api/ai/models/default` | `{ modelConfigId }`，设置用户级默认聊天模型 |

模型请求示例：

```json
{
  "providerId": "服务商 UUID",
  "modelId": "服务商提供的准确模型 ID",
  "displayName": "我的聊天模型",
  "modelType": "CHAT",
  "enabled": true,
  "supportsStreaming": null,
  "supportsVision": null,
  "supportsTools": null,
  "supportsReasoning": null,
  "contextWindow": 32000,
  "maxOutputTokens": 2048,
  "temperature": 0.7,
  "topP": 0.9,
  "sortOrder": 0
}
```

`PUT /api/ai/models/{id}/configuration` 与完整更新接口等价。`routing` 保存操作协议、能力、默认图片参数、可选毫秒超时、参考图数量和仅对默认协议生效的相对端点 `endpointOverride`。模态由能力派生。已接入 Chat Completions、Responses、Images Generations/Edits 和 Audio Transcriptions；向量、语音合成、重排、视频、Anthropic、Google 和自定义协议仅预留。发现按上游 `model_type/supported_protocols/capabilities`、本地注册表、名称规则识别，未知保持待配置。重新导入跳过已有 ID；推断不等于测试成功。仅在确认上游支持编辑后添加 Edits 协议及 `IMAGE_INPUT`、`IMAGE_EDIT` 能力。

图片模型的 `routing` 示例：

```json
{
  "supportedProtocols": ["OPENAI_IMAGE_GENERATIONS"],
  "defaultProtocol": "OPENAI_IMAGE_GENERATIONS",
  "capabilities": ["TEXT_INPUT", "IMAGE_OUTPUT", "IMAGE_GENERATION"],
  "defaultParameters": {"size":"1024x1024"},
  "requestTimeout": 300000
}
```

## 统一多模态输入框（V16）

输入框支持粘贴、拖放和多选。只有读到文件对象才接管粘贴；剪贴板不提供文件时改用文件选择。内网 HTTP 使用事件和相对请求，不要求读取剪贴板权限。麦克风需要浏览器支持并授予录音权限，不可用时上传音频。附件添加即上传到 StudyFlow；发送时才向所选模型提交图片或文档摘录。音频需另选语音转录模型并点击转录，该操作也可能收费。

所有操作均要求登录，与普通聊天共用 Bearer 认证。路径相对 `/api/chat`：

| 方法与路径 | 约定 |
| --- | --- |
| GET `/attachments/limits` | 格式列表及各类字节上限、单条数量上限 |
| POST `/attachments?name=...` | URL 编码原文件名，`application/octet-stream`，单文件原始字节，按字节流限制大小，不走 multipart |
| GET `/attachments/{id}` | `id,name,mime,size,status,notice`；上传后轮询 UPLOADED、PARSING 到 READY/FAILED；ZIP、RAR、7Z、MP4、MOV 为 UNSUPPORTED，仅供下载，不解压、不解析 |
| GET `/attachments/{id}/file` | 用户私有下载，不将令牌放入 URL |
| GET `/attachments/{id}/pages/{number}` | 取 PDF 指定页 PNG，页码从 1 开始。选取后按图片上传；扫描件移除原失败附件，再用视觉模型识别 |
| DELETE `/attachments/{id}` | 仅移除未引用附件；仍有消息引用返回 409 |
| POST `/attachments/{id}/transcribe?modelConfigId=...` | 单次音频最多 25 MiB，multipart 发送至所选转录服务，保存文本分块 |
| POST `/dispatch` | JSON：`conversationId?,modelConfigId,content,attachmentIds,imageIntent,explicitMode?,maskId?,parameters?,confirmReferences?`。返回 `CHAT` 或 `IMAGE`，后者已提交任务，不得再发一遍 |
| POST `/stream` 或 `/completions` | 可选 `attachmentIds`；有附件时可传空字符串 `content`。历史消息的 `attachments` 用于回显用户和助手附件，编辑、重新生成复用原消息附件 |

文件修订：附一个 READY 文档或代码文件，点击“返回修改版附件”，补充具体修改要求。完整原文和附件标记须同时满足 48000 字节上限及模型上下文预算。模型返回最多 64 处替换，服务端校验原文唯一匹配、无重叠且确有改动，生成新文件并重新解析后绑定助手消息。原件保留。纯文本和代码保留原扩展名，PDF 和 Office 只修订提取的文字，输出 TXT，不保留版式。SSE 结束后回读消息获取新附件。

新版聊天页的新对话只保留本地草稿。首次发送时省略 `conversationId`，`/stream` 的 `start.conversationId`、`/completions` 的 `conversationId` 或 `/dispatch` 的 `task.conversationId` 返回正式编号。建会话和首条消息、附件绑定及占位回复在同一事务中完成。原显式建会话接口继续可用。

文字模式直接请求 `/stream`。图片模式发送 `explicitMode:true,imageIntent:true`，只按当前图片附件选择生成或编辑，不推断历史参考图，拒绝非图片附件；多个参考图需确认。`parameters` 为本次显式参数，选择默认时省略对应键，不再合并渠道预设。模型保存与列表支持 `defaultImage`，独立于聊天默认值。未传 `explicitMode` 的旧客户端仍使用原有意图判断、历史续编和二次确认规则。不得自动重试图片推理。

模型服务中按实际渠道勾选协议。图像编辑的 `IMAGE_INPUT` 不等同视觉理解；同时支持聊天和编辑的模型需显式设置 `VISION`。转录使用 `OPENAI_AUDIO_TRANSCRIPTIONS`、`AUDIO_INPUT`、`SPEECH_TO_TEXT`、`TEXT_OUTPUT`。图片设置仅开放已配置默认值或声明的 `IMAGE_COUNT/SIZE/QUALITY/FORMAT/BACKGROUND/STYLE/RESPONSE_FORMAT` 相应字段，遮罩需 `IMAGE_MASK` 与 Edits。参数的具体可选值仍由渠道决定。模型列表或某一协议测试成功不代表其他协议也可用。请分别用模型服务中的真实图片推理测试验证生成与编辑，确认费用后再操作。

### 存储与限制

Flyway `V16__chat_attachments.sql` 增加 `studyflow_attachments`、`studyflow_message_attachments`、`studyflow_attachment_contents`。附件沿用聊天 UUID，用户关联 BIGINT。挂载并备份 `CHAT_ATTACHMENT_DIRECTORY`（默认 `./data/chat-attachments`）、`AI_IMAGE_DIRECTORY` 和数据库，不要将目录映射为静态资源。多实例必须共享存储。默认图片 20 MiB、文档 50 MiB、音频 100 MiB、每消息 10 个，分别由 `CHAT_IMAGE_LIMIT`、`CHAT_DOCUMENT_LIMIT`、`CHAT_AUDIO_LIMIT`、`CHAT_ATTACHMENT_COUNT` 设置。推理另限图片合计 32 MiB、单图片 1600 万像素、参考图 1 至 4 张。反向代理须允许相应请求体和上传时长，SSE 禁止缓冲。未关联文件默认 24 小时后进入清理队列（`CHAT_ATTACHMENT_TTL_HOURS`），每 15 分钟最多处理 100 条。

图片 PNG/JPG/JPEG/WebP/GIF（仅首帧），音频 MP3/WAV/M4A/WebM，文档 DOC/DOCX、PPT/PPTX、XLS/XLSX、PDF，UTF-8 文本 TXT/MD/CSV/TSV/JSON/XML/Java/Python/JS/TS/HTML/CSS/SQL/CPP/C/Go/YAML/YML。Office 用 POI，PDF 用 PDFBox，表格用 Commons CSV，JSON 用 Jackson，XML 禁止 DTD 和外部实体。文档解析使用独立 Java 子进程，部署须允许启动 `${java.home}/bin/java`；每进程 256 MiB 堆、40 秒超时，最多两个并发解析，另允许一个 PDF 页面渲染。仅保留前 100 万字符，按 1200 字符分块，按问题词项和模型预算截取。扫描件、嵌入图表、公式和复杂排版不保证能从纯文本恢复；需要时手动提取页面或上传截图。文档不作为系统指令，不执行宏或脚本。

联调测试：安装前端依赖后在 backend 运行 `mvn -Dtest=AiChatIntegrationTest -Dstudyflow.ui.integration=true test`，使用隔离 H2、真实 Tomcat、Vue/JSDOM 和本地协议测试服务，不访问生产数据库或付费渠道。Windows JDK 若本地回环初始化失败，可设置 `-DargLine="-Djdk.net.unixdomain.tmpdir=C:\Windows\Temp -Djava.net.preferIPv4Stack=true"`。

## 图片任务

- `POST /api/ai/images/generations`：JSON `{ "conversationId":"会话 UUID", "modelConfigId":"配置 UUID", "prompt":"图片描述", "parameters":{"n":1} }`。提示词上限 8000 字符。默认一张，最多四张；仅发送配置或明确传入的参数。可选 `size/quality/background/output_format/response_format/style`，使用前确认渠道支持。
- `POST /api/ai/images/edits`：multipart，`request` 为上述 JSON（application/json），`image` 为一至四个同名文件，`mask` 为可选的同尺寸带透明通道 PNG。默认一张参考图，模型可设置 `maxReferences`。单图 5 MiB，请求总计 6 MiB。原始参考图和遮罩不持久化。
- 图片测试走上述图片任务接口，省略 `conversationId`，明确设置 `testRequest:true, confirmed:true`。必须经用户确认，可能收费。模型列表发现和文本批测不执行图片推理。
- `GET /api/ai/images/tasks/{id}` 查询，`POST /api/ai/images/tasks/{id}/cancel` 取消本地等待，`GET /api/ai/images/history?conversationId=...` 返回最近 100 项。状态为 PENDING、RUNNING、SUCCEEDED、FAILED、UNKNOWN、CANCELLED。超时和过期未完成任务不重试，未知或取消不保证上游停费。每实例 3 个工作线程、队列 6 项，每用户最多 2 个活动任务。`AI_IMAGE_TIMEOUT_MS` 默认 300000。
- 结果 `images[].url` 是相对前端 API 根的内部地址。带登录头访问 `GET /api/ai/images/files/{task}/{id}`；不得把 token 放入 URL。生成图片只接受 PNG/JPEG/WebP，限每张 8 MiB、1600 万像素。`AI_IMAGE_DIRECTORY` 默认 `${PROFILE_STORAGE_DIRECTORY}/ai-images`（未设置时 `./data/ai-images`），需挂载持久卷并与库表一起备份。删除会话会移除关联图片，独立测试结果不属于会话。

连接测试返回 `success/httpStatus/latencyMs/modelName/errorType/message/testedAt/testType`，写入 `ai_model_test_logs`。成功状态码来自实际上游响应，Token 数据来自实际响应。普通文本测试使用供应商高级请求设置中的 `testTimeoutMs`、`testMaxRetries`、`testTotalTimeoutMs`。区分 400/401/403/404/429/500/502/503 等上游 HTTP 错误、TIMEOUT、DNS_FAILURE、NETWORK_ERROR。错误消息使用安全映射，不回传可能含密钥/提示词的上游原始错误体。

## 会话与消息

| 方法 | 路径 | 请求或行为 |
| --- | --- | --- |
| GET | `/api/chat/conversations` | `page/pageSize/keyword`，置顶优先，更新时间倒序 |
| POST | `/api/chat/conversations` | `{ title?, modelConfigId?, systemPrompt? }` |
| GET | `/api/chat/conversations/{id}` | 会话元数据，含当前 activeJobId |
| PATCH | `/api/chat/conversations/{id}` | `{ title?, modelConfigId?, systemPrompt?, pinned? }` |
| DELETE | `/api/chat/conversations/{id}` | 删除会话及全部分支消息；有生成任务时返回 409 |
| GET | `/api/chat/conversations/{id}/messages` | 当前有效分支分页，page=1 是最新一页；页内时间正序 |
| POST | `/api/chat/completions` | 普通 JSON 对话 |
| POST | `/api/chat/stream` | POST SSE |
| POST | `/api/chat/stop` | `{ taskId }`，校验归属后取消上游请求 |
| POST | `/api/chat/regenerate` | `{ conversationId, modelConfigId? }`，返回 SSE，只重生成最后一条 AI 回复 |
| POST | `/api/chat/messages/{id}/edit` | `{ content, modelConfigId? }`，复制当前分支中的用户消息后生成新分支，返回 SSE |

列表分页默认会话 50 条、消息 100 条，上限均为 100。响应 `{ items, total, page, pageSize }`。消息页总数为当前分支消息数，最多遍历 10000 条；数据库仍保留旧分支。本次提供当前分支视图与 parentMessageId 关联，不提供完整分支树导航或旧分支恢复 UI。

普通与流式对话请求：

```json
{
  "conversationId": "会话 UUID",
  "modelConfigId": "本地模型配置 UUID",
  "content": "请解释二叉树的前序遍历",
  "systemPrompt": "可选，仅本次覆盖会话提示词",
  "temperature": 0.7,
  "topP": 0.9,
  "maxTokens": 1024
}
```

模型选择优先级：单次请求 > 会话 modelConfigId > 用户默认模型。保存会话选中模型使用 PATCH。模型切换不改变既有消息记录，每条回复保留实际模型配置和展示名称。

普通响应 `{ conversationId, taskId, message, learningProfileApplied }`；即使上游失败也返回持久化的 message，其 status 为 failed/stopped，前端需检查 status。请求准备阶段的非法参数、停用模型、越权或重复生成，返回对应的 HTTP 错误，不创建冲突消息。

普通、流式、重新生成和编辑请求均按当前登录用户重新查询已授权的学习档案。`learningProfileApplied` 仅代表本次组装的模型输入包含档案，不代表模型已采纳。没有授权、内容为空、读取失败或预算不足时为 false。普通及流式请求可用 `skipLearningProfile: true` 跳过本次档案（本地笔记、OCR 助手使用），不能通过请求开启授权。

可信辅导规则加入系统提示词；档案白名单 JSON 只放在本次用户问题前，不写入消息或会话提示词。每组最多 6 个标签，详细目标最多 300 个码点，附加内容合计最多 4096 字节预算。若模型不接受 system 角色，可将其上游模型 ID 写入可选环境变量 `AI_NO_SYSTEM_ROLE_MODELS`（逗号分隔，重启生效），两个适配器均将提示词降为首条用户消息前缀，不重试模型请求。

普通文本对话读取 `GET|PUT /api/settings/chat` 保存的偏好。更新需提交当前 `revision`，版本冲突返回 409。`autoTitle` 开启时仅用首条消息的前 36 个码点替换默认标题，关闭时保留“新对话”；后续开启不补写旧标题。`streaming=false` 时普通文本流式入口仍返回 SSE，但服务端以非流式方式请求模型，收到完整正文后再发送 `delta`。智能体工具协议和图片任务不适用上述约定。

上下文仅沿 headMessageId 的父链加载，排除旧分支和非 completed 回复。`contextStrategy` 决定保留的完整 user/assistant 历史轮次上限：`recent` 4 轮、`balanced`（默认）12 轮、`full` 30 轮、`smart` 30 轮且仅使用剩余预算的一半。系统提示词与最新问题优先；历史按完整轮次裁剪，最新问题自身超预算时拒绝请求。UTF-8 字节估算用于保守预算，并非真实 Token 使用量，绝不写入实际 usage 字段。未提供 usage 的上游响应，其数据库 Token 字段为 null。

Chat Completions 不转发隐藏 reasoning_content；Responses 只接收公开的 reasoning summary 字段。未自行生成或推断任何隐藏思维链。

## SSE 协议

`Content-Type: text/event-stream`，使用 fetch POST 与 Bearer Token。每帧包含 `event:` 和 JSON `data:`，以空行结束，UTF-8 编码。不要通过 URL 携带登录 Token。

| event | data |
| --- | --- |
| start | `{ conversationId, taskId, userMessageId, messageId, learningProfileApplied, knowledge, citations, reasoningEffort, attachments }` |
| delta | `{ content: "增量文本" }` |
| reasoning | `{ content: "上游公开推理摘要增量" }`，仅 Responses summary |
| usage | `{ promptTokens, completionTokens, totalTokens, reasoningTokens }`，缺失值可为 null |
| done | `{ taskId, messageId, status: "completed", message: "" }` |
| error | `{ taskId?, messageId?, status?, code?, message }` |
| stopped | `{ taskId, messageId, status: "stopped", message: "" }` |
| heartbeat | `{ taskId }`，约 10 秒一次，用于连接存活与断开检测 |

`done/error/stopped` 是终结事件。正常的 done/stopped 和上游失败 error 在消息落库后发送；保存失败单独发送 PERSISTENCE_ERROR，需刷新检查。生成时首个片段保存一次，后续片段间隔至少 1.5 秒写入累计正文和公开摘要，终态再完整保存。`generation_id`、`generation_started_at`、消息创建时间与终态更新时间用于识别生成任务。

只有主动停止才请求取消 Apache HttpClient 调用。SSE 断开、超时和组件卸载不取消任务。重新进入会话先读取消息；对 `activeJobId` 使用 `GET /api/chat/conversations/{id}/generation?taskId=...`，每 1.5 秒取一次 `taskId,messageId,phase,content,reasoningContent`，按消息 ID 替换累计内容而非拼接。`ended` 表示该任务不再占用会话，需回读最终消息。切勿重发 POST。单进程单用户 2 个、全局 16 个任务；同一会话通过数据库租约拒绝重复生成。进程丢失后，超过 240 秒未续租的任务在下次查询或生成时标记 failed，不重复计费提交。多实例主动停止需要粘性路由到执行节点。

### 对话工具

- `GET /api/chat/tools` 读取当前用户的工具设置与 provider 默认地址。`PUT /api/chat/tools` 保存搜索和优化器配置，`apiKey` 留空保留原值，`removeKey=true` 清除。支持 `tavily` 与 `searxng`；可用 `TAVILY_BASE_URL`、`SEARXNG_BASE_URL` 配置默认地址，`SEARCH_ALLOWED_ORIGINS` 接受逗号分隔的精确 HTTP(S) 来源。SearXNG 需要启用 JSON 输出；通常不需要 API Key。Tavily 密钥加密绑定账号、provider 和地址，修改 provider/地址后需重填。`POST /api/chat/tools/test` 对当前配置执行一次真实查询。
- 普通、流式、编辑及重新生成请求支持 `reasoningEffort` 和 `webSearch`。模型 `routing.reasoningEfforts` 只可配置支持的 `none/low/medium/high/xhigh`，`defaultEffort` 可空。Chat Completions 使用 `reasoning_effort`，Responses 使用 `reasoning.effort`，显式启用 `reasoningSummary` 时请求 `summary:auto`。不解析隐藏推理，不发送不支持的独立推理预算。
- 不根据模型名称推断推理档位。显式使用 `DEEPSEEK_THINKING` 映射时，关闭请求 `thinking.type=disabled`，极高请求 `thinking.type=enabled` 和 `reasoning_effort=max`，中档映射为高档，不单独测试中档。`start.reasoningEffort` 表示实际请求档位，不保证上游按该档位执行。
- Flyway V37 在 `chat_messages` 保存请求模型、协议、推理参数、首字及总耗时，在 `ai_models` 保存最近思考测试报告及版本。模型列表的 `availableEfforts` 合并手工配置与有效测试判断，明确拒绝的档位不再提供；未测试不等于不支持。
- `POST /api/ai/models/{id}/reasoning-test` 启动真实付费渠道测试，`GET` 查询，`DELETE` 取消。先试普通请求，再逐档测试，最后用首个接受的非关闭档试流式。每项最多 1024 输出 Token；总时限使用 `testTotalTimeoutMs`，推理项另受 `reasoningFirstTokenTimeoutMs` 限制。关闭对话框不会取消。
- `ACCEPTED` 表示连通或接受参数，`EVIDENCE` 表示观察到推理 Token 或公开摘要，`REJECTED` 表示明确拒绝参数，`FAILED` 表示请求失败。关闭档仍有推理数据时不能确认推理已关闭。耗时、HTTP 200 或单次 Token 差异均不能证明档位生效。
- Flyway V25 将 `reasoningEffort` 和 `reasoningTokens` 保存在助手消息中，历史查询与普通回复均返回这两个字段。`reasoningTokens` 取自上游 `usage` 的 `completion_tokens_details.reasoning_tokens`（Chat Completions）或 `output_tokens_details.reasoning_tokens`（Responses），兼容 `usage.reasoning_tokens`。`0` 表示明确报告为零；未报告时为 `null`，不根据耗时或输出长度估算。
- 仅 `webSearch:true` 使用当次用户问题生成查询，排除上下文、附件、档案和历史，截取最多 200 个字符并拦截常见凭证格式。请不要在问题中输入隐私信息。每轮只请求一次 `POST /search`，结果 1–8 条，超时 1–20 秒。搜索与优化各限每用户每分钟 10 次。搜索失败不退回普通回答。SSE `phase` 标识搜索与生成阶段，`sources` 携带 `webSources`。模型使用 `[W1]` 等标记，历史来源列表只来自本次采用的检索结果，不抓取网页链接，不混入知识库引用。
- `POST /api/chat/optimize` 接受 `content,scene,modelConfigId?`，`scene` 为 `text/image/edit`。后端模板在 `chat/service/ChatToolService.java`，只调用文本模型，超时上限 30 秒，不写入会话。返回 `{content}`，不会自动发送。
- 新部署须运行 Flyway V24，新增搜索深度、语言、安全搜索、时间范围和失败降级设置。`MODEL_ENCRYPTION_KEY` 必须保持部署中既有值，否则已保存的 AI 与搜索密钥无法解密。

当前任务取消注册表是单实例内存状态。多实例部署需要粘性路由或共享任务协调/取消信号；本次没有宣称完成跨实例取消。外部 HTTP 调用不处于长数据库事务内，事务仅用于生成准备与最终保存。

代理应关闭 SSE 缓冲，读取超时设置为大于 200 秒。例如 Nginx 对 `/api/chat/` 设置 `proxy_buffering off; proxy_read_timeout 210s;`。

## 完整调用示例（PowerShell）

先按 README 配置环境并启动后端。以下仅调用本机 API，`MODEL_API_KEY` 从本地环境读取，不把真实密钥写进文件。示例需要使用你已有的账号与服务商。

```powershell
$root = 'http://localhost:8080/api'
$login = Invoke-RestMethod -Method Post -Uri "$root/auth/login" -ContentType 'application/json' -Body (@{ userName = $env:STUDYFLOW_EMAIL; password = $env:STUDYFLOW_PASSWORD } | ConvertTo-Json)
$headers = @{ Authorization = "Bearer $($login.data.token)" }
$provider = (Invoke-RestMethod -Method Post -Uri "$root/ai/providers" -Headers $headers -ContentType 'application/json' -Body (@{ name = '我的兼容服务'; providerType = 'custom'; baseUrl = $env:MODEL_BASE_URL; apiKey = $env:MODEL_API_KEY; endpointType = 'openai-chat-completions'; enabled = $true; timeoutMs = 30000 } | ConvertTo-Json)).data
$found = (Invoke-RestMethod -Uri "$root/ai/providers/$($provider.id)/remote-models" -Headers $headers).data
# 选择你有调用权限的准确模型 ID；发现记录本身不保证可调用。
$model = (Invoke-RestMethod -Method Post -Uri "$root/ai/models" -Headers $headers -ContentType 'application/json' -Body (@{ providerId = $provider.id; modelId = $env:MODEL_ID; displayName = '我的聊天模型'; modelType = 'CHAT'; enabled = $true; supportsStreaming = $true; contextWindow = 16000; maxOutputTokens = 1024 } | ConvertTo-Json)).data
Invoke-RestMethod -Method Post -Uri "$root/ai/models/$($model.id)/test" -Headers $headers
Invoke-RestMethod -Method Put -Uri "$root/ai/models/default" -Headers $headers -ContentType 'application/json' -Body (@{ modelConfigId = $model.id } | ConvertTo-Json)
$conversation = (Invoke-RestMethod -Method Post -Uri "$root/chat/conversations" -Headers $headers -ContentType 'application/json' -Body (@{ modelConfigId = $model.id } | ConvertTo-Json)).data
$reply = (Invoke-RestMethod -Method Post -Uri "$root/chat/completions" -Headers $headers -ContentType 'application/json' -Body (@{ conversationId = $conversation.id; content = 'Explain a binary tree in one paragraph'; maxTokens = 256 } | ConvertTo-Json)).data
$reply.message
# 实时 SSE 用浏览器内置聊天页查看，或以 curl -N 发起相同 POST 请求。
```

## 尚未接入

真实 MySQL 与付费服务商需在你的运行环境完成最终联调；本地验证使用 H2 MySQL 模式与 Mock 上游。非 OpenAI 协议原生适配、工具执行、RAG、完整分支树 UI、分布式任务取消及主密钥自动轮换未实现。
