# StudyFlow

StudyFlow（学流）是一套面向高校学生与科研人员的学习工作台。系统将 AI 对话、个人知识库、学习笔记、OCR、智能录音、QQ Bot、定时任务和个人学习档案组织在同一个模块化单体应用中。

项目采用前后端分离部署。前端由 Vue 3 + TypeScript + Vite 提供，后端由 Spring Boot 提供 REST、SSE 和持久化业务能力，MySQL 负责业务数据，Flyway 负责数据库版本演进。

## 1. 版本矩阵

| 组件 | 版本或要求 |
| --- | --- |
| Java | 17 及以上，当前 Maven 编译目标为 Java 17 |
| Spring Boot | 3.3.5 |
| Spring MVC | 随 Spring Boot 3.3.5 |
| Maven | 3.9+ |
| MySQL | 8.0+，已按 MySQL 8.4 迁移语法验证 |
| Flyway | 10.x，由 Maven 依赖管理 |
| MyBatis-Plus | 3.x，后端新模块和改造模块的企业级持久层标准 |
| Node.js | 20 LTS 或更高版本 |
| npm | 10+ |
| Vue | 3.5.x |
| TypeScript | 5.8.x |
| Vite | 7.x |
| Pinia | 4.x |
| 浏览器 | Chrome、Edge、Firefox 的当前稳定版本 |

后端工程当前使用 `backend/pom.xml` 中声明的 Java 17 目标版本。服务器可以安装 Java 21，但建议在 CI 和生产环境固定同一 JDK 主版本，减少 JDBC、TLS 和字体渲染差异。

## 2. 仓库结构

```text
studyflow/
├─ backend/
│  ├─ src/main/java/com/studyflow/
│  │  ├─ auth/                 认证、会话和用户 ID 分配
│  │  ├─ chat/                 AI 对话、消息分支和 SSE
│  │  ├─ model/                AI 服务商、模型配置和客户端适配器
│  │  ├─ notes/                学习笔记、文件夹、标签、版本和导出
│  │  ├─ tasks/                定时任务、执行日志和调度轮询
│  │  ├─ bot/                  QQ Bot 与 OneBot 运行时
│  │  ├─ user/                 个人资料、头像、学习档案和数据管理
│  │  ├─ common/               统一响应、异常和当前用户解析
│  │  └─ config/               AI、CORS 和线程池配置
│  ├─ src/main/resources/db/migration/  Flyway 迁移脚本 V1-V6
│  ├─ .env.example             后端环境变量模板
│  └─ pom.xml
├─ frontend/
│  ├─ src/modules/             按业务领域划分的 Vue 模块
│  ├─ src/shared/              共享 API 客户端、组件和样式
│  ├─ .env.example             前端环境变量模板
│  ├─ package.json
│  └─ vite.config.ts
└─ docs/                       项目级接口和设计文档
```

## 3. 系统架构

```text
Browser
  │  http://localhost:5173
  │  /api proxy
  ▼
Vite Dev Server / Static Web Server
  │  http://localhost:8080
  ▼
Spring Boot Application
  ├─ REST Controllers
  ├─ Service interfaces
  ├─ ServiceImpl business implementations
  ├─ MyBatis-Plus Mapper and Entity
  ├─ AI HTTP adapters and SSE
  ├─ Scheduled task poller
  └─ Flyway migration runner
  │
  ▼
MySQL 8
```

后端新增业务和现有业务改造必须遵循 `Controller → Service → ServiceImpl → Mapper(MyBatis-Plus)` 企业级三层分层标准。Controller 只处理路由、参数校验、认证身份和响应转换，Service 定义业务接口，ServiceImpl 负责事务、领域规则和跨模块调用，Mapper 只负责数据访问。历史模块中的 JDBC 实现属于兼容代码，不能作为新模块的开发模板。新模块引入 MyBatis-Plus 3.x 后，应优先使用 `BaseMapper`、`LambdaQueryWrapper`、`LambdaUpdateWrapper`、`Page` 和 `IPage`，复杂查询再使用 XML。

## 4. 后端企业级分层标准

### 4.1 强制调用链

```text
Controller
  -> Service interface
  -> ServiceImpl
  -> Mapper / MyBatis-Plus
  -> MySQL
```

每个可独立演进的业务模块至少包含以下包：

