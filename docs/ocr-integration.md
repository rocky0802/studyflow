# StudyFlow 团队 OCR 集成与验收

集成分支：`feature/ocr-integration`。启动步骤见第 8 节，第 9 节保留首轮集成记录。后续修复、测试计数与发布结论以 [OCR 迁移验收报告](OCR-INTEGRATION-REPORT.md) 为准。旧版 `ocr-development-and-test-report.md` 作为历史资料保留。

## 1. 项目分析

主项目为 `studyflow`，来源为同级 `studyflow-feature-ocr/studyflow-feature-ocr`。两者使用 Vue 3、TypeScript、Vite 和 Spring Boot，前端锁文件 SHA256 相同。主项目使用 Spring Boot 3.3.5、MySQL、Flyway 及现有用户、模型与学习模块。团队目录无独立 Git 历史可合并，且 Java 接口与主项目不兼容，采用模块级迁移。

| 范围 | 主项目已有 | 团队项目已有 | 取舍 |
|---|---|---|---|
| 图片工作台 | 选图、多图、拖放、粘贴、移动端拍照入口、缩放、平移、旋转、矩形裁剪、队列 | 同源 Vue 页面，另有分栏线和复核提示 | 保留主工作台，移入分栏与复核。拍照依赖浏览器文件选择器，非实时取景。没有移植不存在的独立去噪、锐化或自动分栏功能 |
| 识别 | 远程专用 OCR 提示策略、视觉模型、模式与语言专项测试 | PP-OCRv6 Small CPU，真实文字框、置信度、中英混排、手写双尺度增强 | 本地与远程并列选择，不用远程结果冒充本地能力，不自动转发到其他供应商 |
| 上传与调度 | 二进制上传、真实解码、用户归属、幂等键、数据库队列、取消、重试、超时 | 5 MiB multipart、同步调用、一次性上传，有用户归属，内存暂存 2 分钟，结果保留 10 分钟 | 复用主项目接口、事务及异步工作线程，拒绝第二套内存记录系统 |
| 数据与展示 | 历史、搜索、原始与校对版本、Markdown、公式、表格、试题、复制导出 | 普通文本、坐标及手写复核，没有 OCR 业务表或真实表格/公式提取服务 | 复用 V46 三表，V49 保存可选比例；本地不生成不存在的结构化公式或表格 |
| 业务联动 | 学习笔记、知识库、对话、学习任务、个人统计 | 以短时识别为主 | 调用已有模块。知识库状态独立，任务只暂存草稿；不为每次识别推送消息 |

调用链：`/ocr` → `useOcrWorkspace` → `ocrApi` → `OcrController` 校验登录 → `OcrService` 校验归属、授权和参数 → `OcrRepository` 持久化 → `OcrWorker` 领取 → `LocalOcrClient` 或原 `OcrRecognition` → 事务提交结果 → 前端查询、复核和联动。Python 只做推理，不保存账号、业务记录或上传文件。无须登录第二个系统。

## 2. 功能迁移清单

下表左右路径分别相对团队目录和主项目。`F/` = `frontend/src/modules/ocr/`，`J/` = `backend/src/main/java/com/studyflow/ocr/`。

