<p align="center">
  <img src="docs/images/studyflow.svg" width="88" alt="StudyFlow Logo" />
</p>

<h1 align="center">StudyFlow · 学流</h1>
<p align="center"><strong>AI 驱动的个人学习生产力平台</strong></p>
<p align="center">采集学习资料，理解知识，规划学习，让每一次投入都有迹可循。</p>
<p align="center">
  <a href="https://github.com/rocky0802/studyflow"><img src="https://img.shields.io/github/stars/rocky0802/studyflow?style=flat" alt="GitHub Stars" /></a>
  <a href="https://github.com/rocky0802/studyflow/issues"><img src="https://img.shields.io/github/issues/rocky0802/studyflow?style=flat" alt="GitHub Issues" /></a>
</p>
<p align="center">
  <a href="#快速开始">快速开始</a> · <a href="#docker-部署推荐">Docker 部署</a> · <a href="#windows-本地部署">Windows 本地部署</a> · <a href="#初次使用">初次使用</a> · <a href="#常见问题">常见问题</a>
</p>

StudyFlow 将资料采集、AI 辅导、知识整理、学习计划、任务执行和进度反馈集中在一个个人学习空间中。你可以把课堂录音和图片变为可编辑资料，将资料整理为笔记与知识库，再结合学习目标安排任务、追踪进展。

## 项目展示

![StudyFlow 学习工作台](docs/images/dashboard.jpg)

学习工作台实际界面：每日学习建议与今日任务进度、快捷入口、本周学习统计、今日待办与学习趋势。图中用户昵称等个人信息已作模糊处理。

## 核心功能

| 功能 | 可以做什么 |
| --- | --- |
| 学习工作台 | 查看待办事项、学习建议、任务进度和学习统计。 |
| 学习任务 | 手动安排任务，借助 AI 生成学习计划草稿，确认后创建任务。 |
| AI 智能对话 | 学习辅导、知识问答，并结合已选学习资料进行讨论。 |
| 个人知识库 | 上传与整理资料、检索内容；配置模型后进行知识库问答。 |
| 智能录音 | 课堂录音、音频上传，配置语音模型后转写，借助 AI 整理内容。 |
| OCR 智能识别 | 本地提取中英文图片文字、尝试识别手写笔记；公式、表格等专项模式需另配支持的视觉模型。 |
| 学习笔记 | 记录、分类、搜索和管理学习成果，保留编辑历史。 |
| 自动化助手 | 定时任务、学习提醒，以及配置后的 QQ Bot 连接与通知。 |
| 消息与通信 | 查看站内通知，连接个人邮箱进行邮件收发。 |
| 个性化学习 | 管理学习档案、学习偏好和个人模型配置。 |

AI、语音转写、邮件和机器人功能取决于所配置服务的能力、授权及额度。本地 OCR 无需模型 API Key；手写识别仍需人工校对。外部服务接入不代表所有供应商、模型和使用场景均已通过验收。

## 快速开始

1. 安装 Git、Docker Engine 或 Docker Desktop，以及 Docker Compose v2.24+。Windows 使用 Linux 容器模式；首次构建需要联网下载依赖及 OCR 模型。
2. 克隆项目：

   ```bash
   git clone https://github.com/rocky0802/studyflow.git
   cd studyflow
   ```

3. 按下方说明生成配置并启动全部服务。
4. 打开 <http://127.0.0.1:8088>，注册账号并登录。
5. 进入「模型服务」添加供应商和模型，设置默认聊天模型，再按需启用知识库问答、录音转写等功能。

## Docker 部署（推荐）

Compose 包含前端、后端、MySQL、Qdrant 和本地 OCR，无需在宿主机另装 Java、Node.js 或 Python。配置文件位于 [deploy/compose.yml](deploy/compose.yml)。

> 部署验证范围：已通过 Compose 配置校验，完整镜像构建与目标主机冷启动尚未完成验收。正式上线前请先在测试环境验证。

### 1. 生成配置

在仓库根目录执行，以下两种方式任选其一。

Linux / macOS：

```bash
bash scripts/init-deploy.sh
```

