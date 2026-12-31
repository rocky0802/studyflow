# StudyFlow 个人知识库与 RAG 集成报告

本次在已有个人知识库和聊天模块上增量开发，没有替换主项目或修改已执行的迁移。**本地资料入库、解析、关键词检索和来源定位已用真实前后端联调；真实向量检索和生成质量尚不能验收。** 本地模型及向量 HTTP 协议测试不能代替外部服务。本次未连接生产数据库、修改生产配置或使用付费模型。

## 1. 架构与职责

沿用 Java 17、Spring Boot 3.3.5、Spring Security、MyBatis-Plus 3.5.19、Flyway、MySQL 和 Vue 3 / TypeScript / Vite。H2 仅用于本次隔离测试。没有为知识库升级 JDK、引入另一套认证、模型客户端或另一个存储服务。

| 层 | 实现及边界 |
| --- | --- |
| 页面 | 个人知识库列表、详情、设置、导入、助手和来源组件共享现有 API 客户端；聊天页可选多个库。统计失败显示错误，不将失败伪装为 0。 |
| API | `KnowledgeController`、`KnowledgeRequests`、`KnowledgeViews` 复用当前身份、统一响应、校验与异常；`AiRequestFilter` 覆盖多库检索路径。 |
| 业务 | `KnowledgeServiceImpl` 负责归属、配置、统计、配额、导入、任务操作及一致性检查；`RetrievalServiceImpl` 负责检索、上下文预算、证据与消息关联。 |
| 后台 | `KnowledgeWorker` 认领数据库任务，调用 `KnowledgeExtractor`、`StructuredSplitter`、`RetrievalAdapter` 和 `QdrantStore`。原件由统一附件模块管理。 |
| 存储 | MySQL 是归属、状态、正文、分块及引用的权威来源。Qdrant 只负责向量索引与检索；即使存在过期点，也不能仅凭向量库结果返回正文。 |

## 2. 数据库与任务

沿用 [V18](../backend/src/main/resources/db/migration/V18__personal_knowledge.sql)，新增 [V45](../backend/src/main/resources/db/migration/V45__knowledge_retrieval.sql)，同步 `schema-h2.sql`。未重写旧脚本，也未将测试资料导入实际库。

| 表 | 用途及本轮变化 |
| --- | --- |
| `knowledge_base` | 用户、分类、标签、展示及检索配置。 |
| `knowledge_document` | 文件引用、来源、库内内容去重、正文缓存、处理进度、版本、租约及错误。文档行兼作当前任务，V45 增加默认 0 的 `recovery_count`。 |
| `knowledge_chunk` | 块 ID 同时用作向量点 ID，按用户、库、文档、版本、块序号、页和章节定位。V45 增加可空 `token_count`、`content_hash`，旧资料需重建补齐。 |
| `knowledge_vector_cleanup` | 持久保存待清理的旧版本，失败后重试，不删除其他版本或同集合的其他文档。 |
| `knowledge_turn` | 消息关联选库范围、证据 ID、分数和检索耗时。回看时重新核验用户及版本，失效来源不再返回原文。 |
| `knowledge_retrieval_log` | V45 新表。按库记录成功查询，包括 0 命中；命中数为跨库去重前的库内结果数。记录方式、模型配置 ID、耗时及时间，不保存问题或正文。用户和库外键级联，分别按所有者或库及时间建索引。 |

两个后台工作线程处理 `QUEUED → PARSING → CHUNKING → PARSED` 或继续 `EMBEDDING → INDEXING → READY`。未配置 Embedding 时只标已解析。处理失败、取消可人工重试。240 秒租约过期后更换版本恢复，最多自动恢复 3 次，之后停止并提示失败。重建与取消校验版本，取消不会撤回已发送的模型请求。数据库时间沿用 UTC/Instant，页面按北京时间显示。

同库按内容查重。按用户锁定后计算所有库的逻辑容量，`KNOWLEDGE_QUOTA_BYTES` 默认 1073741824；同一附件引用到不同库分别计数，不代表物理磁盘占用。超限回滚整批登记，不会删除上传前已存在的附件。删除后先让数据库记录失效，再补偿清理旧向量；共享原件遵循附件引用和过期清理规则。

## 3. API 与使用

完整参数、响应、错误码及示例见 [知识库接口文档](../backend/docs/knowledge-api.md)。以下路径统一加 `/api`，使用已有登录身份，不接收调用者指定的用户 ID。