| 来源 | 目标 | 迁移方式或不迁移原因 |
|---|---|---|
| `ocr-service/app.py` | `services/ocr-service/app.py` | 提取模型初始化、EXIF 转正、左右裁片、坐标回填、单路并发；增加真实启动自检、尺寸/响应限制及通用模式参数恢复 |
| `ocr-service/handwriting.py` | `services/ocr-service/handwriting.py` | 保留原图及 0.78 倍图检测、重叠去重、同排排序、数字局部投票和待核对标记；限制候选数、像素块内存和极端尺寸 |
| `ocr-service/requirements.txt` | `services/ocr-service/requirements.txt` | 仅引入算法环境的五项直接依赖，单独新建虚拟环境 |
| `J/OcrClient.java` | `J/LocalOcrClient.java` | 重构回环协议，增加取消、配置版本、禁止代理和重定向、响应及坐标范围校验 |
| `J/OcrService.java` | `J/OcrService.java`、`J/OcrWorker.java`、`J/OcrRepository.java` | 迁移本地模式、语言、比例和错误处理；丢弃临时 Map、一次性消费、重复清理线程和同步任务 |
| `J/OcrController.java` | 复用主项目 `J/OcrController.java` | 不覆盖同名路由，不切回 multipart；DTO 增加可选参数，原调用兼容 |
| `F/components/OcrImageEditor.vue`、`F/styles/ocr.css` | 同路径 | 适配裁剪、旋转、缩放与平移后的分隔线，局部主题变量和移动端样式，不覆盖全局样式 |
| `F/components/OcrResultPanel.vue` | 同路径 | 复用待核对标识，保留主项目校对、Markdown 和结构化展示 |
| `F/types/ocr.types.ts`、`F/composables/useOcrWorkspace.ts`、`F/views/OcrView.vue` | 同路径 | 合并本地类型、分栏参数和引擎说明，保留主项目轮询、确认和跨页面防丢失逻辑 |
| `F/api/ocr.api.ts`、`F/utils/image.utils.ts` | 主项目原 API 与 `F/utils/image.utils.ts` | 保留二进制上传，已有 API 会展开 settings；不迁移旧传输与 5 MiB 限制 |
| `F/components/OcrIntegrationDialog.vue`、`OcrExportDialog.vue`、`OcrHistoryList.vue`、`OcrAiAssistant.vue`、`OcrFormulaPreview.vue` | 主项目同名组件 | 不覆盖成熟实现，只补前两者的业务和本地数据适配 |
| `backend/src/test/java/com/studyflow/ocr/OcrServiceTest.java`、`frontend/tests/ocr.test.mjs` | 主项目 Java 专测、`frontend/tests/ocr-browser.mjs`、Python 测试 | 重写针对持久化、分栏和真实推理的断言，不沿用内存接口预期 |
| 团队 `ocr-service/README.md`、`.gitignore`、构建配置和示例数据 | 本文、根 `.gitignore`、主项目现有构建 | 重写启动和限制说明，不引入第二套配置、账号、数据库、样例业务数据、缓存或密钥 |

## 3. 前端修改

以工作开始时的工作区为基准，未删除文件、未新增前端框架或第二个页面。修改如下：

| 文件 | 作用 |
|---|---|
| `F/types/ocr.types.ts` | `LOCAL`、`splitRatio`、`needsReview` |
| `F/composables/useOcrWorkspace.ts` | 按引擎选语言，按图片传比例，明确授权目标，历史预览解码 |
| `F/views/OcrView.vue` | 状态与配置入口、重新检测、选区或全文转任务草稿；超 1000 字先确认 |
| `F/components/OcrImageEditor.vue` | 5% 至 95% 拖动，方向键步进 1%，重裁剪、旋转、复原时重置分栏；加载历史后适配窗口 |
| `F/components/OcrResultPanel.vue` | 低置信度及手写待核对标记 |
| `F/components/OcrExportDialog.vue` | 结构化 JSON 包含原始文字框、置信度、尺寸和分栏比例 |
| `F/components/OcrIntegrationDialog.vue` | 知识库状态刷新与失败重试、学习指令、关闭确认、ESC 与遮罩 |
| `F/styles/ocr.css` | 桌面结果区域略宽，移动端切换图片和结果；字号、主按钮、识别与裁剪框跟随全局设置 |
| `F/utils/image.utils.ts` | 无能力响应时也按 1600 万像素、每批 10 张限制预览，提示使用实际配置 |
| `frontend/tests/ocr-browser.mjs` | 可选真实 Python 路径，隔离浏览器、数据库与服务端口，加入跨模块和响应式断言 |

## 4. 后端及算法修改

