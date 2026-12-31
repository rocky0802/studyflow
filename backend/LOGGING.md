# StudyFlow 后端运行日志

排查一次失败请求时，先从浏览器网络面板取得响应头 `X-Trace-ID`，在六类日志中按 `traceId=` 搜索。没有响应头时，按时间、接口和状态从 `studyflow-access.log` 找到编号。**HTTP 成功、模型生成成功、结果保存成功是三个不同的判断**，尤其是 SSE 已经返回 200 后仍可能失败。

## 目录和配置

默认写入 **Java 进程工作目录** 下的 `./logs`，不是相对于 JAR 文件。从 `backend` 启动时即 `backend/logs`。服务部署推荐独立、绝对、可写且不公开访问的目录；不同实例不要共享同一组活动文件。

| 活动文件 | 主要内容 |
| --- | --- |
| `studyflow-access.log` | `event=http`，路由、方法、操作、开始时间、最终状态、耗时、异常分类、慢请求、SSE 标识 |
| `studyflow-error.log` | 各分类中 `ERROR` 的额外副本，便于定位不可恢复故障 |
| `studyflow-ai.log` | 对话、模型调用、图片、提示词、联网搜索、语音转录、OCR、向量检索 |
| `studyflow-task.log` | 调度、后台队列、附件和知识库处理、异步异常、邮件投递 |
| `studyflow-security.log` | 认证操作、认证失败、拒绝访问及运行层安全事件 |
| `studyflow-app.log` | 启动记录、工作台、笔记、Bot、邮件、通知、个人中心等其他模块，以及安全处理后的框架诊断 |

每个事件写原分类一次，只有 `ERROR` 另写错误文件。统计时不要重复计入错误副本。**仅查 error 文件会漏掉限流、冲突、超时、重试和降级等 WARN。** 同一业务流程可能经过多个文件。

`src/main/resources/application.yml` 的 `studyflow.logging` 绑定下列环境变量。修改后重启后端生效。

| 环境变量 | 默认值 | 含义 |
| --- | --- | --- |
| `STUDYFLOW_LOG_DIR` | `./logs` | 活动日志及 `archive/` 的父目录 |
| `STUDYFLOW_LOG_MAX_HISTORY` | `5` | 含当天的保留自然日数，至少 1，超过 5 按 5 处理 |
| `STUDYFLOW_LOG_MAX_FILE_SIZE` | `50MB` | 每个活动文件的大小滚动阈值 |
| `STUDYFLOW_LOG_TOTAL_SIZE_CAP` | `1GB` | 六类归档的合计预算，必须至少为单文件阈值的 6 倍 |
| `STUDYFLOW_LOG_LEVEL` | `INFO` | `runtime` 日志级别。临时用 `DEBUG` 查看模型路由；设为 `WARN` 或 `ERROR` 会隐藏正常访问和成功事件 |
| `STUDYFLOW_LOG_STARTUP_CONSOLE_LEVEL` | `INFO` | 仅控制启动摘要。`INFO` 显示开始和结果，`ERROR` 仅显示失败，`OFF` 关闭摘要，不影响 `WARN`/`ERROR` 诊断和文件记录 |
| `STUDYFLOW_LOG_SLOW_MS` | `2000` | 非 SSE 请求耗时达到此毫秒数时标为 `slow=true`，记 WARN |

### 保留和容量

- 按 JVM 本地日期和大小滚动，GZIP 文件名为 `archive/studyflow-<分类>.yyyy-MM-dd.<序号>.log.gz`。默认保留当天和前 4 个自然日，不是精确到秒的 120 小时。日志行首为 JVM 本地时间，`startedAt` 的 `Z` 表示 UTC。
- 启动时清理过期归档和已过期的活动文件，滚动时由 Logback 执行清理，另有每小时一次的空闲文件滚动检查和过期归档扫描。停机期间不会执行清理，重启时补清。只处理符合六类命名规则的文件，不清理其他目录和数据库历史。
- 默认每类归档约 170.67 MiB，分类间不借用预算。高流量分类可能提前淘汰旧归档。1 GiB 不是磁盘占用硬上限：另需预留六个活动文件约 300 MiB、单条跨阈值的超量、压缩和异步清理期间的临时空间。
- 启动摘要写到标准输出；达到日志级别的 `WARN` 和 `ERROR` 诊断同时以 UTF-8 写到标准错误和分类文件。控制台沿用文件的脱敏规则，保留异常类型、因果链、定位行和追踪 ID，不输出原始异常消息。普通 `INFO` 以下诊断不刷控制台。
- 文件共用一个 4096 条的有界异步队列，队列满时等待，不按等级主动丢弃。Logback 正常关闭时等待排空。慢盘可能增加业务延迟；强杀、断电或磁盘不可写时不保证落盘。不要再用外部工具同时切割活动文件。
- 日志目录不可写不影响控制台诊断，但不会把普通日志回退到控制台。请独立监测挂载、目录权限、容量、inode 和日志是否持续写入；修复后必要时重启并核实新日志。