| 方法与路径 | 行为 |
| --- | --- |
| `GET/POST /knowledge-bases`，`GET/PATCH/PUT/DELETE /knowledge-bases/{id}` | 搜索名称、描述和标签，按分类、时间或资料数筛选排序；创建、详情、编辑、删除。 |
| `GET /knowledge-bases/statistics` | 本人库数、资料数、已解析、已索引、总字节数。 |
| `POST /chat/attachments`，`GET/POST /knowledge-bases/{id}/documents`，`POST /knowledge-bases/{id}/documents/batch` | 上传原件，按附件 ID 单独或批量登记；分页查资料。 |
| `GET/PATCH/DELETE /knowledge-documents/{id}`，`GET` 同前缀的 `preview`、`download`、`chunks`、`index-check` | 状态、改名、删除、正文预览、下载、查看块及核对当前版本索引数量。 |
| `POST /knowledge-documents/{id}/{reparse,reindex,scan}`，`POST /knowledge-bases/{id}/reindex` | 重新解析、从缓存重建、显式扫描识别、整库重建。花括号内为可选的单个动作。 |
| `GET /knowledge-tasks/{id}`，`POST /knowledge-tasks/{id}/{cancel,retry}` | 文档 ID 即任务 ID；建议携带当前 `version` 防止操作旧任务。 |
| `POST /knowledge-bases/{id}/imports/notes/{note}`，`GET /knowledge-bases/ocr-records`，`POST /knowledge-bases/{id}/imports/ocr/{document}` | 笔记快照、已入库 OCR 历史、复用 OCR 成果。 |
| `POST /recordings/{recordingId}/knowledge/{baseId}` | 录音转写及已有摘要等内容入库。 |
| `POST /knowledge-bases/{id}/retrieve`，`POST /knowledge/retrieve` | 单库与多库检索，返回实际策略、耗时、片段、文档、页、章节、块 ID 与分数。 |
| `POST /knowledge-bases/{id}/chat`，`POST /chat/stream`，`POST /chat/completions` | 单库问答、通用流式及普通问答；沿用已有会话、模型和历史。 |

多库请求示例：`{"baseIds":["实际库ID"],"query":{"question":"预热时间和校准温度","strategy":"KEYWORD","topK":3}}`。最多 5 个库，限制文档时只选 1 个库、最多 50 份资料。`pageNumber` 从 1 起，`section` 为完整标题。`NO_CHUNKS`、`NO_INDEX`、`NO_MATCH` 区分未完成分块、无可用向量索引和严格问答无证据。

## 4. 解析与分块

1. 客户端上传到附件服务，校验实际类型和大小，复用解析子进程和资源限制。原件不写入业务表的大二进制列。保存资料时再次核对归属、去重和配额。
2. PDFBox 按页提取；无可用正文不会被当成成功。混合 PDF 提示缺失页。显式选择扫描识别后才逐页向视觉模型发送，最多 20 页。图片可复用 OCR 校对文本或通过配置的视觉能力处理。
3. POI 提取 DOCX 正文与表格、PPTX 幻灯片、XLSX 工作表及单元格；文本路径处理 TXT、Markdown、CSV、HTML。HTML 以解析器读取正文、标题，忽略脚本。正文缓存支持重新分块，正文上限 100 万 UTF-16 单元、最多 5000 块。
4. `STRUCTURE`、`WINDOW` 使用结构或码点窗口，默认 512 码点、重叠最多 64；`TOKEN` 使用独立词法窗口，汉字逐个、英文和数字标识符最多连续 16 个字符、标点独立、空白忽略。新块保存词法计数和 SHA-256 内容哈希。词法计数、UTF-8 字节预算和模型计费 Token 是三个不同概念。

## 5. 检索、生成和模型