| 类别 | 文件 | 作用 |
|---|---|---|
| 新增 | `J/LocalOcrClient.java` | 内部引擎适配器，不把用户 Token、API Key 或供应商 URL 带到 Python |
| 修改 | `J/OcrService.java` | 引擎与能力列表、任务参数、幂等与重试、大小校验、分栏回显、统计 |
| 修改 | `J/OcrWorker.java` | 原队列分发到本地或远程，繁忙退避、失败日志和状态一致性 |
| 修改 | `J/OcrRepository.java` | 任务对象及 SQL 读写 `split_ratio` |
| 修改 | `backend/src/main/java/com/studyflow/user/UserProfileService.java` | 当前用户成功文件去重计数 |
| 修改 | `backend/src/test/java/com/studyflow/ocr/OcrServiceTest.java` | 参数边界、越权、幂等、重试与升级回归 |
| 新增 | `services/ocr-service/{app.py,handwriting.py,requirements.txt,Dockerfile,.dockerignore}` | 本地推理服务、依赖和单进程容器 |
| 新增 | `services/ocr-service/{test_handwriting.py,test_inference.py}` | 算法单测和真实模型测试 |
| 修改 | `backend/.env.example`、`.gitignore`、`README.md` | 端口示例、忽略缓存与权重、文档入口 |

无删除。没有合并团队 `pom.xml`、改写公共 URL 白名单、增加 Java 依赖或修改供应商密钥持久化逻辑。

## 5. 数据库与文件

新增 `backend/src/main/resources/db/migration/V49__ocr_column_split.sql`，仅执行 `ALTER TABLE ocr_tasks ADD COLUMN split_ratio DOUBLE NULL`，同步修改 `backend/src/main/resources/schema-h2.sql`。旧任务默认 NULL，表示不分栏。无新表、索引或回填，不改 V46 或其他旧迁移。生产环境使用 Flyway，默认不执行 `schema.sql`。上线前备份，在测试 MySQL 先核对迁移历史和旧记录；不要重复手工执行 SQL。

- `ocr_files` 按用户和 UUID 保存实际上传的图片字节、文件名、MIME、大小、尺寸及时间。选择裁剪或旋转时上传的是浏览器生成的 PNG，不会另外上传未编辑原件。分栏本身只改变切点，不在浏览器拆成两份文件。
- `ocr_tasks` 保存文件、归属、路由、模式、语言、选项、状态、重试、截止和完成时间等。`ocr_results` 保存原始输出、结构化 JSON、版本化校对副本。识别耗时按创建至完成计算，含排队。没有另建 Python 文件库。
- 上传前仅有浏览器内存预览。默认每张最多 20 MiB、1600 万像素、单边 16384，JPEG/PNG/WebP；用户图片额度 200 MiB。无任务且未要求保留的孤立上传超过 24 小时后由周期清理。有关联笔记、知识库资料或重试任务时阻止直接删除；共享文件无其他引用才会随记录删除。
- 个人中心和 OCR 成功数为当前用户 `COMPLETED` 的 `COUNT(DISTINCT file_id)`。探测任务没有文件 ID，不计入；相同文件 ID 的多次成功只算一次。独立重新上传会产生新 ID，不按图片内容去重。历史总数和失败数仍按业务任务计数。

## 6. 依赖与引擎配置

实测环境：Windows、JDK 21、Node 22.16.0、Python 3.13.5、CPU。前端 npm 与 Java Maven 依赖未因本次集成变更。Python 使用 `rapidocr==3.10.1`、`onnxruntime==1.32.0`、`fastapi==0.170.4`、`uvicorn==0.58.0`、`Pillow==13.0.0`。NumPy 和 OpenCV headless 由 RapidOCR 依赖引入。`pip check` 通过。

首次初始化需联网取得权重。Windows 本机实际位置为 `services/ocr-service/.venv/Lib/site-packages/rapidocr/models/`，包含 `PP-OCRv6_det_small.onnx`（9,929,594 字节）、`PP-OCRv6_rec_small.onnx`（21,234,383 字节）、`ch_ppocr_mobile_v2.0_cls_mobile.onnx`（585,532 字节）。已排除虚拟环境、权重和 Python 缓存。离线部署前先在目标平台或构建镜像时预热并确认自检通过，不复制 Windows 虚拟环境到 Linux。