## 查看日志

### Windows PowerShell

下面假定当前位于后端工作目录。若自定义了目录，将 `$dir` 改为实际路径。跟随输出的命令按 `Ctrl+C` 退出。

```powershell
$dir = '.\logs'
$id = '替换为响应头中的 X-Trace-ID'
Select-String -SimpleMatch -Pattern "traceId=$id" -Path "$dir\studyflow-*.log"
Select-String -SimpleMatch -Pattern 'status=500' -Path "$dir\studyflow-access.log"
Get-Content "$dir\studyflow-ai.log" -Tail 100 -Wait -Encoding UTF8
```

### Ubuntu

```bash
cd /var/log/studyflow
id='替换为响应头中的 X-Trace-ID'
grep -hF "traceId=$id" studyflow-*.log | sort
zgrep -hF "traceId=$id" archive/studyflow-*.log.gz | sort
grep -F 'status=500' studyflow-access.log | tail -n 30
grep -F 'event=model_call' studyflow-ai.log | grep -F 'result=failed' | tail -n 20
less -S studyflow-error.log
tail -n 100 -F studyflow-access.log studyflow-error.log
```

`archive/` 在首次滚动前可能还不存在。跨文件排序只能近似反映时间顺序，同一毫秒内要结合事件和业务 ID 判断。若由 systemd 管理，设置服务的 `STUDYFLOW_LOG_DIR=/var/log/studyflow` 并确保运行用户有目录创建、写入、重命名和清理权限。

### Docker 和 1Panel

仓库的 `deploy/compose.qdrant.yml` 属于向量数据库。以下是**合并到实际后端服务**的 Compose 片段，不是独立部署文件，也不更改现有服务器。服务名、路径按实际环境调整：

```yaml
services:
  backend:
    environment:
      STUDYFLOW_LOG_DIR: /app/logs
      STUDYFLOW_LOG_MAX_HISTORY: "5"
      STUDYFLOW_LOG_MAX_FILE_SIZE: 50MB
      STUDYFLOW_LOG_TOTAL_SIZE_CAP: 1GB
      STUDYFLOW_LOG_LEVEL: INFO
      STUDYFLOW_LOG_SLOW_MS: "2000"
    volumes:
      - /var/log/studyflow:/app/logs
```

1. 预先准备宿主机目录，授权容器实际 UID/GID 读写，限制其他用户访问。1Panel 在后端容器或编排配置中配置同样的目录映射和环境变量，不要挂载到网站公开目录。
2. 部署时按变更流程重建后端容器以应用挂载。保留宿主机目录并在新容器复用，才能在删除旧容器后继续检索历史文件。已存在的容器内日志不会因新增挂载而自动迁移。
3. 在宿主机验证六个活动文件和请求后的新行。`docker logs` 可快速看启动摘要和告警，有完整链路需要时查分类文件。

```bash
docker exec <容器名> tail -n 100 /app/logs/studyflow-ai.log
tail -n 100 -F /var/log/studyflow/studyflow-error.log
```

将 `<容器名>` 替换为实际名称；精简镜像若无 `tail`，直接查宿主机目录即可。

## 按链路排障

### 启动记录

在 `studyflow-app.log` 搜索 `module=startup`。日志系统初始化后，`application_starting` 记录进程 PID、Java 和 Spring Boot 版本；只有出现 `application_ready` 才表示启动成功，`port` 是实际监听端口，`ms` 是启动耗时。`application_failed` 表示启动失败，异常类型和定位信息也会写入 `studyflow-error.log`。这些文件记录不受 `STUDYFLOW_LOG_LEVEL` 调高的影响。日志系统本身初始化前的失败可能没有文件记录。

