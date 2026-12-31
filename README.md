# StudyFlow

[OCR 集成、Windows 启动与部署](docs/ocr-integration.md) | [OCR 迁移对照、实测结果与发布限制](docs/OCR-INTEGRATION-REPORT.md)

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
│  │  ├─ location/             浏览器坐标逆地理编码与用户城市设置
│  │  ├─ weather/              账户城市天气查询与缓存
│  │  ├─ user/                 个人资料、头像、学习档案和数据管理
│  │  ├─ common/               统一响应、异常和当前用户解析
│  │  └─ config/               AI、CORS 和线程池配置
│  ├─ src/main/resources/db/migration/  Flyway 增量迁移脚本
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

### 定时任务与对话工具

Flyway V21 为定时任务增加计划次数、领取标识和重试进度，从执行日志回填计划次数，不计手动触发与重试。预览使用已认证的 `POST /api/tasks/schedule/preview`，不需要任务名称。`startAt/endAt` 为任务时区的本地日期，结束日包含全天；`runTime` 为 `HH:mm`。新任务采用账号时区（默认 `Asia/Shanghai`），更改账号偏好不会重排已有任务。下一次执行以 `Instant` 写入原有 `TIMESTAMP(3)`，API 返回 UTC 时间，页面按任务时区转换一次。请确保 MySQL 会话时区与 JDBC 的 `connectionTimeZone` 一致。一次性任务只设置日期、时间和时区，完成或重试耗尽后不再调度。丢失的执行领取超过 65 分钟后标为失败，需人工检查，不自动重放。

Flyway V22 增加对话生成标识、开始时间、网络来源及按用户隔离的工具配置。离开页面仅断开订阅，恢复时读取会话任务快照。模型服务的“推理”能力需要按供应商支持情况勾选具体强度；不配置时不发送强度参数。

进入「系统设置 → 模型偏好 → 对话工具」选择提示词优化文本模型，或留空使用当前/默认聊天模型。联网搜索支持 Tavily 和 SearXNG；Tavily 密钥使用现有 `MODEL_ENCRYPTION_KEY` 加密保存（32 字节随机密钥的 Base64，不要替换已有主密钥）。SearXNG 通常无需密钥，但实例需开放 JSON 搜索格式。管理员可通过 `TAVILY_BASE_URL`、`SEARXNG_BASE_URL` 和精确来源白名单 `SEARCH_ALLOWED_ORIGINS` 配置默认端点；用户自定义端点须为 HTTPS 或本机 localhost，并通过来源策略校验。测试已保存配置会实际查询一次，可能消耗服务额度。搜索和优化均由用户主动触发。部署需应用 Flyway V24；详见 `backend/docs/ai-chat-api.md`。

### AI 对话头像与图片创作

对话头像使用 `frontend/public/images/studyflow-ai-avatar.png`。替换同名 PNG 即可；改用 SVG 或 WebP 时，将图片放在同一目录，并在 `frontend/src/shared/config/branding.ts` 修改 `aiAvatar` 的文件名。生产环境请重新构建并部署前端。加载失败时显示机器人图标。