```text
com.studyflow.<module>
├─ controller/       REST 路由、参数校验、统一响应
├─ service/          业务接口
├─ service/impl/     事务和业务规则实现
├─ mapper/           MyBatis-Plus Mapper
├─ entity/           数据库实体
├─ dto/              请求对象
├─ vo/               返回对象
├─ enums/            业务枚举
└─ converter/        DTO、Entity、VO 转换
```

### 4.2 分层边界

- Controller 禁止直接调用 Mapper、拼接 SQL、开启事务或返回 Entity。
- Service 接口表达业务能力，例如 `createNote`、`pageNotes`、`restoreNote`。
- ServiceImpl 负责权限归属校验、事务边界、幂等性、对象转换和跨模块服务调用。
- Mapper 只负责持久化查询，不实现业务流程，不在循环中产生 N+1 查询。
- DTO 只接收客户端输入，VO 只返回前端所需字段，Entity 不直接暴露给 API。
- 所有数据库写操作使用事务，长时间 AI 网络请求不得持有数据库事务。
- 用户身份只能从 `CurrentUser` 或现有认证上下文获取，禁止信任前端传入的 `user_id`。
- 新增数据库结构必须使用 Flyway 迁移，禁止修改既有迁移文件和删除业务数据。

### 4.3 持久层规范

新模块必须使用 MyBatis-Plus 3.x，并按以下规则实现：

```java
public interface NoteMapper extends BaseMapper<NoteEntity> {
}
```

普通 CRUD 使用 MyBatis-Plus 内置能力，条件查询使用 Lambda Wrapper，分页使用 `Page`/`IPage`。复杂关联查询使用参数化 XML，禁止字符串拼接 SQL。涉及乐观锁、逻辑删除、自动填充和审计字段时，优先复用项目统一配置。

### 4.4 兼容策略

当前仓库仍包含早期 JDBC 模块。改造旧模块时应保持 API 和数据库兼容，逐步将业务迁移到上述分层，不得在同一个新功能中混用 Controller 直连 JDBC、Service 直连 SQL 和 MyBatis-Plus 多套入口。

## 5. 环境准备

安装并确认版本：

```powershell
java -version
mvn -version
node --version
npm --version
mysql --version
```

创建数据库。字符集必须使用 `utf8mb4`：

```sql
CREATE DATABASE studyflow
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;
```

数据库用户需要连接、建表、修改表结构和创建索引的权限。生产环境建议为 StudyFlow 建立专用数据库用户，不使用 MySQL root 账号运行应用。

## 6. 后端配置

复制配置模板：

```powershell
cd backend
Copy-Item .env.example .env
```

编辑 `backend/.env`：

```dotenv
DB_URL=jdbc:mysql://127.0.0.1:3306/studyflow?useUnicode=true&characterEncoding=utf8&serverTimezone=UTC
DB_USERNAME=studyflow
DB_PASSWORD=replace-with-a-secret
DB_DRIVER=com.mysql.cj.jdbc.Driver
FRONTEND_URL=http://localhost:5173
MODEL_ENCRYPTION_KEY=<base64-of-32-random-bytes>
BOT_ALLOWED_ENDPOINTS=
```

`MODEL_ENCRYPTION_KEY` 用于加密 AI 服务商密钥。首次生成后必须长期复用，不能在每次启动时重新生成，否则数据库中已有的服务商密钥将无法解密。PowerShell 生成示例：

```powershell
[Convert]::ToBase64String([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
```

可选配置：

| 变量 | 默认值 | 用途 |
| --- | --- | --- |
| `DB_URL` | `jdbc:mysql://192.168.1.211:3306/studyflow?...` | MySQL JDBC 地址 |
| `DB_USERNAME` | `root` | 数据库用户 |
| `DB_PASSWORD` | 空 | 数据库密码 |
| `FRONTEND_URL` | `http://localhost:5173` | CORS 允许的前端来源 |
| `PROFILE_STORAGE_DIRECTORY` | `./data` | 头像和用户导出文件目录 |
| `AVATAR_DIRECTORY` | `./data/avatars` | 头像文件目录 |
| `MODEL_ENCRYPTION_KEY` | 空 | AI 密钥加密主密钥 |
| `BOT_ALLOWED_ENDPOINTS` | 空 | OneBot 地址白名单 |
| `SMTP_HOST` | 空 | 邮箱验证 SMTP 主机 |
| `SMTP_PORT` | `587` | SMTP 端口 |
| `SMTP_USERNAME` | 空 | SMTP 用户名 |
| `SMTP_PASSWORD` | 空 | SMTP 密码 |
| `SMTP_FROM` | 空 | 发件人地址 |