Windows PowerShell：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\init-deploy.ps1
```

脚本从 [配置模板](deploy/.env.example) 创建 `deploy/.env`，生成独立随机密码和加密密钥，不会覆盖已有配置。仅首次安装执行。限制该文件的读取权限并安全备份，后续更新必须保留原值。

按实际情况编辑 `deploy/.env`：

- `WEB_PORT`：本机入口端口，默认 `8088`。
- `SITE_URL`：浏览器实际使用的完整站点地址，默认 `http://127.0.0.1:8088`；使用域名时改为 `https://studyflow.example.com`，不要添加路径或末尾斜杠。
- `AI_ALLOWED_ORIGINS`：允许访问的模型供应商来源。使用自定义供应商时添加精确来源，例如 `https://models.example.com`，不要填写 `/v1` 等 API 路径。
- `SMTP_*`：可选的系统邮件发送配置，供账号邮件验证等功能使用。个人邮件收发在登录后单独配置邮箱。

### 2. 启动服务

以下命令均从仓库根目录执行：

```bash
docker compose --env-file deploy/.env -f deploy/compose.yml config --quiet
docker compose --env-file deploy/.env -f deploy/compose.yml up -d --build --wait --wait-timeout 300
docker compose --env-file deploy/.env -f deploy/compose.yml ps
docker compose --env-file deploy/.env -f deploy/compose.yml logs --tail=100 backend ocr
```

初次构建 OCR 镜像需要下载模型，耗时取决于网络；构建失败时先检查镜像仓库和模型下载网络。全部服务就绪后访问 <http://127.0.0.1:8088>。改变端口后应同步调整 `SITE_URL`。

默认仅向宿主机回环地址开放网页端口；数据库、向量库、后端和 OCR 不向公网发布。不要将 OCR 推理端口直接暴露给浏览器或公网。

### 3. 数据与备份

数据由 Docker 命名卷持久化：`mysql_data` 保存账号及业务数据，`vectors` 保存知识库向量，`app_data` 保存上传资料、录音和附件，`app_logs` 保存日志。默认项目名为 `studyflow`，实际卷名带有该前缀。

备份时同时保存数据库、`app_data`、`vectors` 和原 `deploy/.env`。推荐在维护窗口停止应用写入，再对数据库做逻辑备份、对数据卷做一致性备份，并在独立环境演练恢复。仅备份数据库不足以恢复附件；丢失或重新生成加密密钥会导致已保存的凭证无法读取。不要把备份提交到 GitHub。

### 4. 停止与更新

停止服务并保留数据：

```bash
docker compose --env-file deploy/.env -f deploy/compose.yml down
```

更新前先备份数据及配置，确认工作区没有需要保留的未提交修改，再执行：

```bash
git pull --ff-only
docker compose --env-file deploy/.env -f deploy/compose.yml up -d --build --wait --wait-timeout 300
docker compose --env-file deploy/.env -f deploy/compose.yml ps
```

**不要执行 `down -v`，也不要重新运行初始化来替换已有密钥。** 数据库会在后端启动时自动迁移；出现升级失败时保留日志并检查备份，不要清空数据库或直接回退旧镜像。

## Windows 本地部署

适合需要本地开发或调试的用户。准备 PowerShell、Git、JDK 17+（建议 21）、Maven 3.9+、Node.js 22.12+ / npm 10+。使用本地 OCR 还需 Python 3.13；MySQL 8.0+ 和 Qdrant 可通过 Docker 启动。

以下命令从仓库根目录执行。先按 Docker 部署说明生成 `deploy/.env`；已经存在时不要重新生成。

### 1. 启动基础服务

```powershell
docker compose --env-file deploy/.env -f deploy/compose.yml -f deploy/compose.local.yml up -d --wait mysql qdrant
```

[本地覆盖配置](deploy/compose.local.yml) 仅向 `127.0.0.1` 开放 MySQL `3306` 和 Qdrant `6333`。不要与已运行的整站部署混用，也不要同时启动占用相同端口的数据库。

若使用已有 MySQL，请先创建专用数据库与用户，数据库使用 `utf8mb4` / `utf8mb4_unicode_ci`，并为用户授予该库的迁移及读写权限。不要为安装项目而删除已有数据库。

