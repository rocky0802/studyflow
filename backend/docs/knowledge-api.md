# StudyFlow 个人知识库

前端共享客户端默认使用 `/api`，Vite 保留前缀，Spring Boot 不另设 context path。用登录账号访问 `/api/knowledge-bases/statistics` 检查部署，未登录应得到 401 而不是 404 或前端 HTML。

## 配置和启动

1. 在 `backend/.env` 或进程环境变量配置现有 `DB_URL`、`DB_USERNAME`、`DB_PASSWORD`、`MODEL_ENCRYPTION_KEY`（32 随机字节的 Base64，已有数据不要更换）、`AI_ALLOWED_ORIGINS`（允许的模型源，包括协议和端口）、`CHAT_ATTACHMENT_DIRECTORY`（持久目录）。MySQL 使用 UTC 连接与会话时区，Java 使用 Instant，前端按 Asia/Shanghai 显示。生产请备份后走 Flyway，不手工重复导入 schema 快照。
2. 整站 Compose 已包含 Qdrant。若单独部署，按 [Qdrant 部署说明](../../docs/qdrant-deployment-and-acceptance.md) 在 Ubuntu 安装。默认只绑定服务器回环地址，不发布 gRPC；Windows 后端通过 SSH 隧道使用 `QDRANT_URL=http://127.0.0.1:16333`。将与服务器相同的 `QDRANT_API_KEY` 写入本机忽略的 `backend/.env`，不要放进 `VITE_*` 或 Git。

```sh
bash deploy/install-qdrant.sh
```

3. 启动后端并确认 Flyway 从已有版本升级至 V45 或更新版本；不要重跑 V18。`KNOWLEDGE_QUOTA_BYTES` 默认每人 1 GiB，按所有库引用的文件大小之和计算配额，共享附件跨库分别计数。Vite 可设 `VITE_BACKEND_URL`，浏览器使用 `VITE_API_BASE_URL=/api`。Nginx 示例见 `deploy/nginx-studyflow-api.conf`，保留 `/api`，关闭响应缓冲。配置 `FRONTEND_URL`、`APP_ALLOWED_ORIGINS` 为实际访问源，公网必须使用 HTTPS。
4. 在「模型服务」添加或选择已启用的服务商与精确模型 ID。Embedding 使用 `OPENAI_EMBEDDINGS`，能力 `TEXT_INPUT` + `EMBEDDING`，兼容 `POST /v1/embeddings`，请求 `model,input[]`，响应 `data[].index,embedding[]`。可选 `RERANK` 协议要求 `query,documents,top_n` 和 `results[].index,relevance_score`。测试模型会实际请求服务，可能产生费用；发现模型不代表可推理。登录用户的模型凭证复用原加密存储，不需要给浏览器配置 Qdrant 密钥。
5. 没有 Embedding 时文档停在 `PARSED`，可显式选 `KEYWORD` 检索。仅本地文本检索请同时留空 Embedding、Rerank，不发起问答或识图。`VECTOR`（默认）和 `HYBRID` 必须配置 Embedding 和 Qdrant，不静默降级。设置 Embedding 后即使使用关键词查询也会在入库时向量化；任何策略配置了 Rerank 都会发送命中候选。更换 Embedding 配置 ID 或分块参数会重建，同一 ID 的上游地址、实际模型或维度改变时请手动重建。识图、转录、向量、重排和问答使用所选供应商，请先确认授权和费用。

## HTTP 接口