不要提交 `backend/.env`、真实数据库密码、JWT、API Key、机器人 Token 或生产导出文件。

注意：当前本机 `backend/.env` 曾经包含数据库密码，IntelliJ 工作区配置也曾保存过同一密码。项目已清空工作区配置中的密码并加入根目录 `.gitignore`，但该密码已经在本地配置和终端排查中暴露，建议立即修改数据库密码，并同步更新 `backend/.env`。后续只把 `.env.example` 上传到 GitHub。

## 7. 数据库迁移

应用启动时由 Flyway 自动扫描 `backend/src/main/resources/db/migration/`，按版本顺序执行迁移：

| 版本 | 内容 |
| --- | --- |
| `V1` | 用户、Token、AI 服务商、AI 模型、聊天会话和消息 |
| `V2` | 用户统一身份、个人资料、学习档案、偏好和绑定 |
| `V3` | 安全审计、邮箱挑战、数据导出和注销请求 |
| `V4` | QQ Bot、连接配置、能力、消息和日志 |
| `V5` | 定时任务、执行日志、任务模板和站内通知 |
| `V6` | 学习笔记、文件夹、标签、标签关联和历史版本 |

配置中明确关闭了 `schema.sql` 自动初始化：

```yaml
spring:
  sql:
    init:
      mode: never
```

这意味着应用不会在启动时重建业务表，也不会删除已有数据。生产升级前应先备份数据库，并确认 Flyway history 表状态：

```sql
SELECT installed_rank, version, description, success
FROM flyway_schema_history
ORDER BY installed_rank;
```

## 8. 启动后端

前端固定使用 `http://localhost:5173`。后端默认监听 `8080`，仅作为 API 服务，不替代前端端口：

```powershell
cd backend
mvn spring-boot:run
```

IntelliJ IDEA 配置：

1. 打开 `backend` 目录作为后端工作目录。
2. 运行 `com.studyflow.StudyflowApplication`。
3. Working directory 设置为 `backend`，确保自动加载 `backend/.env`。
4. 运行配置不需要另行填写数据库密码。

后端启动日志应包含 Flyway migration、Hikari 数据源和 Tomcat 启动信息。数据库不可达时，应用会在 Flyway 初始化阶段失败，这是数据库连接问题，不是前端代理问题。

## 9. 启动前端

前端开发服务器严格使用 `5173`，配置了 `strictPort`。如果 `5173` 已被占用，命令会直接失败，不会自动切换到其他端口。

```powershell
cd frontend
npm install
npm run dev
```

访问：

```text
http://localhost:5173
```

前端 `/api` 请求通过 Vite 代理转发到 `http://localhost:8080`，保留 `/api` 前缀。不要添加 rewrite，不要将前端改到其他端口。

前端环境变量位于 `frontend/.env.local` 或 `frontend/.env`。建议内容：

```dotenv
VITE_API_BASE_URL=/api
VITE_BACKEND_URL=http://localhost:8080
VITE_AI_MODE=api
VITE_TASKS_MODE=api
VITE_PROFILE_MODE=api
VITE_NOTIFICATION_MODE=demo
```

## 10. 生产构建与部署

### 9.1 构建后端

```powershell
cd backend
mvn clean package -DskipTests
java -jar target/studyflow-backend-0.0.1-SNAPSHOT.jar
```

生产环境建议通过系统服务、容器编排或进程管理器托管 Java 进程，并设置：

- 独立的数据库账号和最小权限
- 受限的文件目录权限
- 统一的时区和 UTF-8 编码
- 日志滚动和磁盘容量告警
- 数据库定期备份与恢复演练
- `MODEL_ENCRYPTION_KEY`、SMTP 密钥和数据库密码使用密钥管理系统注入

### 9.2 构建前端

```powershell
cd frontend
npm run typecheck
npm run build
```

构建产物位于 `frontend/dist`。生产 Web 服务器应将 SPA fallback 指向 `dist/index.html`，并将 `/api` 反向代理到后端 `8080`。本地开发端口仍然固定为 `5173`，生产静态站点的访问端口由部署网关决定。

## 11. 核心模块

### 认证与账户

- 邮箱注册、登录和会话校验
- 现有随机 9 位用户 ID
- 个人资料、头像、学习档案、偏好和数据导出
- 账户安全、邮箱验证和会话管理

### AI 模型与对话