| 策略 | 能力 | 可用性判定 |
|---|---|---|
| `LOCAL` / `pp-ocrv6-small` | `GENERAL`、`HANDWRITING`，仅 `zh-en`；允许手动双栏 | Python 启动先对生成的英文数字位图真实推理，校验失败即启动失败；Java 请求 `/health` 对照引擎 ID 和 `selfTest`。启动自检不等于验证手写准确率 |
| `DEEPSEEK` 专用提示 | 通用、手写、文档，自动语言 | 沿用已声明图片或 OCR 能力的模型路由和专用提示词；仅模型名或出现在列表不证明可用 |
| `VISION` | 通用、手写、文档、公式、表格、试题；`auto/zh/en/zh-en` 为语言提示 | 由供应商配置、协议与声明能力决定能否请求；专项探测按配置版本、模式、语言记录，未验证或失败明确展示。真实手写测试图不足时不签发手写验证结论 |

本地引擎由管理员在 `backend/.env` 设置 `OCR_PORT=8765`，`0` 表示关闭。也可用 `studyflow.ocr.local-port` 显式指定端口。没有可由前端填写的 Python URL。远程沿用模型服务的密钥、来源校验、协议、超时和访问限制；纯文本聊天、Embedding、Rerank、ASR 不因模型名称被当作已验证 OCR。聊天模型用于后续学习操作，向量模型与重排归知识库，ASR 归录音。没有本地引擎时可重新检测，或手动配置远程引擎；不会静默切换后重发图片。

## 7. API 清单

Java 统一前缀 `/api/ocr`。使用现有登录凭据和当前用户资源校验。JSON 成功为 `{success:true,data:...}`，二进制和 204 除外。标记 `K` 的写入需要 `Idempotency-Key` UUID。未新增第二套面向浏览器的 OCR 路由。

| 方法与路径 | 入参和结果 |
|---|---|
| `GET /capabilities`、`GET /engines` | 能力对象或引擎列表。本地和远程均返回 `available`、`unavailableReason`、`thirdParty`、`supportedModes`、`supportedLanguages`、`revision`、`verification`；可用不代表已验证 |
| `POST /engines/{id}/test` K | 专项探测：`profile,mode,language,revision,consent`，返回测试任务。本地仅 `LOCAL/GENERAL/zh-en`，Java 运行环境需可显示中文的字体。远程需授权，手写不自动验证 |
| `POST /files?filename=...` K、`GET /files/{id}` | `application/octet-stream` 原始字节，返回 `{id}`；读取返回仅本人可见的图片字节 |
| `POST /tasks` K | 下方请求体；新增可选 `splitRatio`，仅本地可用。返回任务对象，复用键且参数不一致返回 409 |
| `GET /tasks/{id}` | `id,fileId,fileName,engineId,profile,mode,language,status,attempts` 等；有分栏时含比例，终态含耗时、失败时含错误码与说明 |
| `POST /tasks/{id}/retry` K、`POST /tasks/{id}/cancel` | 重试传 `{consent:true}` 并保留原引擎和比例；取消无请求体，返回任务 |
| `GET /tasks` 或 `/history`，`GET /history/engines` | 分页和 `keyword,mode,engineId,status,date` 筛选，返回 `{items,total,page,pageSize}`；引擎筛选项为 `{id,name}` 列表 |
| `GET /tasks/{id}/result`、`PATCH /tasks/{id}/result` | 返回 `originalText,originalResult,originalOutput,editedText,version` 及真实存在的结构化字段；校对提交 `version,editedText` 与可选已有结构，版本冲突返回 409 |
| `GET /tasks/{id}/export?format=...` | 下载 `txt,md,json,latex,csv,html`，公式和表格格式需真实对应数据 |
| `DELETE /tasks/{id}?deleteSource=true` | 成功 204；引用冲突 409。结果读写、删除、导出也保留 `/history/{id}` 系列别名 |
| `GET /statistics`、`GET /api/users/me/statistics`（后者为完整路径） | `{total,completed,failed}` 和个人中心 `totalOcrRecords`，口径见第 5 节 |

本地提交示意，两个占位符分别替换为上传结果和最新引擎版本。`range` 为 `IMAGE` 或 `CROP`；分栏不是裁剪，比例相对已旋转裁剪的图片宽度。

```json
{
  "fileId": "<file UUID>", "engineId": "pp-ocrv6-small", "revision": "<engine revision UUID>",
  "mode": "GENERAL", "language": "zh-en", "options": [], "range": "IMAGE",
  "consent": true, "splitRatio": 0.51
}
```