下表路径统一加 `/api`，使用当前用户 Bearer 认证，不接受客户端指定用户。JSON 采用项目统一响应，文件及 SSE 除外。

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| GET / POST | `/knowledge-bases` | `keyword` 搜名称、描述、标签；`category`、`sort=created/updated/documents`、`page=1&pageSize=24` / 创建（仅 `name` 必填） |
| GET / PATCH / PUT / DELETE | `/knowledge-bases/{id}` | 详情、编辑、置顶、删除 |
| GET | `/knowledge-bases/statistics`、`/knowledge-bases/events`、`/knowledge-bases/attachments` | 汇总、最近 50 条通知、可复用附件 |
| POST | `/chat/attachments?name=...` | 原始文件字节，`application/octet-stream`，先取得附件 ID |
| GET / POST | `/knowledge-bases/{id}/documents` | 分页 / `{attachmentId,name?,sourceType?,sourceId?,extractedText?}`，返回队列状态 |
| POST | `/knowledge-bases/{id}/documents/batch` | `{attachmentIds:[...]}`，在同一事务中登记任务，返回新加入的资料，跳过重复内容 |
| POST | `/knowledge-bases/{id}/imports/notes/{note}` | 以本人当前笔记正文创建 Markdown 快照 |
| GET | `/knowledge-bases/ocr-records?page=1` | 每页 10 份本人已解析的 OCR 来源资料 |
| POST | `/knowledge-bases/{id}/imports/ocr/{document}` | 复用 OCR 资料的附件及校对结果 |
| POST | `/recordings/{recordingId}/knowledge/{baseId}` | 录音内容快照，返回文档 ID |
| GET / PATCH / DELETE | `/knowledge-documents/{id}` | 状态、重命名、删除 |
| GET | `/knowledge-documents/{id}/chunks`、`/preview`、`/download`（同文档前缀） | 分块分页、正文预览、原件下载 |
| GET | `/knowledge-documents/{id}/index-check` | 仅 READY，返回 `indexVersion,expected,stored,vectors,consistent`，核对当前版本数量而非逐点内容 |
| POST | `/knowledge-documents/{id}/{reparse或reindex或scan}` | 重新提取、使用正文缓存重建、显式逐页识别 PDF |
| GET | `/knowledge-tasks/{id}` | 当前任务，ID 与文档相同 |
| POST | `/knowledge-tasks/{id}/{cancel或retry}` | 取消或重试；任务操作可带 `?version=当前indexVersion` |
| POST | `/knowledge-bases/{id}/reindex` | 整库重建 |
| POST | `/knowledge-bases/{id}/retrieve` | `{question,topK?,threshold?,strategy?,documentIds?,pageNumber?,section?}`，页码从 1 起，章节使用分块中的完整标题 |
| POST | `/knowledge/retrieve` | `{baseIds,query}`，query 与单库检索同结构；不指定 strategy 时分别使用各库设置 |
| POST | `/knowledge-bases/{id}/chat`、`/chat/stream`、`/chat/completions` | 单库 SSE、通用 SSE、普通问答 |

多库检索示例（不是问答）：

```json
{"baseIds":["库ID一","库ID二"],"query":{"question":"预热时间和校准温度","strategy":"KEYWORD","topK":3}}
```

返回 `strategies`（库 ID 到实际策略）、`latencyMs`、`citations[]`。片段 `id` 为块 ID；`score` 是可空余弦相似度，`rankScore` 是倒数排名融合分，`rerankScore` 仅重排时存在。`topK` 为 1 至 20；`threshold` 为 -1 至 1，仅约束向量分支。无可用分块返回 `NO_CHUNKS`，空命中返回空数组。重复内容、容量不足和整库重建冲突分别返回 409 `DUPLICATE_DOCUMENT`、`KNOWLEDGE_QUOTA`、`JOB_ACTIVE`。

使用已有 `POST /chat/conversations` 创建会话，传入 `modelConfigId`。问答请求示意：

```json
{"conversationId":"会话ID","modelConfigId":"对话模型配置ID","content":"如何操作？","knowledge":{"baseIds":["知识库ID"],"documentIds":[],"allowGeneral":false}}
```

最多 5 个库，限定资料时只可选 1 个库、最多 50 份资料。`start` 事件提供实际进入上下文的 `citations`，编号从 1 开始，随后 `delta`、`done` 或错误。普通请求返回 `message.citations`。没有可用索引返回 `NO_INDEX`，无召回且禁止通用回答返回 `NO_MATCH`，不会假装命中。来源是提供给模型的候选证据，不保证生成内容逐句正确，请核对原文。删除或重建会使旧引用失效，不会撤回已发给服务商的资料或抹去历史回答。

