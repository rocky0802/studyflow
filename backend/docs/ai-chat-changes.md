# 本次 AI 后端交付清单

## 已实现

- 服务商/模型 CRUD、状态切换、用户默认聊天模型、可空模型能力、远程发现/搜索/去重/选择导入与原配置保留。
- AES-256-GCM 随机 nonce 与用户/服务商 AAD 绑定，环境主密钥，固定脱敏，密钥未提交时保留原值。
- 独立 Chat Completions / Responses 请求和流事件适配，统一 AiModelClient、DNS 阶段 SSRF 检查、管理员内网 Origin 白名单、超时、错误类别与测试日志。
- 用户隔离的会话、消息、历史搜索/分页、置顶、改名、模型选择和首条消息截取标题。
- 普通对话、SSE、公开推理摘要、真实 Token usage、实际上游取消、断开连接清理、失败/停止部分内容保存。
- 重新生成、编辑当前分支用户消息、父链选择当前有效历史、最近轮次与字节预算裁剪。
- 单用户/全局任务限制、数据库租约拒绝同会话重复生成、短事务、过期租约修复、请求体上限、认证前置过滤和 CORS。
- 前端必要 API/Store/流式接入，保留页面框架与风格；模型发现选择弹窗、模型测试、编辑与重新生成入口、刷新恢复历史。

## 新增文件

```text
backend/src/main/java/com/studyflow/common/ApiException.java
backend/src/main/java/com/studyflow/common/ApiResponse.java
backend/src/main/java/com/studyflow/common/ApiExceptionHandler.java
backend/src/main/java/com/studyflow/common/security/CurrentUser.java
backend/src/main/java/com/studyflow/common/security/AiRequestFilter.java
backend/src/main/java/com/studyflow/config/AiConfiguration.java
backend/src/main/java/com/studyflow/model/entity/AiProvider.java
backend/src/main/java/com/studyflow/model/entity/AiModel.java
backend/src/main/java/com/studyflow/model/dto/ModelDtos.java
backend/src/main/java/com/studyflow/model/repository/ModelRepository.java
backend/src/main/java/com/studyflow/model/service/SecretCipher.java
backend/src/main/java/com/studyflow/model/service/ModelService.java
backend/src/main/java/com/studyflow/model/client/AiModelClient.java
backend/src/main/java/com/studyflow/model/client/AiHttpTransport.java
backend/src/main/java/com/studyflow/model/client/CallControl.java
backend/src/main/java/com/studyflow/model/client/UrlPolicy.java
backend/src/main/java/com/studyflow/model/client/UpstreamException.java
backend/src/main/java/com/studyflow/model/client/SseParser.java
backend/src/main/java/com/studyflow/model/adapter/ChatCompletionsAdapter.java
backend/src/main/java/com/studyflow/model/adapter/ResponsesAdapter.java
backend/src/main/java/com/studyflow/model/controller/ProviderController.java
backend/src/main/java/com/studyflow/model/controller/ModelController.java
backend/src/main/java/com/studyflow/chat/entity/Conversation.java
backend/src/main/java/com/studyflow/chat/entity/ChatMessage.java
backend/src/main/java/com/studyflow/chat/dto/ChatDtos.java
backend/src/main/java/com/studyflow/chat/repository/ChatRepository.java
backend/src/main/java/com/studyflow/chat/service/ChatContextService.java
backend/src/main/java/com/studyflow/chat/service/ChatService.java
backend/src/main/java/com/studyflow/chat/stream/GenerationTask.java
backend/src/main/java/com/studyflow/chat/controller/ChatController.java
backend/src/test/java/com/studyflow/AiChatIntegrationTest.java
backend/src/test/java/com/studyflow/SseParserTest.java
backend/docs/ai-chat-api.md
backend/docs/ai-chat-changes.md
frontend/src/modules/chat/api/chat.api.ts
frontend/src/modules/chat/composables/useRemoteChatConversations.ts
frontend/src/modules/chat/composables/useDemoChatConversations.ts
frontend/src/modules/provider/components/RemoteModelsDialog.vue
frontend/tests/ai-api.test.mjs
```

## 修改文件

```text
backend/pom.xml
backend/src/main/resources/application.yml
backend/src/main/resources/schema.sql
backend/database.sql
backend/.env.example
backend/.gitignore
README.md（原后端启动说明已整合）
frontend/.env.example
frontend/src/env.d.ts
frontend/src/shared/api/client.ts
frontend/src/layouts/MainLayout.vue
frontend/src/modules/provider/api/provider.api.ts
frontend/src/modules/provider/stores/provider.store.ts
frontend/src/modules/provider/types/provider.types.ts
frontend/src/modules/provider/utils/api-url.ts
frontend/src/modules/provider/views/ProviderView.vue
frontend/src/modules/provider/components/ModelConfigDialog.vue
frontend/src/modules/provider/components/AddProviderDialog.vue
frontend/src/modules/provider/components/CustomProviderDialog.vue
frontend/src/modules/chat/composables/useChatConversations.ts
frontend/src/modules/chat/views/ChatPage.vue
frontend/tests/chat-contracts.test.mjs
```

Maven 新增 Apache HttpClient 5（DNS 校验与真实请求取消）、Spring Boot Test、H2（后两项仅测试）。没有添加前端依赖，没有修改原 auth/weather Controller。

## 验证与范围

实际测试结果以 Maven 的 `target/surefire-reports` 与命令输出为准。集成测试使用本机 HTTP Mock 上游、真实嵌入式 Tomcat 和 H2；包括认证拦截、用户隔离、加密随机性/绑定/脱敏、模型发现与导入、错误码/超时、会话 CRUD、多轮上下文、UTF-8 SSE、真实取消、分支编辑/重生成、过期租约和 CORS。

前端测试包括 POST SSE 一字节 UTF-8/CRLF 分片、终结帧校验、错误解析、配置转换、增量响应与会话切换，以及既有通知/聊天/排版回归。没有用测试跳过、真实付费请求或屏蔽异常制造成功。

生产 MySQL 与真实模型服务未联调；本次没有进行浏览器端真实服务商验收。当前提供单实例任务取消，跨实例协调、完整分支树 UI、原生其他协议、图片/工具/RAG 与主密钥自动轮换见 API 文档的尚未接入说明。

最终结果：Java 17 目标编译与 `mvn package` 成功；后端 20 项测试全部通过（18 项集成测试、2 项 SSE 解析测试，0 跳过）；前端 `npm run typecheck`、`npm run build` 成功，20 项 Node 测试全部通过。可运行 JAR：`backend/target/studyflow-backend-0.0.1-SNAPSHOT.jar`。