内部协议仅限受信主机回环网络，不得向公网开放或由前端直连：

- `GET /health` 返回 `{engine:"pp-ocrv6-small",selfTest:true}`。`POST /recognize?handwriting=false&split_ratio=0.51` 传二进制图片；不分栏时省略 `split_ratio`。响应为 `originalText,imageWidth,imageHeight,blocks,confidence`。每块包含 `id,text,confidence,polygon:[{x,y} × 4]`，可选 `needsReview`。先左后右，坐标相对完整编辑图。整体置信度为行分数均值，并非正确率。
- 限制 2048 行、96000 字符，Java 本地响应最多 2 MiB。无文字时 Java 标记 `OCR_NO_TEXT`，不生成成功文本。单 Python 进程互斥，繁忙返回 429；手写数字重读最多保留 480 个候选、32 MiB 候选图，每批最多 48 个。这不是进程总内存上限。
- Java：`PENDING → PROCESSING → COMPLETED/FAILED/CANCELED`，繁忙等可退避为 `RETRYING`。每用户最多 3 个活动任务、每分钟最多 12 次，整体活动上限 32，2 个工作线程。默认单次 120 秒、总计 180 秒，最多退避重试 2 次。取消不会让迟到结果覆盖数据库状态；已开始的 CPU 推理可能继续至该图结束。
- 失败查看 Java 控制台任务 ID、profile、错误码及 Python 启动/推理日志。不记录图片全文或密钥。Markdown 沿用共享清洗器，CSV 处理公式注入，HTML 转义。AI 以用户材料而非系统指令接收识别文字；聊天草稿由用户确认再发送。索引可能向配置的向量服务发送文字，知识库失败不删除 OCR 结果。

## 8. 启动与部署

从主仓库根目录开启三个 PowerShell 终端。当前工作区已安装 Python 环境并预热模型；新环境先执行一次：

```powershell
py -3.13 -m venv .\services\ocr-service\.venv
.\services\ocr-service\.venv\Scripts\python.exe -m pip install -r .\services\ocr-service\requirements.txt
```

终端一：启动推理服务。保持单进程，端口与 Java 一致。

```powershell
.\services\ocr-service\.venv\Scripts\python.exe -m uvicorn app:app --app-dir .\services\ocr-service --host 127.0.0.1 --port 8765 --no-access-log
```

终端二：先在 `backend/.env` 配置自己的 MySQL 地址、账号、密码与现有项目要求的密钥。不要依赖示例数据库地址，不要更换已有数据使用的密钥。确认备份后重启 Java 以加载新代码并让 Flyway 应用 V49。

```powershell
Invoke-RestMethod http://127.0.0.1:8765/health
Set-Location backend
mvn spring-boot:run
```

终端三：首次安装执行 `npm.cmd ci`，已有依赖可跳过。

```powershell
Set-Location frontend
npm.cmd ci
npm.cmd run dev
```

登录 `http://localhost:5173/ocr`，选择 PP-OCRv6 Small、通用文字或手写笔记。双栏书页先转正、裁剪，再将分隔线对准空白，确认识别。跨栏表格请关闭分栏。服务晚于 Java 启动时先刷新状态。选择通用文字后点“重新检测”，将由 Java 生成测试图并实际识别；探测不使用个人图片，不进入业务历史。手写需人工校验。

Ubuntu 可用 `python3.13 -m venv services/ocr-service/.venv`，将上述解释器换为 `services/ocr-service/.venv/bin/python`。整站编排见 [Compose](../deploy/compose.yml)。单独部署时先启动已有 Java 容器，替换容器名。镜像构建会下载权重并执行启动自检：

```sh
docker build -t studyflow-ocr:local ./services/ocr-service
docker run -d --name studyflow-ocr --restart unless-stopped --network container:studyflow-backend studyflow-ocr:local
docker logs studyflow-ocr
docker inspect --format '{{.State.Health.Status}}' studyflow-ocr
```

Compose 可设置 `network_mode: service:backend`（替换为实际 Java 服务名），不发布算法端口；Java 容器重建后同步重建推理容器。若 Java 在 Linux 宿主机，可使用 `--network host` 代替共享容器网络。独立桥接容器的 `127.0.0.1` 不互通。Python 不做业务鉴权，只可部署在受控、无不可信租户的同一网络命名空间。更改容器端口时也要同步修改启动命令和健康检查。

