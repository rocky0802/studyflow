# StudyFlow 后端

现有 Spring Boot 3.3.5 / Java 17 / Spring MVC / JDBC 工程，包含邮箱认证、天气预留接口、AI 模型管理和持久化智能对话。接口、SSE 事件与完整调用示例见 [AI 与聊天 API 文档](docs/ai-chat-api.md)，新增/修改文件见 [交付清单](docs/ai-chat-changes.md)。

邮件收发 API、安全配置和本地 HTTP、内网 HTTP、公网 HTTPS 部署说明见 [邮件收发接口与部署](docs/mail-api.md)。

## 启动与联调

需要 JDK 17+、Maven 和可访问的 MySQL 8。默认连接 `192.168.1.211:3306/studyflow`。本机数据库连接参数统一放在 `backend/.env`，该文件由 Spring Boot 启动配置自动导入并已加入忽略规则。复制 `.env.example` 后填写 `DB_PASSWORD`，不要把真实密码写入源码或提交到仓库。已有用户表不删除、不清空；没有引入新的认证系统或重构 weather。

1. 确认默认 MySQL 服务可从开发机访问，并已创建 `studyflow` 数据库。启动时由 Flyway 按顺序执行 `src/main/resources/db/migration/` 中的迁移；空库从 V1 开始，已有旧版表结构的数据库以 V1 为基线继续升级。`spring.sql.init.mode=never`，不会额外执行 `schema.sql`。
2. 在 `backend` 目录复制 `.env.example` 为 `.env`，再填写数据库密码。IntelliJ 的 `StudyflowApplication` 工作目录设为 `backend`，无需在 IDE 中重复填写数据库变量。
3. 在安全环境首次生成一个 32 字节随机主密钥，Base64 后保存为 `MODEL_ENCRYPTION_KEY`。后续启动沿用同一主密钥；不要每次启动重新生成，否则无法读取已有服务商密钥。不要提交真实值。没有主密钥时，保存 API Key 会明确返回 503。
4. 模型服务 Base URL 支持 HTTP 和 HTTPS，不进行域名解析或私网 Origin 白名单校验。填写可访问的完整服务地址，例如 `http://192.168.1.211:3000/v1`。
5. 启动后端，再启动前端。前端 Vite 代理保留 `/api`，不要增加 rewrite。

```powershell
# 从 backend 目录运行，Spring Boot 会加载 backend/.env。
cd backend
mvn spring-boot:run
```

邮件 API 接受 HTTP 或 HTTPS 请求，不限制客户端来自本机、内网或公网地址。邮箱 API 仍要求有效的 StudyFlow 登录令牌。

首次生成主密钥可使用 PowerShell 的 `[Convert]::ToBase64String([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(32))`，将结果保存到安全配置中，不要写入代码或文档。

```powershell
cd frontend
# .env.local: VITE_BACKEND_URL=http://localhost:8080，VITE_API_BASE_URL=/api，VITE_AI_MODE=api
npm run dev
```

在登录后进入模型服务，添加供应商、填写 Base URL 和密钥，手动添加或发现/选择导入模型，编辑模型可启用/停用并设置默认聊天模型。点击单模型测试验证推理权限，然后进入 AI 对话页选择模型并发送。历史会话、重命名、置顶、消息与模型选择保存到后端；停止、重新生成、编辑用户消息均调用真实接口。

前端默认使用真实 AI 接口。仅为独立界面测试保留 `VITE_AI_MODE=demo` 的旧聊天 Mock Adapter，显式标明演示且不调用上游。模型配置页始终使用后端，不把完整 API Key 存入 localStorage。退出登录清理模型状态并取消页面中的生成连接。统一通知服务使用 V19 增量迁移，详见[消息中心说明](../frontend/docs/notification-center.md)。

## 数据表

注册接口接收 `username`、`email` 和 `password`，登录接口只接收 `email` 和 `password`。登录响应中的 `data` 返回 `id`、`username` 和 `email`。`username` 可重复，邮箱保持唯一。V2 会先把旧账号的空用户名补为“学流用户 + 原 ID”，再设置非空约束；保留原有用户 ID、主键及外键。旧表的 `AUTO_INCREMENT` 可以保留，新账号仍由应用显式分配 ID。

| 表 | 用途和关联 |
| --- | --- |
| studyflow_users / studyflow_tokens | 复用现有用户及登录 Token |
| ai_providers | 用户服务商；密钥仅存 AES-GCM 密文 |
| ai_models | 服务商下模型，provider_id + model_id 唯一；能力字段可为空 |
| ai_user_preferences | 用户默认聊天模型，删除模型后置空 |
| ai_model_test_logs | 安全错误类别、HTTP 状态、耗时与时间；不保存原始上游错误体 |
| chat_conversations | 用户会话、选中模型、提示词、置顶、当前分支头与生成租约 |
| chat_messages | 用户/助手消息、父消息、状态、公开推理摘要及真实 usage |

个人中心接口及配置见 [个人中心 API 文档](docs/profile-api.md)。现有 Flyway V2 负责用户资料、学习档案和会话表，V3 增加安全审计、邮箱验证码、导出任务和注销确认表。

个人中心相关配置如下：

- `PROFILE_STORAGE_DIRECTORY` 头像和导出相关的持久化目录，默认 `./data`
- `SMTP_HOST`、`SMTP_PORT`、`SMTP_USERNAME`、`SMTP_PASSWORD`、`SMTP_FROM` 邮箱验证服务配置