在控制台或 `studyflow-error.log` 查 `event=application_failed`。若是监听端口冲突，启动摘要和结构化诊断都包含被占用的端口。如果出现 `FlywayValidateException`，可识别的框架诊断会带 `migrationVersion` 和 `migrationIssue`（`missing` 缺少历史脚本、`checksum` 校验值不符、`failed` 历史迁移失败）。核对部署包里的迁移文件和数据库历史，不要直接跳过校验或重写历史。

### HTTP 500 和数据库错误

1. 用响应头 `X-Trace-ID` 或错误响应中的追踪编号查 `event=http`，核对 `method`、`route`、`operation`、`status`、`ms` 和 `exception`。`X-Request-ID` 对应 `requestId`。服务端生成两个独立 UUID，不沿用任意客户端编号。无路由模板时只记录受控前缀；成功静态资源和部分健康检查不写访问行。
2. 同一 `traceId` 查 `event=request_failed` 及更早的业务错误。`exception` 为外层类型，依次查看 `cause` 直至根因；`at=类.方法:行号` 指向抛出点和关键业务栈。业务 `code`、数据库 `sqlState` 和 `vendorCode` 仅在可获得时输出。用相同版本源码定位行号。
3. 被全局处理器映射为 409 的数据约束冲突查原分类 WARN；其他数据访问异常映射为 500。认证失败优先查 `security`。若只有网关错误、无追踪头和访问行，先检查请求是否到达后端、日志级别和日志目录是否可写。

### 模型、SSE 和聊天保存

1. 按 `traceId`、`conversationId` 或 `taskId` 找 `generation_started`，再查 `event=model_call`。每次进入模型传输入口独立生成 `callId`；HTTP 客户端关闭自动重试，因此每次 `attempt=1`。同一任务可以有多次调用，业务重试另查 `executionId`、`retry`，不能按 Trace ID 将所有调用视为一次或简单累加。
2. 看 `provider`、`providerId`、`model`、`protocol`、`status` 和 `upstreamId`。`phase=endpoint/prepare/connect/http/response/consumer/health` 分别指地址处理、准备、连接、HTTP 响应检查、读取解析、下游消费和健康通知；`received` 只表示传输处理完成。`401/403` 查供应商认证，`429` 查限流，`DNS_FAILURE`、`TIMEOUT`、`TRUNCATED_STREAM` 分别指向域名解析、超时和不完整响应流。
3. `effort` 是请求档位，`sentEffort` 是适配器请求体中的实际档位，二者不能证明供应商执行了多少推理。`firstMs` 为首次观察到非空文本或推理摘要的耗时，非流式在解析完成后才能观察，`ms` 是该事件对应的总耗时。不能从响应快慢推断推理档位。
4. `inputTokens`、`outputTokens`、`totalTokens`、`reasoningTokens` 只取上游 `usage` 提供的有效非负整数。缺失或无效为 `UNKNOWN`，显式零才为 `0`；流式取观察到的最新用量快照，不对重复事件累加，不用输入长度或档位推算。
5. `user_stop_requested` 表示主动停止，`shutdown_cancel` 表示服务关闭。`sse_detached continuing=true` 表示当时客户端已断开而生成仍可继续；无法仅凭断开判断是否切页、网络中断或关闭浏览器。SSE 按连接结束时间记耗时，不按普通阈值判慢。看 `generation_failed`、`save_failed`、`lease_lost` 和 `generation_finished` 的 `result/saved/detached` 确认最终结果。`saved=true` 也可能是保存了失败状态。

### 异步任务和工作台

HTTP 派生线程通过 `TaskDecorator` 或 `Trace.wrap` 继承必要 ID，结束时恢复原 MDC。独立调度、持久化队列消费使用新 Trace，`requestId=UNKNOWN` 不等于追踪失败。跨请求按业务标识关联：