后端启动时通过 Flyway V20 增加用户的默认图片模型偏好。进入「模型服务」编辑模型，按渠道实际支持的协议和参数配置，可单独勾选「设为默认图片模型」。对话框点击「图片创作」切换模式，添加参考图后按编辑协议发送。点击「继续编辑」「作为参考图」或复用参数只准备草稿，点击发送才会请求模型。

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
DB_URL=jdbc:mysql://127.0.0.1:3306/studyflow?useUnicode=true&characterEncoding=utf8&connectionTimeZone=%2B08:00&forceConnectionTimeZoneToSession=true
DB_USERNAME=studyflow
DB_PASSWORD=replace-with-a-secret
DB_DRIVER=com.mysql.cj.jdbc.Driver
FRONTEND_URL=http://localhost:5173
MODEL_ENCRYPTION_KEY=<base64-of-32-random-bytes>
BOT_ALLOWED_ENDPOINTS=
MAP_GEOCODING_PROVIDER=amap
AMAP_WEB_SERVICE_KEY=<your-amap-web-service-key>
MAPBOX_ACCESS_TOKEN=
```

`MODEL_ENCRYPTION_KEY` 用于加密 AI 服务商密钥和个人高德 Key。首次生成后必须长期复用，不能在每次启动时重新生成，否则数据库中已有的密钥将无法解密。PowerShell 生成示例：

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
| `MODEL_ENCRYPTION_KEY` | 空 | 服务端加密主密钥，保存个人高德 Key 时复用 |
| `BOT_ALLOWED_ENDPOINTS` | 空 | OneBot 地址白名单 |
| `SMTP_HOST` | 空 | 邮箱验证 SMTP 主机 |
| `SMTP_PORT` | `587` | SMTP 端口 |
| `SMTP_USERNAME` | 空 | SMTP 用户名 |
| `SMTP_PASSWORD` | 空 | SMTP 密码 |
| `SMTP_FROM` | 空 | 发件人地址 |
| `MAP_GEOCODING_PROVIDER` | `amap` | 逆地理服务：`amap`（国内优先）或 `mapbox`（海外优先） |
| `AMAP_WEB_SERVICE_KEY` | 空 | 可选系统默认高德 Web 服务 Key，使用个人 Key 时无需填写 |
| `MAPBOX_ACCESS_TOKEN` | 空 | Mapbox Access Token，仅后端使用 |
| `AMAP_BASE_URL` / `MAPBOX_BASE_URL` | 官方地址 | 可选服务地址覆盖，供代理或集成测试使用 |
| `GEOCODING_CONNECT_TIMEOUT` / `GEOCODING_READ_TIMEOUT` | `3s` / `6s` | 地图服务连接与读取超时 |
| `GEOCODING_RATE_LIMIT` | `60` | 每个后端进程每分钟允许的地图请求数 |
| `GEOCODING_CACHE_MINUTES` | `30` | 逆地理结果缓存时长（分钟） |
| `GEOCODING_RETRY_AFTER_SECONDS` | `30` | 地图限流提示中的建议重试时间 |
| `WEATHER_CONNECT_TIMEOUT` / `WEATHER_READ_TIMEOUT` | `3s` / `6s` | 天气服务连接与读取超时 |
| `WEATHER_RATE_LIMIT` | `60` | 每个后端进程每分钟允许的天气请求数 |
| `WEATHER_CACHE_MINUTES` | `20` | 天气结果缓存时长（分钟） |
| `WEATHER_RETRY_AFTER_SECONDS` | `30` | 天气限流提示中的建议重试时间 |

天气服务默认使用 Open-Meteo，无需 API Key。`WEATHER_API_BASE_URL` 与 `WEATHER_GEOCODING_BASE_URL` 可覆盖默认官方地址，仅建议用于代理或集成测试。不要把任何地图 Key 写入 `frontend/.env*` 或 `VITE_*` 变量。

### 6.1 地图服务配置

个人配置：登录后进入「系统设置 → 通用设置 → 城市与天气」，填写高德 **Web 服务** Key，点击「保存 Key」。保存仅校验格式并加密入库，不会申请定位权限。点击「使用定位」才会调用高德。替换即时生效，移除后恢复系统默认，原城市不变。需 HTTPS 或本机 localhost；服务端需具备已有的 `MODEL_ENCRYPTION_KEY`，不必单独配置系统地图 Key。

可选系统默认配置（无个人 Key 的账户使用）：

1. 在高德开放平台创建“Web 服务”类型的 Key，并确认其服务权限包含坐标转换和逆地理编码；设置 `MAP_GEOCODING_PROVIDER=amap` 和 `AMAP_WEB_SERVICE_KEY`。
2. 海外部署可以选择 `MAP_GEOCODING_PROVIDER=mapbox` 和 `MAPBOX_ACCESS_TOKEN`。账户城市需要存储，因此使用 v6 `/search/geocode/v6/reverse` 和 `permanent=true`，请先确认账号已开通 Permanent Geocoding 并核对计费。两种服务二选一，不会把坐标自动转发给第二家。
3. 普通浏览器定位提供 WGS84 坐标。高德模式先调用官方坐标转换接口 `/v3/assistant/coordinate/convert`（`coordsys=gps`），再调用 `/v3/geocode/regeo`；只有转换接口未返回有效坐标时才使用本地 WGS84 转 GCJ-02 兜底。
4. 未配置所选服务的凭证时，定位接口会返回 `MAP_NOT_CONFIGURED`，前端提示“地图服务尚未配置”。不会将城市回退为北京、杭州或其他默认城市。
5. 修改 `backend/.env` 或后端环境变量后重启 Spring Boot。开发使用 `http://localhost:5173`，部署使用 HTTPS 并将 `FRONTEND_URL` 设置为实际前端源（含协议及非默认端口），优先同源代理 `/api`。请勿在反向代理或 HTTP 调试日志中记录定位请求体、地图请求 URL 或密钥。