### 2. 配置应用

```powershell
if (!(Test-Path backend/.env)) { Copy-Item backend/.env.example backend/.env }
if (!(Test-Path frontend/.env.local)) { Copy-Item frontend/.env.example frontend/.env.local }
```

编辑 `backend/.env`，使用基础服务时保持模板中的本机地址及 `DB_USERNAME=studyflow`。将 `deploy/.env` 中的 `DB_PASSWORD`、`MODEL_ENCRYPTION_KEY`、`MAIL_CREDENTIAL_ENCRYPTION_KEY`、`QDRANT_API_KEY` 原值复制到对应字段。`QDRANT_URL` 为 `http://127.0.0.1:6333`。

将 `FRONTEND_URL` 和 `APP_ALLOWED_ORIGINS` 都设为 `http://127.0.0.1:5173`，统一使用这一地址访问。若使用自己安装的数据库或向量库，则填写实际连接参数；不要使用空密码或将真实配置提交到 Git。

### 3. 安装并启动

安装前端依赖：

```powershell
Push-Location frontend
npm ci
Pop-Location
```

在另一个 PowerShell 终端启动本地 OCR，并保持终端运行：

```powershell
py -3.13 -m venv services/ocr-service/.venv
.\services\ocr-service\.venv\Scripts\python.exe -m pip install -r services/ocr-service/requirements.txt
.\services\ocr-service\.venv\Scripts\python.exe -m uvicorn app:app --app-dir services/ocr-service --host 127.0.0.1 --port 8765 --no-access-log
```

前两行仅首次安装或依赖更新时执行。首次启动会联网下载模型并自检；以后复用虚拟环境。保持单进程运行，不添加多个 worker。可访问 <http://127.0.0.1:8765/health> 检查就绪状态。更换端口时同步修改后端 `OCR_PORT`；不使用本地 OCR 时可跳过启动并设为 `0`。

使用已有一键脚本构建后端并启动前后端：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\dev-start.ps1
```

打开 <http://127.0.0.1:5173>。脚本在后台运行前后端，日志位于 `backend/target/dev-services/`。若 Maven 不在 PATH，可传入 `-Maven` 指定 `mvn.cmd`。少数 Windows JDK 遇到回环连接错误时，可尝试更新 JDK，或使用脚本的 `-Nio2` 参数。

检查及停止前后端：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\dev-check.ps1
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\dev-stop.ps1
```

OCR 在自己的终端按 `Ctrl+C` 停止。停止基础服务可使用上面的本地 Compose 命令，将 `up -d --wait mysql qdrant` 换成 `stop mysql qdrant`。

## Linux 服务器部署

Ubuntu 等 Linux 服务器推荐沿用上方 Docker Compose 步骤：安装 Git、Docker Engine、Compose v2.24+ 和 OpenSSL，克隆仓库，运行 `bash scripts/init-deploy.sh`，编辑配置后启动。无需另行安装应用运行时。

域名访问建议使用宿主机上的 Nginx 或 1Panel：

1. 将域名解析到自己的服务器，配置站点反向代理到 `http://127.0.0.1:8088`，端口与 `WEB_PORT` 保持一致。
2. 申请并启用 HTTPS 证书，将 `SITE_URL` 改为实际 HTTPS 域名，再运行 Compose 启动命令应用配置。
3. 代理需保留原始 Host、设置 `X-Forwarded-Proto`，关闭流式响应缓冲，读取超时建议至少 600 秒，上传限制按需设为 100 MB。
4. 仅开放网关需要的 80/443 端口，保留默认回环绑定，不直接开放 MySQL、Qdrant 或 OCR。

反向代理若放在其他容器中，`127.0.0.1` 不代表宿主机；需另行配置受限的共享网络和上游，不能直接照搬宿主机地址。数据持久化、更新和停止方式与 Docker 部署章节一致。公网访问应使用 HTTPS，录音等浏览器权限也依赖安全连接。

## 初次使用