- 首先核对所有库归属、限定资料及状态。`KEYWORD` 可查 `PARSED` 和 `READY`，从中文连续文本和双字、英文词项去停用词后用 SQL 匹配；无需向量。`VECTOR` 和 `HYBRID` 只使用当前模型的就绪索引，缺少依赖不会静默切换策略。
- 每库初召 `max(20, 3 × K)`，默认每库 K 为 5。混合模式独立计算关键词和向量候选，按 `1/(60+排名)` 求和融合；阈值只影响向量候选。可按库重排，跨库轮流取结果、按内容去重，最多 20 条。不直接比较不同模型的向量分数。
- `OPENAI_EMBEDDINGS` 使用配置的模型及 `input[]`，每批最多 16 段，校验响应序号、维度、非零及有限值。可选 `RERANK` 发送问题和候选片段。检索适配器有并发限制、60 秒超时，502/503/504 时等待 350 毫秒后重试一次。配置重排后关键词检索也可能外发候选。
- Qdrant 集合基于端点、模型和实际维度区分，点携带用户、库、文档、块、版本及页章等元数据。后端强制过滤，SQL 再验块、文档和当前版本。更换 Embedding 配置或分块参数需重建；同一配置 ID 背后实际模型变更时请手动重建。
- 上下文按预算取完整片段，参考资料作为不可信数据与系统指令分开。引用由后端按实际进入上下文的片段编号，不以模型输出的文件名或页码为准。严格模式无命中返回 `NO_MATCH`；只有用户显式允许才能用通用知识。基础 RAG 不要求工具调用能力，沿用聊天页当前模型和学习偏好、会话、SSE 和历史。引用可核实来源，不保证回答逐句忠实。

## 6. 业务联动

| 模块 | 实际行为 |
| --- | --- |
| 学习笔记 | 由笔记服务读取本人正文，生成 Markdown 快照并保留来源 ID。更新源笔记不会悄悄改写索引，需重新导入。 |
| 录音 | 云录音快照含来源 ID、全段时间、转写及已有总结、知识点和标记；不是按句对齐音频。 |
| OCR | 可复用已入库 OCR 资料的原附件、校对正文及来源 ID。OCR 页面保留原图与仅导出文字有区别；纯文字无法反向恢复图片。 |
| 个人中心、数据管理 | 读取本人库数、资料数和逻辑占用。现有 JSON 导出有长度限制，正文最多 8000 字符并标记截断；原件需单独下载，删除从知识库页面执行。 |
| 工作台与定时任务 | 复用实际资料统计、活动及近期知识点生成建议；定时复习按任务所有者取证。复习计划、练习题等可在知识库助手发起并另存笔记，不自动写入学习时长。 |
| 通知 | 复用通知偏好和任务事件去重；验证同一任务再次处理不会重复通知。 |
| 智能体 | 复用查库、列资料、查状态、读分块、检索、建库、删资料工具；补充笔记、录音、OCR 三类导入，走现有授权和真实业务方法。 |

## 7. 文件范围

工作区原有大量未提交和未跟踪文件。以下按本轮涉及的实现列出，不将所有未跟踪文件算作本轮新建。无新增前后端运行依赖。

- 新增迁移 `backend/src/main/resources/db/migration/V45__knowledge_retrieval.sql`，同步 `backend/src/main/resources/schema-h2.sql`、`backend/.env.example`、`backend/docs/knowledge-api.md` 和本报告。
- `backend/src/main/java/com/studyflow/knowledge/` 下的 `KnowledgeController`、`KnowledgeRequests`、`KnowledgeViews`、`KnowledgeDocument`、`KnowledgeChunk`、`KnowledgeMapper`、`ChunkMapper`、`KnowledgeService`、`KnowledgeServiceImpl`、`RetrievalServiceImpl`、`KnowledgeWorker`、`StructuredSplitter`、`KnowledgeExtractor`、`QdrantStore`。
- 同一 Java 根目录的 `attachment/parser/DocumentWorker`、`model/adapter/RetrievalAdapter`、`common/security/AiRequestFilter`、`agent/BusinessTools`、`recording/service/impl/RecordingServiceImpl`、`user/UserProfileService`。
- `frontend/src/modules/knowledge/` 下的 `knowledge.api.ts`、`knowledge.types.ts`、`KnowledgeSettings.vue`、`KnowledgeAssistant.vue`、`KnowledgeSources.vue`、`KnowledgeImport.vue`、`KnowledgeDetailView.vue`、`KnowledgeListView.vue`；`chat/views/ChatPage.vue`、`profile/types/profile.types.ts`、`profile/components/DataManagementPanel.vue`。
- `backend/src/test/java/com/studyflow/` 下的 `AiChatIntegrationTest.java`、`VectorProtocolFixture.java`、`MySqlMigrationTest.java`，以及 `frontend/tests/recording-browser.mjs`。复用 `deploy/compose.qdrant.yml` 和 `backend/scripts/knowledge-live.test.mjs`。

## 8. 实测环境与结果

本地启动 Spring Boot 嵌入式 Tomcat、隔离 H2、Vite 和 Chrome，通过测试用回环代理访问后端。浏览器在桌面 1440×960 和移动视口 390×844 操作，测试结束后关闭临时服务。测试环境主动轮询任务处理器，未通过外部定时服务驱动。没有改动生产跨域设置。

