# 开发与验证约定

本文保存原根目录、前后端 README 中仍有效的开发约定。面向使用者的安装、部署与首次配置统一以根目录 README 为准；旧接口示例、私人地址和过时功能限制不再沿用。

## 本地运行

后端使用 JDK 17+、Maven 3.9+ 和 MySQL 8.0+；前端使用 Node.js 22.12+、npm 10+；本地 OCR 使用独立 Python 3.13 虚拟环境。后端从工作目录 `.env` 或仓库根目录的 `backend/.env` 读取配置。

手动启动后端时在 `backend/` 执行 `mvn spring-boot:run`；前端在 `frontend/` 执行 `npm ci`、`npm run dev`。Vite 默认监听 5173，保留 `/api` 前缀转发到后端 8080；不要增加会移除该前缀的 rewrite。IDE 运行 `StudyflowApplication` 时以 `backend/` 为工作目录。

一键脚本 `scripts/dev-start.ps1` 仅托管前后端；OCR 单独运行。`-IsolatedH2` 只用于临时验证，不能代替正式 MySQL/Flyway 部署或持久化数据。不要让测试连接默认业务库。

## 分层与数据

- 新业务沿用 `Controller → Service → ServiceImpl → Mapper`，复用项目的 MyBatis-Plus、认证、统一响应与异常处理。
- Controller 不直接访问数据库；在服务层校验当前用户资源归属，不信任请求提供的用户 ID。
- 历史 JDBC 模块保持兼容，本次发布整理不进行业务架构重构。
- 数据库变化通过新的 Flyway 迁移完成，不修改已执行脚本，不删除现有账号和资料。
- AI、邮件、录音等外部请求不持有长事务。不要输出 API Key、邮箱密码、用户正文或精确定位信息。
- 模型主密钥和邮箱专用密钥必须长期保留；更换密钥需先制定迁移和恢复方案。

## 常规验证

从仓库根目录执行发布资源检查：

```bash
node --test scripts/release-check.test.mjs
```

在 `frontend/` 执行：

```bash
npm ci
npm run typecheck
npm run build
node --test tests/*.test.mjs
```

在 `backend/` 执行：

```bash
mvn package
```

后端测试中的 H2 和本地模型协议夹具只证明功能契约，不证明 MySQL 迁移、真实模型语义质量、真实邮件或机器人最终送达。

Windows JDK 若在本地测试中出现 `Unable to establish loopback connection`，先检查安全策略及 JDK 更新。可在确认回环网络可用后尝试：

```powershell
mvn "-DargLine=-Djdk.net.unixdomain.tmpdir=./target/unavailable-uds" package
```

其中 `target/unavailable-uds` 保持不存在。该参数不是绕过权限限制的方法；沙箱若禁止回环端口，仍需获取相应执行授权。

## MySQL 迁移验收

仅使用专用测试服务器。`MySqlMigrationTest` 会创建并移除独立随机命名的数据库，测试用户需要建库权限；不要把环境变量指向生产数据库。

```powershell
$env:STUDYFLOW_MYSQL_TEST_URL = 'jdbc:mysql://127.0.0.1:3306'
$env:STUDYFLOW_MYSQL_TEST_USERNAME = 'studyflow_test'
# 通过本地安全环境注入 STUDYFLOW_MYSQL_TEST_PASSWORD，不在文档中保存凭证。
mvn '-Dtest=MySqlMigrationTest' test
```

未设置测试 URL 时该组自动跳过，不可记为数据库验收通过。现有数据库需先备份，核对字符集、排序规则、Flyway 历史及升级前后数据。

## OCR 验证

在 `services/ocr-service/` 的虚拟环境中运行：

```bash
python -m pip check
python -m unittest -v test_handwriting test_inference
```

Windows 从 `frontend/` 运行真实本机推理联调：

```powershell
$env:OCR_PYTHON = (Resolve-Path ../services/ocr-service/.venv/Scripts/python.exe).Path
node tests/ocr-browser.mjs
```

需先完成后端打包。可通过 `JAVA_BIN`、`H2_JAR` 和 `CHROME_BIN` 指定运行时位置。默认 H2 依赖在 `backend/.m2/repository/` 中；没有此本地缓存布局时必须设置 `H2_JAR`。脚本启动隔离内存数据库、Vite、Chrome 与本地 OCR，使用合成图片及本地远程协议夹具。真实手稿、外部视觉模型、向量检索和服务器部署需分别验收。