1. 在注册页填写用户名、邮箱和密码，创建自己的账号后登录；没有预置的通用管理员密码。
2. 打开「模型服务」，添加你有权使用的供应商，填写 API 地址及 API Key。
3. 导入或手动添加实际可用的模型，确认协议与能力，执行模型测试并设置默认聊天模型。
4. 按需要配置 Embedding 模型用于知识库向量检索，配置语音转写模型用于录音；OCR 公式、表格等专项识别需要支持对应能力的视觉模型。Rerank 可按需配置。
5. 完善个人学习档案和学习偏好，上传资料，创建笔记与任务。

模型测试及 AI 操作可能产生供应商费用。知识库问答需要可用的检索与聊天配置，向量检索还需 Qdrant；本地 OCR 的通用文字模式不依赖远程模型。QQ Bot 需要相应平台账号、凭证和权限；邮件收发需要个人邮箱的 IMAP/SMTP 授权，不能仅配置系统发信服务。

## 常见问题

**无法启动项目怎么办？** 先检查必要端口是否被占用，再查看 `docker compose --env-file deploy/.env -f deploy/compose.yml ps` 及对应服务日志。本地部署可运行 `scripts/dev-check.ps1`，重点检查数据库连接、运行环境和未填写的配置。

**无法连接 AI 模型怎么办？** 核对 API 地址、协议、实际模型 ID、Key 权限及额度；自定义供应商还需加入管理员的 `AI_ALLOWED_ORIGINS`。容器中的 `localhost` 指容器自身，不是宿主机模型服务。

**知识库无法正常使用怎么办？** 先查看资料处理状态；上传和解析不代表向量索引已就绪。向量检索需要 Qdrant 与 Embedding 模型，问答还需要聊天模型。修改配置后对失败资料重试。

**OCR 无法识别怎么办？** 查看 `ocr` 服务日志或本地 `/health`，确认首次模型下载和启动自检成功。图片需清晰、方向正确；公式和表格结构不能仅依赖本地通用文字引擎。手写结果请人工校对。

**浏览器无法录音怎么办？** 使用 HTTPS 或本机 `localhost` / `127.0.0.1`，允许麦克风权限，检查系统输入设备及其他程序是否占用麦克风。

**如何修改访问端口？** Docker 修改 `deploy/.env` 的 `WEB_PORT` 和 `SITE_URL` 后重新运行启动命令。本地脚本支持 `-FrontendPort` / `-BackendPort`，需先停止原进程再启动。

**如何更新项目？** 先备份数据与配置，再按「停止与更新」执行。保持原加密密钥不变，不删除数据卷，不修改已执行的数据库迁移。

**如何备份学习数据？** 同时备份数据库、上传附件与录音、知识库向量和配置密钥，定期验证恢复；仅导出笔记不能替代整站备份。

## 项目目录

```text
studyflow/
├── frontend/                 # 前端应用
├── backend/                  # Java 后端应用
├── services/
│   └── ocr-service/          # 独立 Python OCR 推理服务
├── deploy/                   # Compose 与部署配置
├── scripts/                  # 初始化、启动及检查脚本
├── docs/                     # 项目资源与内部文档
├── .gitignore
└── README.md
```

## Contributors

感谢项目贡献者的参与与付出。

<table>
  <tr>
    <td align="center"><a href="https://github.com/rocky0802"><img src="https://github.com/rocky0802.png?size=80" width="64" alt="rocky0802" /><br />rocky0802</a></td>
    <td align="center"><a href="https://github.com/cc20040820"><img src="https://github.com/cc20040820.png?size=80" width="64" alt="cc20040820" /><br />cc20040820</a></td>
    <td align="center"><a href="https://github.com/ljq-1368"><img src="https://github.com/ljq-1368.png?size=80" width="64" alt="ljq-1368" /><br />ljq-1368</a></td>
    <td align="center"><a href="https://github.com/xxl-111"><img src="https://github.com/xxl-111.png?size=80" width="64" alt="xxl-111" /><br />Xiong</a></td>
  </tr>
</table>

[查看全部贡献者](https://github.com/rocky0802/studyflow/graphs/contributors)

## 许可证

项目目前未包含项目级开源许可证，授权方式需由项目负责人确认。仓库公开不代表已授予复制、修改或再分发等开源许可。第三方字体、图标及依赖仍受各自许可证约束，相关声明已保留。