| 检查 | 最后一轮结果 | 证据 |
| --- | --- | --- |
| Maven `test`，开启 `recording.browser`、`studyflow.ui.integration` | 23 个测试类，190 项，186 通过，0 失败，0 错误，4 跳过。`AiChatIntegrationTest` 122 项全部通过。 | `backend/target/surefire-reports/*.txt`；跳过的是 `MySqlMigrationTest` 全部 4 项。 |
| 浏览器 | 创建、导入、解析、刷新、检索和来源高亮通过。 | `backend/target/recording-browser.log`：`Knowledge browser OK: create, import, parse, reload, keyword search and citation highlight` |
| 前端 | `npm run typecheck`、`npm run build` 通过，构建处理 415 个模块；`node --test tests/*.test.mjs` 104/104 通过。 | 前端命令退出结果；Chrome 联调不计入这 104 项。 |

前一轮 `vueComposerUploadsAndReloadsThroughTomcat` 曾等待 Node 进程退出超时；单独复跑和最新完整回归通过，未放宽超时或跳过断言。原因未完全确定。`target/` 是临时构建目录，清理后需重新运行测试生成证据。

### 30 项验收

“通过”仅指表中所述本地范围。“部分”表示有可核实的链路结果但缺少完整实测。“受阻”不计入通过，HTTP 夹具仅验证请求与响应处理。

| # | 项目 | 结果及证据 |
| --- | --- | --- |
| 1 | 建库、修改、删除 | 通过。`knowledgeHttpLifecycleAndSharedFiles` 验证认证、创建、修改标签、删除和统计。 |
| 2 | 搜索、分类、排序、分页 | 通过。`knowledgeFiltersRecoveryLimitAndReplay` 覆盖描述、分类、创建与更新时间、第二页及账号范围。 |
| 3 | PDF 上传 | 通过。`attachmentDocumentsExtractRealTablesSlidesAndPages` 上传 PDFBox 生成的有效 PDF 字节并入库。 |
| 4 | Office、文本 | 通过。实际生成 DOCX、PPTX、XLSX 并解析，另有 TXT、Markdown、HTML；没有逐个验收所有图片编码。 |
| 5 | 普通 PDF 解析 | 通过。核对正文 `Real PDF page` 及第一页渲染。 |
| 6 | 扫描 PDF OCR | 受阻。空白 PDF 验证默认不外发、显式识别发出 PNG、页码与缓存；视觉返回为协议夹具，未测真实扫描识别率。 |
| 7 | 分块和页码 | 通过。核对幻灯片和 PDF 页码、页过滤、章节过滤、词法上限、哈希及脚本排除。 |
| 8 | 真实 Embedding | 受阻。无获授权的可用推理配置；仅测请求、批次、响应和模型切换。 |
| 9 | 真实 Qdrant 写入 | 受阻。无本地 Docker 或独立测试实例；写入、过滤、计数和删除仅经本地 HTTP 协议夹具。 |
| 10 | 真实资料检索 | 通过。两份 Markdown 和 PDF 的关键词检索返回数据库真实分块。 |
| 11 | 中英文检索 | 通过。同语言问答均有命中；跨语言问题未召回，详见下表。 |
| 12 | 真实 Rerank | 受阻。验证了协议排序变化，未调用授权重排模型。 |
| 13 | AI 聊天引用 | 部分。`knowledgeVectorWireProtocolIsolationAndRestart` 验证 SSE 完成、两库上下文和消息引用持久化，未测真实生成效果。 |
| 14 | 来源定位 | 部分。Chrome 从检索结果定位高亮分块，数据库逐块核对，历史过期引用失效；真实生成答案与引用逐句一致性未验收。 |
| 15 | 无答案 | 通过。无命中时严格问答在生成前返回 `NO_MATCH`；显式允许通用知识时保留空证据。不能据此推断有弱相关命中时模型不会误答。 |
| 16 | 多库检索 | 通过。`POST /api/knowledge/retrieve` 以“校准 coolant”从两个库各取一条，核对实际策略与越权拒绝。 |
| 17 | 无工具能力聊天模型 | 部分。检索在后端独立执行，不依赖工具调用；未使用真实无工具能力模型验收。 |
| 18 | 笔记导入 | 通过。源笔记变更后仍保留导入时内容与来源 ID，拒绝跨账号读取。 |
| 19 | 录音导入 | 通过。录音服务导入后核对原 ID 和转写内容；不代表重新验收了外部 ASR。 |
| 20 | OCR 结果导入 | 通过。`knowledgeSnapshotsAndLexicalWindows` 核对原图附件复用、校对正文和账号隔离；不含真实 OCR 推理。 |
| 21 | 个人中心统计 | 通过。`profileStatisticsAndExportMatchActiveRecords` 核对有效资料、容量、导出和删除后变化。 |
| 22 | 删除与清理 | 部分。库及文档删除后不可检索，共享附件受保护，旧引用失效；按旧版本清理只验证了协议和补偿队列。 |
| 23 | 账号隔离 | 通过。两个用户覆盖库、资料、附件、分块、检索、索引核对、导入、引用与定时任务的权限边界。 |
| 24 | 模型及服务异常 | 部分。验证未配置、错误模型能力、缺少索引和向量服务不可用；真实供应商故障未演练。 |
| 25 | 重启恢复 | 部分。构造数据库过期租约，核对换版本、恢复次数封顶、失败及手动重试；未在真实 MySQL 上中止并重启进程。 |
| 26 | 重复上传和索引 | 通过。同库重复内容被拒、整库重复重建返回 `JOB_ACTIVE`。额外以三个 400000 字节 TXT 和 1 MiB 配额验证跨库超限整批回滚，释放空间后成功。 |
| 27 | 通知去重 | 通过。重放已完成任务不增加通知，协议索引流程核对 `INDEXED` 通知。 |
| 28 | 页面刷新 | 通过。Chrome 刷新后重查资料、检索并在移动视口查看高亮来源。 |
| 29 | 原模块回归 | 部分。聊天、录音、个人中心、定时任务、Bot、邮件等现有本地套件通过；未接真实 QQ、邮箱或外部模型。 |
| 30 | 类型、构建、编译、自动化 | 部分。前端类型及构建、后端编译与本地自动化通过；隔离 MySQL/Flyway 的 4 项跳过。 |