## 存储、检索与恢复

- `knowledge_base` 保存配置和标签；`knowledge_document` 兼作当前任务，记录附件引用、版本、租约、状态及正文缓存；`knowledge_chunk` 保存正文、页码、章节及序号。`knowledge_turn` 关联现有助手消息，记录选择、片段 ID、分数和耗时。`knowledge_vector_cleanup` 保存按旧版本清理的补偿任务。通知复用 V5；原文件仍由附件模块和 TTL 管理。
- 两个工作线程从数据库认领任务，租约 240 秒，过期重领时换版本。`QUEUED → PARSING → CHUNKING → PARSED` 或 `EMBEDDING / INDEXING → READY`；失败、取消可重试。提交索引前验证响应维度、非零有限向量；每批最多 16 段。Qdrant 必须返回完成状态。取消阻止下一批和旧版本发布，不能撤回在途请求或已发生费用。
- 复用隔离解析子进程、POI、PDFBox 和文本解析器。扫描页默认不发送，主动选“扫描件识别”后每页请求一次视觉模型，最多 20 页；结果可能漏识别公式、表格、复杂版式。正文上限 100 万 UTF-16 单元，最多 5000 段。分块默认 512 个 Unicode 码点、重叠最多 64 个，按结构可减少重叠，UTF-8 字节估值仅用于预算，非真实 Token 数。大工作簿受子进程堆限制，超限需拆分。
- `splitStrategy=STRUCTURE/WINDOW/TOKEN`，最后一种按本地词法单位分窗，不等于模型计费用量。V45 为新块保存 `tokenCount`、`contentHash`；旧块及 Qdrant 的页码、章节等新元数据需手动重建补齐。自动恢复最多 3 次，之后转失败，可手动重试。`knowledge_retrieval_log` 按库记录策略、模型 ID、命中数及耗时，不含问题或原文。
- 共用向量集合按上游地址、端点、模型和实际维度区分。查询强制用户、库和可选文档过滤，再由 SQL 核对所有权、可用状态、片段和版本。默认每库 Top K 5，混合模式将向量与中文双字、英文词项的 SQL 召回按 RRF 融合。不同库交替取结果并去重，不直接比较不同向量空间的分数。删除立即在 SQL 失效，向量清理异步重试，检查补偿表积压；备份需覆盖 MySQL、Qdrant 和原文件。
- 导入为快照而非双向同步，源笔记、录音或 OCR 更新后需要重新导入。云录音包括全段时间、转写和已有的总结、知识点及标记。定时任务可指定复习资料，每次按任务所有者权限检索。更多限制见 `docs/knowledge-rag-report.md`。

## 验收

`mvn -f backend/pom.xml -Dstudyflow.ui.integration=true package` 包含 Vue/JSDOM、嵌入式 Tomcat、H2 联调及本地 HTTP 协议夹具，不证明外部语义质量。真实 MySQL 的专用测试环境要求见 [开发与验证约定](../../docs/development.md#mysql-迁移验收)。

真实服务验收脚本只允许专用测试账号。确认允许模型费用及删除本次脚本创建的测试资料、会话、知识库和附件后，向进程提供 `STUDYFLOW_RAG_CONFIRM=paid-test-and-cleanup`、`STUDYFLOW_RAG_API`（含 `/api`）、`STUDYFLOW_RAG_TOKEN`（短期测试令牌）、`STUDYFLOW_RAG_EMBEDDING`、`STUDYFLOW_RAG_CHAT`（两个模型的配置 ID）。运行 `node --test backend/scripts/knowledge-live.test.mjs`。不配置确认值时跳过，禁止使用生产账号。脚本验证唯一答案、干扰文档、片段、编号及删除后停止召回；不验证物理清理，另需在受保护的运维环境核对补偿队列和对应版本的向量。测试会产生处理通知及供应商调用记录。