未配置 SMTP 时，邮箱验证接口返回明确的 `503 EMAIL_DELIVERY_UNCONFIGURED`，不会伪造发送成功。个人 QQ 绑定流程见下文。

### QQ Bot 联调

Flyway `V4__qq_bot_module.sql` 创建机器人、连接配置、能力、消息和日志表。管理页面调用真实 `/api/bots` 接口。MySQL 环境下，后端启动后会尝试恢复期望状态为 `RUNNING` 的 QQ 官方机器人。在线状态以当前网关连接、就绪事件和心跳为准，不以数据库历史状态为准。

1. 在 QQ Bot 页面确认已有官方机器人在线并已开启私聊。沙箱环境请使用开放平台允许的测试账号。
2. 点击“绑定我的 QQ”。只有一个可用机器人时会自动选中；否则选择要绑定的机器人。用本人 QQ 在五分钟内私聊该机器人，发送完整绑定指令，不要发到群里。重新申请或重启后端后，旧指令失效。
3. 页面自动刷新为已绑定后，可在通知偏好中启用 QQ Bot 推送。绑定不授予主动消息权限，发送仍受官方权限、频率和时效限制。官方接口接受请求不代表最终送达。

OneBot 11 的 HTTP API 连接测试地址为 `POST /api/bots/{botId}/test-connection`。将 OneBot 的事件上报地址配置为 `POST /api/bots/{botId}/webhook/onebot`，并在机器人连接配置中设置 Access Token。Webhook 会校验 Bearer Token，去重消息，遵守私聊、群聊和 @ 配置，调用绑定的 StudyFlow CHAT 模型，再通过 `send_private_msg` 或 `send_group_msg` 发送 JSON 回复。

出于 SSRF 防护，机器人地址默认拒绝 localhost、回环、私网、链路本地和云元数据地址。部署在同机或局域网的 OneBot 服务需要在后端环境变量 `BOT_ALLOWED_ENDPOINTS` 中填写明确的主机或 `host:port`，例如 `127.0.0.1:5700`。

新增表统一 utf8mb4，按用户、服务商、会话和更新时间建立索引。服务商删除级联删除其模型，模型外键 SET NULL，历史消息中的 model_name 不变。parent_message_id 和 head_message_id 通过服务层约束在同一会话，避免循环外键阻塞事务。脚本不包含 DROP TABLE，不修改已有用户数据。未来结构变更应采用正式迁移，本次 CREATE IF NOT EXISTS 用于新增模块初始化。

## 验证

```powershell
mvn test
mvn package
cd ../frontend
npm run typecheck
npm run build
node --test tests/ai-api.test.mjs tests/chat-contracts.test.mjs tests/notifications.test.mjs tests/typography.test.mjs
```

接口测试使用 H2 的 MySQL 兼容模式，从 `schema-h2.sql` 加载表结构。上游由本机 Mock HTTP Server 提供，不需要真实付费 API Key。测试同时启动真实嵌入式 Tomcat，覆盖从 REST 创建配置到多轮对话/SSE 的 HTTP 链路。

`MySqlMigrationTest` 单独验证真实 MySQL 的全新建库、V1 旧库升级、空用户名回填、原有 ID/外键及登录会话保留。默认跳过；显式设置 `STUDYFLOW_MYSQL_TEST_URL`、`STUDYFLOW_MYSQL_TEST_USERNAME`、`STUDYFLOW_MYSQL_TEST_PASSWORD` 后运行 `mvn "-Dtest=MySqlMigrationTest" test`。测试账号需要建库权限；测试仅创建并在结束后删除自己生成的 `studyflow_migration_test_<随机值>` 数据库。

旧版 V2 会尝试移除被外键引用的用户 ID 列的自增属性，触发 MySQL 1833；还会在回填前设置用户名非空。本次已修正这两处顺序和兼容性问题。若旧数据库已有 V2 失败记录，应先备份并确认实际执行进度，再执行 Flyway repair 和 migrate；不能仅关闭校验或对已部分执行的 V2 直接重跑。本地数据库备份目录 `data/migration-backups/` 已加入忽略规则。

本机旧版 Windows JDK 的 AF_UNIX 回环连接存在兼容问题，验证时使用以下 JVM 参数让 JDK 的内部测试管道回退到 TCP；没有跳过任何测试：

```powershell
mvn "-DargLine=-Djdk.net.unixdomain.tmpdir=./target/unavailable-uds" package
```

`target/unavailable-uds` 应保持不存在；正常环境无需此参数。受限沙箱需允许测试程序访问本机回环端口。项目仍以 Java 17 编译。

如果 IntelliJ 启动时出现 `Unable to establish loopback connection`，并伴随 `UnixDomainSockets` 的 `Invalid argument: connect`，在运行配置的 VM options 中同样加入 `-Djdk.net.unixdomain.tmpdir=./target/unavailable-uds`（工作目录为 `backend`）。本机 JDK 21 启动验证也需要此参数。

迁移测试已在 MySQL 8.4 验证。模型接口测试使用本机 Mock，未使用真实付费模型做验收。当前内存生成任务表适用于单实例部署；跨实例停止生成需要共享取消协调或粘性路由。完整分支树 UI、原生 Anthropic/Gemini、图片和工具执行、RAG、自动主密钥轮换未实现。