## 9. 检索评测

`AiChatIntegrationTest.knowledgeKeywordEvaluation` 通过附件和异步处理链路建立两个库。`实验.md` 包含光谱仪预热 47 秒、校准温度 21 度及安全要求，`manual.md` 包含冷却液每 60 天更换和琥珀色玻璃容器存样。黄金标签按章节定义。6 次调用均为 `KEYWORD`，没有模型请求，额外核对 12 条按库记录的日志。最后一轮原始结果：`backend/target/knowledge-eval.json`。

| 问题 | 应命中 | 实际 Top 3（依次） | 毫秒 |
| --- | --- | --- | ---: |
| 光谱仪预热多久 | 光谱仪 | 光谱仪 | 13.7077 |
| 预热时间和校准温度 | 光谱仪、校准 | 校准、光谱仪 | 7.9499 |
| How often do I replace coolant? | Coolant | Coolant | 5.2029 |
| 什么材质的容器用来存放样本 | Storage | 空 | 4.0348 |
| 开始测量前光谱仪需等多长时间 | 光谱仪 | 光谱仪 | 5.1078 |
| 月球背面陨石坑数量 | 空 | 空 | 5.2587 |

- 5 道正例按题平均的 Recall@3 **0.80**，首个正确排名倒数的平均值 MRR@3 **0.80**。1 道负例空召回 **1/1**。中问英答没有词面交集，关键词策略漏检。
- 返回的 5 个片段有 **5/5** 与数据库中的文档 ID、块 ID、正文、章节和序号相符。该指标衡量来源可核对性，不是生成答案的事实正确率。
- 6 次检索服务调用平均 **6.877 毫秒**，范围 **4.035 至 13.708 毫秒**；含本机 H2 和日志写入，不含网络往返、模型和页面渲染。样本太小，不能用于生产吞吐或向量检索质量承诺。

## 10. 部署、启动与复验

1. 使用隔离 MySQL 和持久附件目录，先备份。按 `backend/.env.example` 配置 `DB_URL`、`DB_USERNAME`、`DB_PASSWORD`、`MODEL_ENCRYPTION_KEY`、`CHAT_ATTACHMENT_DIRECTORY`、`APP_ALLOWED_ORIGINS`、`FRONTEND_URL` 和 `AI_ALLOWED_ORIGINS`。保留原有加密密钥，不把凭据写入前端或 Git。可选设置 `KNOWLEDGE_QUOTA_BYTES`。由后端启动 Flyway，确认 V45 成功，不手动重放 V18。
2. 纯本地检索无需 Qdrant：新建知识库选择“关键词”，不配置 Embedding 和 Rerank，导入文本等到已解析，进入检索测试，再点引用。不要把“已解析”当成“已索引”。识图及聊天另需用户选定相应模型。
3. 向量模式：在后端设置 `QDRANT_URL=http://127.0.0.1:6333` 和独立 `QDRANT_API_KEY`。根目录运行下列命令。[Compose](../deploy/compose.qdrant.yml) 使用 `qdrant/qdrant:v1.16.3`，绑定回环 6333，持久卷 `studyflow_vectors`，健康探针 `/readyz`。若后端也在容器内，使用受保护的服务网络，不公开管理端口。