接口参考：[高德坐标转换](https://lbs.amap.com/api/webservice/guide/api/convert)、[高德逆地理编码](https://lbs.amap.com/api/webservice/guide/api/georegeo)、[Mapbox Geocoding](https://docs.mapbox.com/api/search/geocoding/)、[Open-Meteo 城市检索](https://open-meteo.com/en/docs/geocoding-api) 和 [天气预报](https://open-meteo.com/en/docs)。

系统凭证从后端环境变量读取；个人高德 Key 按当前用户 ID 加密绑定，读取接口只返回配置状态，设置导出不包含 Key。不要记录密钥或请求体。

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
| `V7` | 工作区已有 QQ 官方机器人迁移（非本次定位改造） |
| `V8` | 工作区已有 QQ Bot 运行时配置迁移（非本次定位改造） |
| `V9` | 工作区已有 QQ Bot 回调签名迁移（非本次定位改造） |
| `V10` | 用户偏好表增加城市级位置字段：`country_code`、`province`、`city`、`city_code`、`location_source`、`location_updated_at`；复用已有 `timezone` |
| `V11` | 同一偏好表增加 `country`，保留国家显示名称 |
| `V12` | 同一偏好表增加可空的 `encrypted_amap_key`，存储个人高德 Key 密文 |

`V10__user_city_location_settings.sql` 是增量迁移，不会重建 `studyflow_users`，也不会保存精确经纬度、街道地址或定位轨迹。定位和手动城市设置均按当前认证用户的随机 9 位用户 ID 写入现有 `studyflow_user_preferences` 行；用户之间互不影响。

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

### QQ Bot

- OneBot 11 连接配置、Webhook、消息去重和运行日志
- 机器人资源按用户隔离
- OneBot 地址白名单与 SSRF 防护
- QQ 官方机器人适配器未配置时返回明确不可用状态

### 城市定位与天气

- 仅用户主动点击“使用定位”时调用浏览器 `navigator.geolocation.getCurrentPosition()`，不在页面加载时申请权限
- 检查 Geolocation 支持、安全上下文（HTTPS 或 localhost）和权限状态，定位参数为普通精度、12 秒超时、5 分钟最大缓存
- 经纬度只发送给后端用于即时逆地理编码；后端只持久化城市级信息，不在日志中记录精确坐标
- 支持手动输入城市、账户登录后恢复城市、退出清理本地状态，以及刷新页面后的服务端同步
- `POST /api/location/reverse-geocode`：只解析并返回城市信息
- `POST /api/location/reverse-geocode/save`：解析并保存当前账户城市
- `POST /api/location/manual`：保存手动输入的城市
- `GET /api/location/current`：读取当前账户城市
- `GET /api/location/amap-key`：只返回个人与系统配置状态；`PUT` 提交 `key` 保存或替换个人 Key，`DELETE` 移除个人 Key
- `GET /api/weather/current?unit=celsius|fahrenheit`：按当前账户已保存城市查询 Open-Meteo 实时天气、当日最高/最低温度和更新时间

天气数据在服务端按城市和温度单位缓存，前端学习工作台与 AI 对话欢迎区共享同一全局天气状态，城市保存或定位成功后立即刷新。第三方失败时显示“天气暂不可用”，不会返回或展示伪造天气。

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
- [个人知识库：部署、接口、索引与真实 RAG 验收](backend/docs/knowledge-api.md)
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

本次定位与天气实现遵循以下调用链：

```text
LocationController -> LocationService -> LocationServiceImpl -> UserProfileService -> UserLocationPreferenceMapper(BaseMapper)
                                      -> GeocodingClient -> AMap / Mapbox HTTP API
WeatherController  -> WeatherService  -> WeatherServiceImpl  -> OpenMeteoClient -> Open-Meteo HTTP API
                                      -> LocationService（读取当前账户城市）
```

Controller 使用 `CurrentUser` 验证 Bearer 会话，接收并校验请求，返回统一响应。ServiceImpl 校验城市并调用 UserProfileService 在短事务内更新用户偏好；第三方地图请求不占用数据库事务。Client 负责超时、限流、缓存和结果解析。`V10`、`V11` 只扩展既有用户偏好表，不新建用户表。

### 16.6 通用开发约定

- 新接口优先复用 `ApiResponse`、`ApiException` 和 `CurrentUser`。
- 前端 API 模式优先于 Mock，Mock 仅用于明确的独立界面演示。
- 前端开发服务器固定为 `http://localhost:5173`，禁止自动切换到其他端口。
- 提交前运行 `git diff --check`，避免提交空白错误和冲突标记。
