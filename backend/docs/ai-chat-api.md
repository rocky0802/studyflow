# AI 模型服务与智能对话接口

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

`providerType` 是品牌/预设标识，可使用 openai-compatible、openai、deepseek、qwen、zhipu、moonshot、siliconflow、ollama、custom。协议由 `endpointType` 决定，目前支持 `openai-chat-completions`、`openai-responses`。Anthropic/Gemini 可保存配置，但调用明确返回 `PROTOCOL_NOT_SUPPORTED`，不伪装兼容。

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
| GET | `/api/ai/models/available` | 用户已启用且服务商已启用的 CHAT 配置 |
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

能力为三态（true/false/null），不按模型名称推断。远程导入的能力为未知；发现不等于测试成功。支持保存 CHAT、EMBEDDING、RERANK、IMAGE、AUDIO、VISION、OCR、ASR、TTS 类型配置，目前推理只开放 CHAT 文本模型，不接受图片或执行工具调用。

连接测试返回 `success/httpStatus/latencyMs/modelName/errorType/message/testedAt/testType`，写入 `ai_model_test_logs`。成功状态码来自实际上游响应，Token 数据来自实际响应。测试请求超时上限 10 秒，普通生成沿用服务商 1～180 秒设置。区分 400/401/403/404/429/500/502/503 等上游 HTTP 错误、TIMEOUT、DNS_FAILURE、NETWORK_ERROR。错误消息使用安全映射，不回传可能含密钥/提示词的上游原始错误体。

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

普通响应 `{ conversationId, taskId, message }`；即使上游失败也返回持久化的 message，其 status 为 failed/stopped，前端需检查 status。请求准备阶段的非法参数、停用模型、越权或重复生成，返回对应的 HTTP 错误，不创建冲突消息。

上下文仅沿 headMessageId 的父链加载；排除旧分支和非 completed 回复，最多保留最近 12 对完整 user/assistant 与最新用户消息。系统提示词与最新问题优先；历史按完整轮次裁剪，最新问题自身超预算时拒绝请求。UTF-8 字节估算用于保守预算，并非真实 Token 使用量，绝不写入实际 usage 字段。未提供 usage 的上游响应，其数据库 Token 字段为 null。

Chat Completions 不转发隐藏 reasoning_content；Responses 只接收公开的 reasoning summary 字段。未自行生成或推断任何隐藏思维链。

## SSE 协议

`Content-Type: text/event-stream`，使用 fetch POST 与 Bearer Token。每帧包含 `event:` 和 JSON `data:`，以空行结束，UTF-8 编码。不要通过 URL 携带登录 Token。

| event | data |
| --- | --- |
| start | `{ conversationId, taskId, userMessageId, messageId }` |
| delta | `{ content: "增量文本" }` |
| reasoning | `{ content: "上游公开推理摘要增量" }`，仅 Responses summary |
| usage | `{ promptTokens, completionTokens, totalTokens }`，缺失值可为 null |
| done | `{ taskId, messageId, status: "completed", message: "" }` |
| error | `{ taskId?, messageId?, status?, code?, message }` |
| stopped | `{ taskId, messageId, status: "stopped", message: "" }` |
| heartbeat | `{ taskId }`，约 10 秒一次，用于连接存活与断开检测 |

`done/error/stopped` 是终结事件。正常的 done/stopped 和上游失败 error 在消息落库后发送；保存失败单独发送 PERSISTENCE_ERROR，需刷新检查。生成过程中不逐 Token 写数据库；完成、失败、主动取消时一次保存完整或部分内容。异常结束且未收到终结事件时，前端报告断流并重新获取历史记录。

停止请求会取消 Apache HttpClient 的实际请求和响应连接；停止确认与最终数据库状态之间存在短暂异步窗口。前端断开后通过发送异常、Emitter 回调或心跳检测取消上游。单用户最多同时 2 个任务，全局最多 16 个；同一会话通过数据库租约拒绝重复生成。任务租约 240 秒，超过最长生成时间；进程重启后的旧租约在下一次查询/生成时修复为 failed。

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

真实 MySQL 与付费服务商需在你的运行环境完成最终联调；当前验证使用 H2 MySQL 模式与 Mock 上游。非 OpenAI 协议原生适配、图片/工具调用、RAG、完整分支树 UI、分布式任务取消及主密钥自动轮换未实现。浏览器桌面推送及其他通知业务不在本次后端范围内。