```sh
docker compose --env-file backend/.env -f deploy/compose.qdrant.yml up -d
docker compose --env-file backend/.env -f deploy/compose.qdrant.yml ps
```

4. `backend` 下运行 `mvn spring-boot:run`；另一终端在 `frontend` 下依次执行 `npm ci`、`npm run dev`。按需将 `VITE_BACKEND_URL` 指向后端，保留 `/api`。登录后访问统计接口应返回本人数据。
5. 在模型服务中添加获授权的 Embedding、可选 Rerank、视觉和聊天模型。选择库的向量模型、策略并重建，等待 `READY`，执行 `index-check`，再在聊天输入框选库和当前聊天模型。旧块缺少 V45 元数据时分批重建，先评估费用。
6. 本地复测：前端依次运行 `npm run typecheck`、`npm run build`、`node --test tests/*.test.mjs`。后端运行 `mvn "-Drecording.browser=true" "-Dstudyflow.ui.integration=true" test`，需可用 Chrome、Node 和前端依赖。本机使用离线 Maven 缓存及 JVM 参数 `-Djdk.net.unixdomain.tmpdir=./target/unavailable-uds`。仅重新评测可运行 `mvn "-Dtest=AiChatIntegrationTest#knowledgeKeywordEvaluation" test`。
7. 仅在隔离 MySQL 上配置 `STUDYFLOW_MYSQL_TEST_URL`、`STUDYFLOW_MYSQL_TEST_USERNAME`、`STUDYFLOW_MYSQL_TEST_PASSWORD` 后运行 `mvn "-Dtest=MySqlMigrationTest" test`，会创建并清理随机测试数据库。另需演练已有资料从 V44 升级后的读取及重建，不能用 H2 初始化代替。
8. 外部验收须先获得测试账号、模型费用和测试资源清理授权。按[接口文档的验收说明](../backend/docs/knowledge-api.md#验收)配置专用进程环境，根目录运行 `node --test backend/scripts/knowledge-live.test.mjs`。另用真实扫描件核对 OCR、启用重排对照排名、检查删除前后真实点数和补偿积压；中断工作进程后重启并核对版本、通知及单次发布。未获授权时不运行该脚本。

### 备份、恢复与回退

在隔离环境先演练。暂停入口写入及后台处理，记录迁移版本、集合配置和时间点，备份 MySQL、原件与加密配置，停止 Qdrant 后一致地备份持久卷，勿复制写入中的卷。恢复到隔离的新卷和相同版本服务，恢复同批数据库、附件及密钥，检查健康、文档和点数、抽样引用、补偿队列与账号隔离后再恢复流量。向量快照不可用时可从原件或缓存重新索引，需先确认成本。回退应用先停新任务，确认旧版本能处理当前策略和任务状态；保留 V45 增量列和迁移记录，不能靠删表或修改旧脚本回退。必要时从同一时间点备份恢复到独立实例再切换。

## 11. 已知限制与未完成项

- 真实 MySQL 迁移、Qdrant 部署与恢复、Embedding、Rerank、视觉及聊天推理、进程重启和多实例竞争没有完整实测。部署前不能据本报告宣称生产 RAG 已通过。
- `TOKEN` 不是供应商专用分词器；复杂公式、多栏论文、跨页表格及扫描件识别需人工检查。未接入额外版面解析服务。
- SQL `LOCATE` 适合小库，不是大规模倒排索引。尚无真实向量与混合策略对比评测、并发压测或跨语言召回保证。`index-check` 比较预期、数据库、向量数量和版本，不能识别数量相同但内容不同的错误。
- 来源为单向快照，不自动同步；OCR 历史仅覆盖已入库的结果。未新增独立工作台出题器、完整原件打包导出或逐句答案事实核验。删除资料不会自动抹去既有聊天回答，也不能撤回已发送给授权模型的片段。