- 用户级 AI 服务商和模型配置
- AES-GCM 加密保存服务商密钥
- OpenAI Compatible、Responses 等客户端适配
- 多轮聊天、消息分支、停止生成和 SSE
- 模型可用性与资源归属校验

### 学习笔记

- Markdown 笔记持久化
- 分页、搜索、来源筛选、最近编辑、收藏和置顶
- 文件夹树、标签关联、回收站和恢复
- 版本号乐观锁和历史版本快照
- Markdown/TXT 导出
- 复用现有模型服务的 AI 笔记助手 SSE

### 定时任务

- `once`、`interval`、`daily`、`weekly`、`monthly`、`cron`
- 数据库持久化调度和到期轮询
- 执行记录、失败状态、延迟重试和站内通知
- 普通提醒和 AI 自动化任务

### 欢迎页天气

- `GET /api/weather/current` 真实天气接入（Open-Meteo 地理编码/预报 + BigDataCloud 坐标逆地理，无需 API Key）
- 登录校验、每用户限流、按城市/坐标与单位缓存 20 分钟并合并并发请求
- WMO 天气码归一化为 `clear`、`partly-cloudy`、`cloudy`、`rain`、`snow`，返回中文描述、当地昼夜与 UTC 观测时间
- 重名城市返回省份消歧（如 `杭州（浙江）`），该名称可再次作为城市查询
- 配置项见 `backend/.env.example` 与 `docs/weather-api-contract.md`，`WEATHER_ENABLED=false` 时返回 503 `WEATHER_NOT_CONFIGURED`

### QQ Bot

- OneBot 11 连接配置、Webhook、消息去重和运行日志
- 机器人资源按用户隔离
- OneBot 地址白名单与 SSRF 防护
- QQ 官方机器人适配器未配置时返回明确不可用状态

## 12. API 规范

接口统一使用 `/api` 前缀和 Bearer Token：

```http
Authorization: Bearer <access-token>
Accept: application/json
```

成功响应：

```json
{
  "success": true,
  "data": {}
}
```

失败响应：

```json
{
  "success": false,
  "code": "NOTE_VERSION_CONFLICT",
  "message": "笔记已有更新，请重新加载"
}
```

主要文档：

- [AI 与聊天 API](backend/docs/ai-chat-api.md)
- [个人中心 API](backend/docs/profile-api.md)
- [定时任务 API](backend/docs/scheduled-tasks-api.md)
- [学习笔记 API](backend/docs/notes-api.md)
- [消息中心说明](frontend/docs/notification-center.md)

## 13. 测试与质量门禁

前端：

```powershell
cd frontend
npm run typecheck
npm run build
node --test tests/ai-api.test.mjs tests/chat-contracts.test.mjs tests/notifications.test.mjs tests/typography.test.mjs
```

后端：

```powershell
cd backend
mvn test
mvn package
```

MySQL 迁移测试需要显式设置 `STUDYFLOW_MYSQL_TEST_URL`、`STUDYFLOW_MYSQL_TEST_USERNAME` 和 `STUDYFLOW_MYSQL_TEST_PASSWORD`，测试会创建并清理独立的随机数据库：

```powershell
$env:STUDYFLOW_MYSQL_TEST_URL="jdbc:mysql://127.0.0.1:3306"
$env:STUDYFLOW_MYSQL_TEST_USERNAME="root"
$env:STUDYFLOW_MYSQL_TEST_PASSWORD="replace-with-a-secret"
mvn "-Dtest=MySqlMigrationTest" test
```

受限开发环境如果无法下载 Maven 父 POM 或连接 MySQL，Maven 运行结果不能代表业务源码本身失败。此时至少执行 Java 源码编译、前端 `typecheck` 和 `build`，并在可访问 MySQL 的 CI 或部署环境执行 Flyway 集成测试。

## 14. 安全基线

- 所有业务查询从当前认证会话获取用户 ID。
- 笔记、文件夹、标签、版本、模型和任务执行前均校验用户归属。
- Markdown 由前端安全渲染，服务端不执行用户正文中的代码或命令。
- AI Prompt、模型配置和任务参数有长度与资源限制。
- API Key、机器人 Token 和密码不写入日志或前端存储。
- QQ Bot URL 受到白名单和 SSRF 策略保护。
- 任务、笔记、导出和头像文件路径不使用未经校验的用户输入直接拼接。
- 生产环境必须启用 HTTPS，并通过反向代理配置安全响应头。

## 15. 当前限制