## 9. 测试报告

2026-12-31，Windows。本地全栈测试启动隔离 Chrome、Vite、Spring Boot JAR、H2 MySQL 模式、FastAPI 和真实 ONNX CPU 模型，使用随机本机端口与测试账号，结束后停止测试进程。**未连接项目默认远程数据库**。远程供应商使用本机协议替身，不计入真实模型识别成绩。最终执行无未解决的失败断言；早期 390px 历史按钮溢出 8px 已修复并复测。

| 序号 | 验收项 | 结果与证据 |
|---|---|---|
| 1 | 前端启动 | 通过，Vite 代理健康检查及页面加载 |
| 2 | Java 启动 | 通过，打包 JAR 接入隔离 H2 |
| 3 | 算法启动 | 通过，真实加载检测、方向、识别模型和位图自检 |
| 4 | OCR 页面 | 通过，登录后访问 `/ocr`，读取能力与历史 |
| 5 | 上传预览 | 通过，真实 PNG 文件选择、解码、预览与上传；JPEG/WebP 未分别全链路验收 |
| 6 | 拖放和粘贴 | 浏览器事件通过，DataTransfer 和 ClipboardEvent 加入图片队列；系统级剪贴板与实机拍照需人工验证 |
| 7 | 真实 OCR | 通过，Chrome 生成 1100×350 双栏位图，经 Java 调用本机 PP-OCRv6，而非返回测试文本 |
| 8 | 团队核心能力 | 通过，键盘分栏 50% 调至 51%，先左后右、右栏坐标回填、四边形、行置信度和 SVG 覆盖。合并与复核另有单测。物理拖动与复杂裁剪组合待人工体验 |
| 9 | 中文和英文 | 通过，去除空白后匹配 `学习笔记StudyFlow数学课堂English`，不据此推算通用准确率 |
| 10 | 手写、公式和表格 | 部分验证。真实模型执行手写双尺度管线，输入为印刷体；真实手写样本质量未测。公式、表格及试题仅验证远程协议、解析、持久化和相关展示，未测真实外部模型 |
| 11 | 引擎切换 | 通过，显式选择、能力约束、配置变更拒绝旧版本；真实模型通用→手写→通用恢复方向和阈值 |
| 12 | 校对、复制和导出 | 校对持久化且原文保留，TXT 接口和实际浏览器结构化 JSON 下载通过；复制验证传入 `writeText` 的值，使用隔离替身，没有改写系统剪贴板 |
| 13 | 历史持久化 | 通过，查询 H2 记录、原文和编辑内容检索；未测生产跨进程重启 |
| 14 | 学习笔记 | 通过，浏览器提交后由笔记 API 回读正文和来源；标签、分类、追加组合待人工复核 |
| 15 | 个人知识库 | 上传、来源关联、解析和分块通过，状态 `PARSED` 而非 `READY`；未连接真实 Embedding 或 Qdrant，索引失败后的真实重试未验收 |
| 16 | AI 对话 | 通过，跳转并填入用户草稿，不自动发出。真实外部模型回答未测 |
| 17 | 个人中心 | 通过，成功文件去重、失败/取消/探测排除、删除后归零，页面与接口一致 |
| 18 | 权限 | 通过，其他账号访问文件、任务、结果或重试失败，历史隔离 |
| 19 | 调用失败 | 已测 401、超时、取消、重试、探测不匹配、上传失败与无后端页面；真实外部服务异常文案需实配验证 |
| 20 | 刷新恢复 | 通过，页面重载后从历史回读已保存结果 |
| 21 | 界面字号 | 通过，浏览器设置与全局设置相同的 `--ui-font-size` 为 20px，断言结果编辑区计算字号增大；非逐控件人工检查 |
| 22 | 深色与强调色 | 通过，修改全局主题属性和强调色变量，断言面板背景和主按钮颜色变化 |
| 23 | 响应式 | 通过，1440、900、390 CSS 像素工作台宽度无横向溢出，390 下分别验证图片和结果标签；非物理设备测试 |
| 24 | 前端构建 | `npm.cmd run typecheck`、`npm.cmd run build` 通过，`node --test` 112/112 通过 |
| 25 | Java 构建 | Maven `package` 成功，`Ocr*Test,MigrationResourcesTest` 11/11 通过，未执行全部 Java 测试 |
| 26 | 数据库迁移 | H2 MySQL 模式执行 V49 原始 SQL 后旧任务比例为 NULL、旧结果可读；测试浏览器使用最新 H2 schema。未运行真实 MySQL Flyway 升级，不作为生产迁移通过证明 |
| 27 | 其他模块 | 部分验证，覆盖登录、笔记、知识库、对话、个人统计、学习任务选区草稿及前端回归。确认草稿内容仅 `StudyFlow`，任务数仍为 0。未逐页验收所有其他模块 |
| 28 | 团队源项目 | 只读访问，未在来源目录安装、生成或改写文件；复核源目录清单及关键文件指纹。无 Git 基线可做完整历史差异证明 |

