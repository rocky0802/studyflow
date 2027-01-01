# StudyFlow 发布整理与验证报告

日期：2027-01-01。基于用户确认保留的当前工作区继续整理，未暂存、提交、推送、打标签、创建 Release、改写 Git 历史或部署生产环境。本文区分接手时已有改动与本轮补充，不把历史报告中的测试当作本轮执行结果。

## 1. 最终目录

下列为交付源码结构，不包含被忽略的本机依赖、构建产物、运行数据和 IDE 状态。

```text
studyflow/
├── frontend/
│   ├── src/、public/、tests/
│   ├── Dockerfile、.dockerignore、nginx.conf
│   └── package.json、package-lock.json、.env.example
├── backend/
│   ├── src/main/、src/test/、docs/、scripts/、tools/
│   └── pom.xml、Dockerfile、.dockerignore、.env.example
├── services/
│   └── ocr-service/
│       ├── app.py、handwriting.py、requirements.txt
│       ├── test_handwriting.py、test_inference.py
│       └── Dockerfile、.dockerignore
├── deploy/
│   ├── compose.yml、compose.local.yml、.env.example
│   ├── compose.qdrant.yml、qdrant.env.example
│   ├── install-qdrant.sh、verify-qdrant.sh
│   └── Nginx 示例与受控数据维护材料
├── scripts/
│   ├── dev-start.ps1、dev-stop.ps1、dev-check.ps1、dev-common.ps1
│   ├── init-deploy.sh、init-deploy.ps1
│   └── release-check.test.mjs
├── docs/
│   ├── images/                 # 已有 OCR 实际截图与复用的项目 Logo
│   ├── development.md、deployment-operations.md
│   ├── testing/                # 历史及本次验证报告
│   └── 既有接口、集成与内部开发文档
├── .gitattributes、.gitignore
└── README.md
```

未为整齐而创建空目录。`backend/docs/` 和 `frontend/docs/` 的有效内部文档保持原位置，避免无关的大范围路径变更。

## 2. OCR 目录归属与功能保留

| 迁移前 | 迁移后 |
| --- | --- |
| `ocr-service/app.py` | `services/ocr-service/app.py` |
| `ocr-service/handwriting.py` | `services/ocr-service/handwriting.py` |
| `ocr-service/requirements.txt` | `services/ocr-service/requirements.txt` |
| `ocr-service/test_handwriting.py` | `services/ocr-service/test_handwriting.py` |
| `ocr-service/test_inference.py` | `services/ocr-service/test_inference.py` |
| `ocr-service/Dockerfile` | `services/ocr-service/Dockerfile` |
| `ocr-service/.dockerignore` | `services/ocr-service/.dockerignore` |

迁移在接手时已存在，本轮核对并验证。OCR 是需要独立 Python 解释器、FastAPI/Uvicorn 进程、ONNX Runtime 和模型权重的本地推理服务，不属于 Java 源码目录。前端仍只访问 Java 的 `/api/ocr`，Java 负责登录、文件及结果归属、历史和业务操作，Python 提供回环 `/health` 与 `/recognize`。默认端口 8765，`OCR_PORT=0` 可关闭本地引擎。

Compose 构建上下文为 `../services/ocr-service`，OCR 共享后端网络命名空间并仅监听回环，维持现有 `LocalOcrClient` 的调用约束，不新增前端可填写的 Python URL，也不把推理端口暴露到公网。

使用 Git blob 摘要逐个比较：迁移后的两份 Python 源码、requirements、两份测试和 `.dockerignore` 共 6 个文件与 `HEAD:ocr-service/` 完全一致；Dockerfile 保留已有非特权用户及启动自检增强。没有修改 Java OCR 业务、前端 OCR UI、数据库迁移或团队原始目录。

对只读团队原始项目的额外核对：保留 PP-OCRv6 Small、EXIF 转正、双栏裁片与坐标回填、原图和 0.78 倍图检测、重叠合并、数字候选投票及待核对标记。当前主项目相较原始项目已有启动自检、模式参数恢复和资源边界增强，这些已有实现未被覆盖；五项直接依赖版本一致。测试覆盖并不等于真实手写准确率或严格产品等价证明。

已知原项目单批 20 张、主项目单批 10 张的历史差异维持不变，本轮不擅自扩大容量。该差异及真实手稿验收仍需负责人确认，不能以“目录迁移完成”宣称所有历史产品差异已消除。