- 后端 Maven 完整测试依赖本地 Maven 缓存和可访问的 MySQL 环境。
- QQ 官方机器人适配器、QQ 身份绑定、知识库索引同步和部分 OCR/PDF/DOCX 流程仍依赖对应模块或外部凭证。
- 定时任务调度当前是单体应用内的数据库轮询模型，未引入 Quartz 集群和分布式锁服务。
- AI 笔记助手的生成结果需要用户主动插入、替换或保存，不会自动覆盖原始笔记。

## 16. Git 协作与开发约定

每个人每次改动都必须遵循五步流程。先同步主线，再建立功能分支，完成小步提交，推送远端，最后通过 Pull Request 合并。

### 16.1 日常五步流程

```powershell
# 1. 同步最新主线
git switch main
git pull --ff-only origin main

# 2. 建立独立功能分支
git switch -c feature/<功能名>

# 3. 检查差异并提交
git status
git diff
git add .
git commit -m "feat(notes): add note persistence API"

# 4. 首次推送使用 -u
git push -u origin feature/<功能名>

# 5. 在网页创建 Pull Request
# base: main
# compare: feature/<功能名>
```

### 16.2 分支规则

| 类型 | 命名 | 示例 |
| --- | --- | --- |
| 新功能 | `feature/<功能名>` | `feature/note-versioning` |
| 缺陷修复 | `fix/<问题名>` | `fix/profile-null-field` |
| 重构 | `refactor/<模块名>` | `refactor/notes-service` |
| 文档 | `docs/<主题>` | `docs/deployment-guide` |
| 发布准备 | `release/<版本>` | `release/1.2.0` |

禁止直接在 `main` 上开发和提交。一个分支只解决一个主题，跨模块需求应拆成可以独立评审的提交。

### 16.3 提交信息规范

采用 Conventional Commits：

```text
<type>(<scope>): <imperative summary>
```

推荐类型包括 `feat`、`fix`、`refactor`、`perf`、`test`、`docs`、`build` 和 `chore`。

```text
feat(notes): add optimistic-lock note update
fix(tasks): restore scheduler bean startup
docs(readme): document production deployment
test(notes): cover trash restore and ownership isolation
```

提交标题使用英文、祈使语气和小写 scope，单行不超过 72 个字符。提交正文说明变更原因、兼容性影响和验证命令。禁止使用 `update`、`修改一下`、`临时提交` 等无法表达意图的标题。

### 16.4 Pull Request 规则

Pull Request 必须包含变更背景、影响模块、数据库迁移、API 变化、测试结果、未验证依赖和前端截图。合并前必须同步最新 `main`，通过维护者评审，完成后端编译测试、Flyway 检查、前端 `typecheck` 和 `build`，并确认没有密码、API Key、JWT、头像、导出文件或本地环境配置。

推荐使用网页 Pull requests → New pull request，选择 `base: main` 和当前功能分支，创建后由队友评审并执行 Merge pull request。禁止直接向 `main` 推送，禁止使用强制 push 覆盖他人分支，禁止绕过保护分支检查。

### 16.5 后端开发硬性约束

- 新模块必须实现 `Controller → Service → ServiceImpl → Mapper(MyBatis-Plus)` 调用链。
- Controller 不直接访问数据库，不返回 Entity，不管理事务。
- Service 接口定义业务能力，ServiceImpl 承担事务、权限、幂等和跨模块调用。
- Mapper 继承 `BaseMapper<Entity>`，普通查询优先使用 Lambda Wrapper 和分页接口。
- DTO、VO、Entity 分离，转换逻辑放在 Converter 或 Service 层。
- 用户资源归属必须在 ServiceImpl 中校验，禁止信任前端 `user_id`。
- 新数据库结构必须通过新的 Flyway 版本迁移，不修改已执行迁移。
- AI、文件、外部 Bot 请求不得持有长事务，不在日志中输出敏感内容。

当前仓库的历史 JDBC 模块保持兼容。新功能和改造功能不能继续扩散 JDBC 直连模式，应按上述 MyBatis-Plus 三层企业标准逐步收敛。

### 16.6 通用开发约定

- 新接口优先复用 `ApiResponse`、`ApiException` 和 `CurrentUser`。
- 前端 API 模式优先于 Mock，Mock 仅用于明确的独立界面演示。
- 前端开发服务器固定为 `http://localhost:5173`，禁止自动切换到其他端口。
- 提交前运行 `git diff --check`，避免提交空白错误和冲突标记。