| 场景 | 检索顺序 |
| --- | --- |
| 知识库 | `document_queued` 的 `documentId` → `parse_started` / `parse_completed` → `chunks_saved` → `index_completed` 或 `document_failed phase=...`；入队日志不是事务提交凭据 |
| 定时任务 | `taskId` → `executionId` → `execution_started` 的 `trigger/scheduledAt/startedAt` → `retry_planned` / `execution_failed` / `execution_finished`；竞争或过期认领查 `claim_skipped/stale_claim` |
| 通知 | `delivery_staged` 的 `taskId` → `email_delivery` 的 `attempt/status/result` 或 `delivery_job_failed` |
| 工作台 | 在 app 查 `module=workspace` 的 `suggestion_cache_hit`、`suggestion_generated`、`advice_busy`、`invalid_advice`、`advice_unavailable`，再跨文件查同一 Trace 的模型调用或数据库错误；`fallback=rule` 表示使用规则降级 |

### 本机测试实际输出

以下是 2026-12-26 测试日志原行，使用本机模拟上游，非生产用户或线上计费用量。第一条是独立 HTTP 请求；后两条来自同一次直接发起的后台生成，HTTP 200 后流截断，失败状态已保存。

```text
2026-12-26 13:26:20.460 level=INFO app=studyflow-backend thread=main traceId=cfba028b-a30a-4177-844b-96232de49a63 requestId=3a04132d-57e5-457f-a959-d9a51e2abc64 userId=101 class=com.studyflow.logging.AccessFilter module=access event=http method=POST route=/api/location/reverse-geocode operation=reverse startedAt=2026-12-26T05:26:20.451949900Z status=200 ms=8 result=success exception=none slow=false sse=false
2026-12-26 13:26:12.624 level=WARN app=studyflow-backend thread=studyflow-ai-3 traceId=a857a2e2-c8c8-4a84-b8bd-4b8f750513ec requestId=UNKNOWN class=com.studyflow.model.client.AiHttpTransport module=model event=model_call callId=c332ba14-5583-452c-b579-5c41f82b51b5 attempt=1 provider=custom providerId=951480fc-d45f-4e58-bebc-74b2cb420d2f model=fixture-chat protocol=chat/completions stream=true effort=UNKNOWN sentEffort=UNKNOWN status=200 upstreamId=UNKNOWN firstMs=2 ms=3 phase=response result=failed inputTokens=7 outputTokens=3 totalTokens=10 reasoningTokens=2 exception=com.studyflow.model.client.UpstreamException code=TRUNCATED_STREAM at=com.studyflow.model.adapter.ChatCompletionsAdapter.lambda$streamChat$3:95 at=com.studyflow.model.client.AiHttpTransport.lambda$send$6:147 at=com.studyflow.model.client.AiHttpTransport.send:127 at=com.studyflow.model.client.AiHttpTransport.send:104
2026-12-26 13:26:12.625 level=INFO app=studyflow-backend thread=studyflow-ai-3 traceId=a857a2e2-c8c8-4a84-b8bd-4b8f750513ec requestId=UNKNOWN class=com.studyflow.chat.service.ChatService module=chat event=generation_finished result=failed saved=true detached=false ms=3
```

## 维护和变更清单

统一使用 `Events` 的受控字段和事件名，不传请求/响应对象、配置实体、异常原文、密钥、令牌、用户正文或完整 URL。捕获后需要包装时保留 cause；不要在逐 Token 回调里写日志。`SafeLayout` 对未标记的第三方消息只保留来源、类型和栈定位信息，第三方纯文本告警细节不可见。日志仍含内部业务 ID，应限制读取和对外分享。该机制是运行诊断，不替代现有业务历史或独立审计凭据。

**新增**：`backend/LOGGING.md`、`backend/src/main/resources/logback-spring.xml`，以及 `backend/src/main/java/com/studyflow/` 下的 `logging/AccessFilter.java`、`logging/Trace.java`、`logging/Events.java`、`logging/SafeLayout.java`、`logging/RuntimeFiles.java`、`model/client/ModelAttempt.java`。**配置修改**：仓库根 `.gitignore` 和 `backend/src/main/resources/application.yml`。

以下按模块列出本次调整过的业务文件，路径相对于 `backend/src/main/java/com/studyflow/`。普通 HTTP 操作和未捕获的请求异常由过滤器、全局处理器统一记录，不为每个方法重复打点。