## 3. 冗余删除与 README 整合

以下删除均在接手时已经存在，本轮核对后保留；本轮未追加删除其他既有源码、测试、数据或授权文件。

| 文件 | 处理结果 |
| --- | --- |
| `backend/README.md` | 有效环境、启动、密钥、邮件及验证说明分别整合进根 README、`docs/development.md`；过期地址和 API 示例不沿用。 |
| `frontend/README.md` | 有效依赖安装、开发服务器与代理说明整合；过期登录接口示例舍弃。 |
| `docs/qdrant-deployment-and-acceptance.md` | 去掉私人主机、账号及历史排查记录；有效整站使用说明进入根 README，独立安装与安全验证进入 `docs/deployment-operations.md`。 |
| `frontend/.font-staging/inter.tgz` | 删除临时字体源压缩包，保留实际使用的字体及 LICENSE。 |
| `frontend/.font-staging/noto-sans-sc.tgz` | 同上。 |
| 原根 `ocr-service/` 的 7 个文件 | 移到 `services/ocr-service/`，不是删除 OCR 功能。 |

项目第一方说明文件仅保留根 `README.md`；原根 README 重写，并非丢失后未恢复。只读团队原始项目的 OCR README 已检查，其有效安装和使用说明纳入当前文档，未修改或删除原文件。第三方依赖内 README 与授权声明不在清理范围。

未物理删除现有 `node_modules`、`dist`、`target`、`.venv`、`__pycache__`、本地数据、IDE 状态和 Maven 缓存：它们用于当前工作环境和验证，已通过忽略规则与候选文件检查排除，不应混入发布源码。保留现有维护 SQL 和 49 份数据库迁移，未执行维护或迁移操作。

## 4. 配置与启动材料

接手时已有并保留的变更：

- 根 `.gitignore`、`.gitattributes`：排除 IDE、临时字体源包和迁移后的模型目录；Shell 脚本使用 LF。
- `backend/Dockerfile`、`backend/.dockerignore`：Java 构建、中文字体、非特权运行、健康检查及构建上下文过滤。
- `frontend/Dockerfile`、`frontend/.dockerignore`、`frontend/nginx.conf`：类型检查与静态构建，同源 `/api` 代理、流式响应及转发来源处理。
- `deploy/compose.yml`、`deploy/.env.example`：整站 5 项服务、必要配置检查、命名卷持久化和回环入口。
- `services/ocr-service/Dockerfile`：模型预热、真实启动自检和非特权运行；其余服务文件按原版本迁移。
- `scripts/init-deploy.sh`：首次生成部署配置，不覆盖已有密钥。
- `backend/src/main/resources/application.yml`、`backend/.env.example`：去除私人数据库地址和模型来源；同步 OCR 路径。
- `deploy/install-qdrant.sh`、`deploy/verify-qdrant.sh`、`deploy/qdrant.env.example`：去除私人目录，保留独立安装与来源限制。
- `frontend/tests/ocr-browser.mjs`、`scripts/dev-check.ps1` 及既有集成文档：同步服务位置和配置要求。

本轮补充：

- `deploy/compose.yml` 显式采用 `utf8mb4` / `utf8mb4_unicode_ci`，与既有迁移的字符集要求一致。该参数不会自动修改既有数据库，老数据仍需独立核对。
- 新增 `deploy/compose.local.yml`，只为宿主机开发开放回环 MySQL 3306 和 Qdrant 6333，不改变整站默认网络暴露。
- 新增 `scripts/init-deploy.ps1`，支持 Windows PowerShell 5.1，独立随机生成密码及两把主密钥，原子创建且拒绝覆盖，控制台不输出秘密值。
- 更新 `backend/.env.example` 的本地 Qdrant 示例，默认使用本机 6333，不再保留特定 SSH 隧道配置。
- 新增 `scripts/release-check.test.mjs`，检查唯一 README、本地链接、命令文件路径、OCR 上下文、候选文件边界及两种初始化器。
- 重写根 README，补充开发与独立运维文档；标记旧发布检查表为历史记录，修复知识库文档的验证入口。

`scripts/dev-start.ps1`、`dev-stop.ps1`、`dev-common.ps1` 本轮未修改，但已执行隔离启动、健康检查、停止验证。未发现需要修复的 Linux OCR 模块导入或其他 CI/CD 配置；仓库当前没有需要同步的第一方 CI 工作流。