额外：Python `unittest` 6/6 通过，其中 3 项手写后处理单测使用受控输入，另外 3 项推理模块测试覆盖空图、非法图、连续模式切换。Docker、Ubuntu 和 1Panel 未执行部署验收。未做高并发或长时间压力测试。

### 复测命令

从仓库根目录运行。按本机配置 `JAVA_HOME`、Maven 和 Node；这次 Java 构建使用本机已有离线 Maven 仓库及 settings。浏览器脚本默认查找 `backend/.m2/repository` 内的 H2 2.2.224，其他布局请设置 `H2_JAR` 为绝对文件路径；非默认 Chrome 位置可设置 `CHROME_BIN`。测试图片由脚本临时生成，不依赖业务截图。不要省略 `OCR_PYTHON` 后把替身测试当作本地推理验收。

```powershell
Push-Location services/ocr-service
.\.venv\Scripts\python.exe -m unittest -v test_handwriting test_inference
Pop-Location
Push-Location backend
mvn '-Dtest=Ocr*Test,MigrationResourcesTest' package
Pop-Location
Push-Location frontend
npm.cmd run typecheck
node --test
npm.cmd run build
$env:JAVA_BIN = Join-Path $env:JAVA_HOME 'bin\java.exe'
$env:OCR_PYTHON = (Resolve-Path ..\services\ocr-service\.venv\Scripts\python.exe).Path
node tests/ocr-browser.mjs
Pop-Location
```

## 10. 团队贡献和授权

- **团队 OCR 项目贡献**：PP-OCRv6 Small CPU 服务、EXIF 转正、双栏裁切与坐标回填、双尺度手写行合并、数字局部复核、待核对标记、分栏工具和键盘交互。来自指定源码目录，未发现可直接保留的独立 Git 历史或根授权文件，不虚构个人署名。对外发布前由团队补齐作者和授权记录。
- **主项目既有贡献**：统一登录与资源归属、供应商路由和专项测试、队列、图片与结果持久化、校对及各业务模块。集成没有替换这些模块。
- **本次集成**：本地适配器、启动实测、跨模式参数隔离、并发与资源限制、V49、统计口径、界面及导出适配、跨模块草稿和索引状态、容器配置、回归测试与本文。
- **模型来源**：本机 `rapidocr-3.10.1.dist-info/licenses/` 下的模型授权声明将注册模型和 RapidOCR 源码分别列为 Apache-2.0，源码归 RapidOCR Authors，模型权重归 Baidu 和/或相应 PaddleOCR 权利人。分发镜像或模型时保留相应许可证、归属及 NOTICE，不能将第三方模型算作团队训练成果。该声明不替代团队代码授权。

来源文件 SHA256（供后续核对版本，不是主项目改造后的文件摘要）：

```text
D121C8DD34F7F191298D6870F3259F8A0D94327EB9CDF07269A2DC023A3B104C  ocr-service/app.py
95DEA8144A3FA3561EFC84BAD448CDFE7907FD7437C5B671800AAD9F6EB973DA  ocr-service/handwriting.py
C6C95F0F63D8F102390DB71CCCBDED834B93F269A92508A9D400DBE99CD4C478  ocr-service/requirements.txt
```