| 模块及覆盖 | 文件 |
| --- | --- |
| 请求、认证、登录退出、拒绝访问、异常链、线程池、追踪头 | `common/ApiException.java`、`common/ApiExceptionHandler.java`、`common/security/AiRequestFilter.java`、`common/security/CurrentUser.java`、`auth/AuthController.java`、`auth/AuthService.java`、`config/AiConfiguration.java`、`mail/MailCorsConfiguration.java` |
| 用户统计降级、头像、邮箱和学习档案异常 | `user/UserProfileService.java`、`user/AvatarService.java`、`user/UserEmailService.java`、`learningprofile/service/impl/LearningProfileServiceImpl.java`、`chat/context/LearningProfileContextProvider.java` |
| 模型配置操作、路由、连接测试、网络及 JSON 错误、调用计时和用量 | `model/client/AiHttpTransport.java`、`model/client/CallControl.java`、`model/client/UpstreamException.java`、`model/client/UrlPolicy.java`、`model/adapter/ChatCompletionsAdapter.java`、`model/adapter/ResponsesAdapter.java`、`model/service/ModelService.java`、`model/service/SecretCipher.java`、`model/repository/ModelRepository.java`、`model/router/ModelRequestRouter.java` |
| 对话、SSE、持久化、提示词优化、搜索和降级 | `chat/service/ChatService.java`、`chat/stream/GenerationTask.java`、`chat/repository/ChatRepository.java`、`chat/service/ChatToolService.java` |
| 图片生成和编辑、结果存储、音频转录 | `model/adapter/OpenAiImagesAdapter.java`、`model/adapter/TranscriptionAdapter.java`、`model/service/impl/ImageServiceImpl.java`、`model/service/ImageStorage.java`、`chat/router/MultimodalRouter.java` |
| 附件上传、存储、解析、清理 | `attachment/storage/AttachmentStorage.java`、`attachment/parser/DocumentProcessor.java`、`attachment/service/impl/AttachmentServiceImpl.java` |
| 文档入队、提取、OCR、切块、Embedding、Qdrant、RAG、重排 | `knowledge/service/impl/KnowledgeServiceImpl.java`、`knowledge/task/KnowledgeWorker.java`、`knowledge/rag/KnowledgeExtractor.java`、`knowledge/rag/QdrantStore.java`、`knowledge/service/impl/RetrievalServiceImpl.java` |
| 工作台每日建议、缓存和降级、学习会话过期、笔记保存和生成 | `workspace/service/DailySuggestionService.java`、`workspace/service/LearningSessions.java`、`notes/NotesController.java` |
| QQ Bot 原业务日志分类镜像、回调、网关、重连、消息回复和状态保存 | `bot/BotRepository.java`、`bot/BotService.java`、`bot/QqBotTokenService.java`、`bot/QqOfficialBotService.java`、`bot/QqOfficialGatewayManager.java`、`bot/service/impl/BotHistoryServiceImpl.java` |
| 定时调度、手动执行、争抢、重试和通知 | `tasks/TaskScheduler.java`、`tasks/ScheduledTaskService.java` |
| SMTP/IMAP、发件保存、通知暂存、队列投递和 SSE | `mail/MailService.java`、`notification/task/EmailWorker.java`、`notification/listener/NotificationListener.java`、`notification/service/NotificationStream.java`、`notification/service/impl/PreferenceServiceImpl.java` |
| 天气及定位外部调用异常链 | `weather/client/OpenMeteoClient.java`、`location/client/GeocodingClient.java`、`location/service/impl/LocationServiceImpl.java` |

**测试**（相对 `backend/src/test/java/com/studyflow/`）：新增 `logging/RuntimeLoggingTest.java` 和 `model/client/ModelAttemptTest.java`，修改 `AiChatIntegrationTest.java` 中工作台活动的时间夹具，避免数据库和 Java 查询时间边界竞争。后端目录运行 `mvn test`，可用 `-Dstudyflow.logging.directory=target/test-logs` 隔离测试日志。滚动、过期、容量和不可写测试使用独立临时目录。真实 MySQL 测试需要专用的 `STUDYFLOW_MYSQL_TEST_URL`，UI 联调需要 `studyflow.ui.integration`，不要把测试指向生产数据库。