## 5. README 与贡献者

正式版见根 [README.md](../../README.md)。包含项目定位、真实截图、功能边界、从零安装、Docker、Windows、Linux、首次配置、常见问题、目录、贡献者和授权状态；不展示内部 API 清单、表结构、算法实现或历史排错过程。

展示资源为复用的项目 Logo 与实际学习工作台截图，均在 `docs/images/`；截图中用户昵称等个人信息已作模糊处理，未伪称虚构截图。仅使用真实仓库 Stars、Issues 徽章，不添加“测试通过”“已正式发布”等未经证明的标识。

Contributors 使用头像、可见用户名和主页链接展示 `rocky0802`、`cc20040820`、`ljq-1368`、`Xiong`（`xxl-111`），附全部贡献者页面。账号来自用户明确提供的名单。Git 历史实际可见作者名 `monsterqq`（4 条）、`86150`（1 条）、`cc20040820`（1 条）；作者名和邮箱不能独立证明其他 GitHub 账号，因此不额外虚构账号或分工，也不修改提交作者来改变 GitHub 统计。历史记录原样保留。

仓库未发现项目级 LICENSE；保留未授权状态，不擅自选择许可证。字体、图标等第三方 LICENSE 原样保留；模型与依赖授权仍须遵循各自声明。

## 6. 本轮实际验证

| 项目 | 实际结果 | 边界 |
| --- | --- | --- |
| 前端 TypeScript | PASS：`npm run typecheck` | Node 22.16.0 / npm 10.9.2，现有依赖环境。 |
| 前端生产构建 | PASS：`npm run build`，438 个模块 | 产物在被忽略的 `frontend/dist/`，未验证干净机器的联网安装。 |
| 前端测试 | PASS：`node --test tests/*.test.mjs`，118/118 | 有既有 Pinia、overlay 指令等测试挂载警告，退出码为 0；不等于所有外部服务已真测。 |
| 后端编译、测试及打包 | PASS：Maven `package`，217 项，209 通过、8 跳过，0 失败/错误 | JDK 21、Maven 3.9.16、现有离线缓存；编译阶段报告源码已是最新，打包成功。 |
| 后端跳过项 | NOT TESTED：MySQL 5 项、附加 UI/录音浏览器条件用例 3 项 | 未注入专用 MySQL 测试环境，未将跳过记作通过。独立 OCR 浏览器脚本另行执行。 |
| Python 依赖 | PASS：Python 3.13.5，`python -m pip check` | 现有虚拟环境，无破损依赖。 |
| OCR 算法与真实推理 | PASS：`python -m unittest -v test_handwriting test_inference`，6/6 | 使用真实本机 PP-OCRv6 模型；算法候选投票部分为受控单测。 |
| OCR 服务启动及前后端联调 | PASS：设置 `OCR_PYTHON`、`JAVA_BIN` 后执行 `node tests/ocr-browser.mjs`，退出 0 | 真实 Python HTTP、Java、Vue、无头 Chrome、隔离 H2 与合成图片。 |
| OCR 联调覆盖 | PASS：中英文、分栏与坐标、真实裁剪、校对/历史/导出、笔记和知识库导入、归属隔离、空白/损坏/超限、重试/取消/超时 | 远程六模式、AI 整理等使用回环协议夹具，不证明真实远程模型或结构识别质量。 |
| Docker Compose 配置 | PASS：官方独立 Compose v2.32.4 的 `config --quiet` | 三套配置均通过；另用解析 JSON 核对 5 项服务、4 个数据卷、回环端口、OCR 共享网络、字符集参数，以及必填密码缺失时拒绝解析。使用临时占位配置，不读取真实密钥。 |
| Docker 镜像及冷启动 | NOT TESTED | 本机无 Docker 引擎，未构建镜像或运行容器。 |
| Windows 脚本 | PASS：全部 PowerShell 语法、`-WhatIf`、真实隔离启动/检查/停止 | 使用内存 H2、NIO2、独立 18080/15173 端口及已构建 JAR；未访问业务 MySQL。 |
| Linux 脚本 | PASS：逐个 `bash -n` 检查 3 个 `.sh`；Bash 初始化器临时环境实测 | Git Bash 语法/初始化验证，不等于 Ubuntu 上 Docker 安装器实跑。 |
| 发布资源检查 | PASS：`node --test scripts/release-check.test.mjs`，8/8 | 包含 Windows 与 Bash 初始化、独立秘密值、拒绝覆盖、链接与文件边界。 |
| README 文件与命令 | PASS：全部本地文件链接存在，代码块中配置/脚本路径存在，端口与配置一致 | 未将安装说明中的每条命令都在干净主机执行；域名 HTTPS 和更新/恢复尚需目标环境实测。 |
| 迁移引用及数据保护 | PASS：构建路径、浏览器工作目录、环境示例和文档已同步 | 历史来源对照中的旧路径有意保留；未修改业务源码、UI 或 49 份迁移。 |
| Git 边界 | PASS：`git diff --check`，无暂存变更，保留作者与历史 | 已迁移文件暂表现为删除与未跟踪新增，尚未执行 `git add`，不是源码丢失。 |
| 有限敏感信息检查 | PASS：候选文本及可达历史常见高置信密钥模式未匹配 | 不保证所有格式密码、二进制与所有历史截图绝无敏感信息，发布前仍需人工审阅。 |

### 沙箱重试说明

首次沙箱内后端测试因回环连接 `Permission denied` 出现失败，OCR HTTP 健康等待超时；初始化器子进程也曾被临时目录权限阻止。取得相应沙箱外执行授权后使用相同隔离测试复跑，分别得到上表的最终通过结果，没有修改断言或跳过失败测试来得到通过。

后端使用现有离线 Maven settings 与 `backend/.m2/repository`，并加 `-DargLine=-Djdk.net.unixdomain.tmpdir=./target/unavailable-uds`；普通环境仍按 `docs/development.md` 的常规命令执行，不依赖开发者个人目录。

官方独立 Compose 二进制与发布方 SHA-256 文件下载到已忽略的 `backend/target/release-tools/`，摘要一致，仅用于配置解析；未安装系统级 Docker 或启动容器。Compose 解析通过不意味着镜像构建、模型下载、网络依赖或数据库迁移通过。

### Git 变更摘要

相对当前 `HEAD`，最终文件级 `git status --short --untracked-files=all` 为 **18 个修改、12 个删除、24 个未跟踪新增路径**，合计 54 个路径，包含接手时已有改动。其中 12 个删除包含 7 个 OCR 原路径，新增路径中已保留其迁移副本；另 5 个删除为上述重复/过时说明和临时字体源压缩包。

`git diff --stat` 只覆盖已跟踪文件，不包含新增 Compose、Dockerfile、服务迁移副本和报告，不能据其删除行数判断丢失源码。未执行 `git add`，索引为空。后续经用户确认提交时须逐项审查新增路径和删除配对；当前没有作出任何提交或推送动作。移除临时压缩包不会清理 Git 历史中的既有对象，未改写历史来缩小仓库。

## 7. 发布风险与结论

1. 尚未在目标 Linux / Docker 环境进行全新镜像构建、模型首次下载、容器冷启动、域名 HTTPS、重启持久化及备份恢复演练。
2. 缺少专用 MySQL 测试实例，5 项迁移测试跳过，不能签署数据库上线；现有卷的排序规则不会因新增启动参数自动修正。
3. 真实 Qdrant 向量检索、外部 AI / Embedding / ASR / OCR、邮件、QQ Bot 等仍需授权账号与样本单独验收，不能用协议夹具替代。
4. 原始团队 OCR 的 20 张批量上限与主项目 10 张不同；本地手写算法保留，但本轮没有真实授权手稿准确率测评。
5. 历史报告中的长文分层摘要、反馈直接驱动每日建议等产品范围差异未在本轮解决；此次不做无关功能重构，也未把这些能力加入 README 稳定承诺。
6. 项目级许可证及团队代码授权需负责人确认；现有历史截图、二进制资源与真实作者映射仍需人工发布审阅。
7. 尚未进行干净检出的依赖安装和完整依赖漏洞审计；当前通过结果基于现有可用依赖与模型缓存。Compose 采用单个后端网络命名空间承载本地 OCR，未经多实例、后端故障重建等生产演练，不应宣称高可用。

结论：**本次源码目录与面向用户的文档整理已完成，本地验证通过；尚不满足无保留的正式生产发布条件。** 可供负责人评审整理成果，补齐上述授权与目标环境验收后再决定正式发布。当前停止于未提交工作区，等待用户确认；不执行提交和推送。
