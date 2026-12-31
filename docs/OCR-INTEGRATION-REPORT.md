# StudyFlow OCR 迁移完整性与发布验收报告

2026-12-31 | Windows | 分支 `feature/ocr-integration` | 验收对象：当前工作区，不是 HEAD 或干净检出。

**结论：本地算法已真实接入，不能签署全部功能验收。** 浏览器选图、Java 异步调度、Python CPU 推理、持久化、校对及历史回读已连通。团队的临时存储与批量上限没有原样迁入。没有用外部模型替身证明识别能力。当前不能整仓提交、合并或上线，分支条件见第 15 节。

依据：只读检查 `F:\学习\全国大学生软件创新大赛\studyflow-feature-ocr\studyflow-feature-ocr`（左列），与 `F:\学习\全国大学生软件创新大赛\studyflow`（右列）逐模块比较，包含 `git diff --no-index`、源码调用关系、依赖指纹、测试断言及实测结果。没有在团队目录安装、运行或写文件。以下路径使用这些缩写：

- `F` = `frontend/src/modules/ocr`；`C` = `F/components`；`W` = `F/composables/useOcrWorkspace.ts`；`V` = `F/views/OcrView.vue`。
- `J` = `backend/src/main/java/com/studyflow`；`O` = `J/ocr`；`T` = `backend/src/test/java/com/studyflow`；`D` = `backend/src/main/resources/db/migration`；`P` = `ocr-service`。
- `B` = `frontend/tests/ocr-browser.mjs`，隔离 Chrome + Vite + Spring Boot JAR + H2。`B-本地` 另外启动真实 FastAPI + RapidOCR/ONNX；`B-协议` 的上游为本机 HTTP 测试服务，仅验证请求、响应和处理。`U` = `frontend/tests/ocr.test.mjs`，Vue/JSDOM 或组件边界测试。`J测` = `T/ocr/OcrServiceTest.java`；`P测` = `P/test_handwriting.py`、`P/test_inference.py`。
- **PASS**：仅指定断言通过。**FAIL**：不符合要求或执行失败。**NOT TESTED**：没有实测证据。**NOT APPLICABLE**：不存在该能力、脚本或已明确替换的实现。源码存在不等于运行通过。未使用生产账号、项目默认数据库、个人图片或真实供应商密钥。

## 1. 原始 OCR 项目功能清单

团队的 `O/OcrService.java` 在 `capabilities()` 只公布 `GENERAL`、`HANDWRITING`、`zh-en`、单引擎、无高级选项，明确关闭持久历史、结果保存和取消。`O/OcrClient.java` 调回环 HTTP，`P/app.py` 加载 PP-OCRv6 Small 检测及识别模型；算法包含 EXIF 转正、手动双栏、坐标回填，`P/handwriting.py` 进行手写多尺度合并和数字复核。不是独立训练的六模式模型。

Vue 有选图、拖放、粘贴、拍照入口、预览、平移缩放、旋转裁剪、分栏、队列、结果复核、导出和业务组件。页面包含的公式、表格、历史等入口并不代表原 Java 服务提供相应能力。原服务用 5 MiB multipart、用户归属、一次性上传（2 分钟）、同步识别、结果 Map（10 分钟）；没有 OCR 业务 SQL。前端批量上限 20，后端同时识别 1 张。原 Java 5 项测试使用模拟客户端，不是模型精度测试。

## 2. 主项目 OCR 功能清单

保留原工作台和模型服务，加入本机 CPU 引擎。`V → W → F/api/ocr.api.ts → O/OcrController.java → O/OcrService.java → O/OcrRepository.java → O/OcrWorker.java`。工作线程按任务选择 `O/LocalOcrClient.java → P/app.py` 或 `O/OcrRecognition.java → J/model/client/AiHttpTransport.java`，终态及结果在同一事务写入。个人中心按成功文件去重；笔记、知识库、对话和学习任务调用已有模块。

主项目额外提供：二进制上传与解码、20 MiB/1600 万像素/单边 16384 限制、每批 10 张、幂等键、取消/重试/超时、历史检索与删除、版本化校对、专项探测、结构化输出、AI 操作。`F/mocks/ocr.sample.ts` 仅在开发环境显式启用 `VITE_OCR_DEMO=true`，不参与本次真实识别。无引擎时只能本地预览，不能伪造完成。

## 3. 逐项迁移对照

|原始功能|团队源码|主项目源码|迁移状态|验证与依据|
|---|---|---|---|---|
|检测、方向分类、识别、CPU 模型|`P/app.py`|`P/app.py`、`O/LocalOcrClient.java`|保留并加启动自检|PASS：B-本地、P测真实加载和识别|
|EXIF 转正|`P/app.py`|`P/app.py::recognize`|保留 `exif_transpose`|NOT TESTED：未使用带方向标签的实拍图|
|左右裁片、先左后右、右栏横坐标修正|`P/app.py`|`P/app.py`、`O/LocalOcrClient.java`|保留|PASS：B-本地 51% 分栏，末框横坐标大于 550|
|手写原图及 0.78 倍检测、重叠去重、行序|`P/handwriting.py`|`P/handwriting.py`|保留，加资源边界|PASS：P测合并断言，B-本地执行手写分支；真实笔迹见第 10 节|
|数字局部重读、投票、负号及待核对|`P/handwriting.py`、`C/OcrResultPanel.vue`|同路径、`O/LocalOcrClient.java`|保留|PASS：P测受控候选、复核标记和批量边界；NOT TESTED：真实手写复核 UI|
|互斥、健康检查及请求限制|`P/app.py`、`O/OcrClient.java`|`P/app.py`、`O/LocalOcrClient.java`、`O/OcrWorker.java`|单进程锁、探活与队列退避|PASS：启动与健康检查；NOT TESTED：高并发争抢|
|依赖、端口、启动说明|`P/requirements.txt`、`P/README.md`、`O/OcrClient.java`|`P/requirements.txt`、`backend/.env.example`、`O/LocalOcrClient.java`、`docs/ocr-integration.md`|保留 `OCR_PORT`，增加容器配置|PASS：指纹、pip、回环启动；NOT TESTED：容器部署|
|文件上传与本人访问|`F/api/ocr.api.ts`、`O/OcrController.java`、`O/OcrService.java`|同路径、`O/OcrRepository.java`|二进制替换 multipart|PASS：B 真实上传，跨用户 404|
|一次性文件、同步推理、临时 Map|`O/OcrService.java`|`O/OcrService.java`、`O/OcrWorker.java`、`O/OcrRepository.java`|替换为异步持久化|NOT APPLICABLE：旧协议；PASS：J测、B 历史、取消、重试|
|选图、拖放、粘贴、拍照入口|`C/OcrImageEditor.vue`、`F/utils/image.utils.ts`|同路径、`W`|保留|PASS：B 文件与浏览器事件；NOT TESTED：物理相机|
|预览、裁剪、旋转、缩放及范围|`C/OcrImageEditor.vue`、`V`|同路径、`F/utils/image.utils.ts`|保留并接通范围下拉|PASS：B-本地实际裁剪后上传，旋转与缩放检查预览|
|5% 至 95% 分栏、方向键 1%、单图隔离|`C/OcrImageEditor.vue`、`W`、`F/styles/ocr.css`|同路径、`F/types/ocr.types.ts`、`D/V49__ocr_column_split.sql`|保留并持久化|PASS：B 指针和键盘、U 防串图、J测边界及重试|
|队列、批量处理|`W`、`O/OcrService.java`|同路径、`V`|保留队列，20 改 10|PASS：U 按序；FAIL：与原项目 20 张容量不等价|
|模式、引擎、语言和状态|`V`、`W`、`F/types/ocr.types.ts`|同路径、`O/OcrService.java`、`frontend/src/modules/provider/components/OcrTestDialog.vue`|改为用户授权和专项测试|PASS：B、J测；NOT TESTED：真实远程供应商|
|坐标框、置信度、纯文本、校对|`C/OcrResultPanel.vue`、`C/OcrImageEditor.vue`|同路径、`O/OcrService.java`|保留，增加版本保存|PASS：B-本地 SVG、原文及校对回读|
|Markdown、公式、表格、试题组件|`C/OcrResultPanel.vue`、`C/OcrFormulaPreview.vue`|同路径、`O/OcrRecognition.java`|主项目提供远程结构解析|PASS：B-协议及 U；NOT APPLICABLE：团队本地专项推理|
|复制和导出|`C/OcrExportDialog.vue`、`F/utils/export.utils.ts`|同路径、`O/OcrService.java`|保留并补本地结构数据|PASS：B JSON/TXT、U CSV，系统剪贴板未写入|
|历史界面|`C/OcrHistoryList.vue`、`W`|同路径、`O/OcrRepository.java`|接主项目历史，团队端未提供持久化|PASS：B、J测检索、刷新和删除|
|笔记、知识库、聊天交接|`C/OcrIntegrationDialog.vue`、`F/utils/chat-handoff.ts`|同路径、`J/knowledge/task/KnowledgeWorker.java` 等|复用主项目业务|PASS：B 回读与草稿；NOT TESTED：向量索引完成|
|AI 整理|`C/OcrAiAssistant.vue`|同路径、主项目聊天 SSE|沿用主项目|PASS：B-协议十项指令；NOT TESTED：外部模型效果|
|OCR 数据库|无专用表|`D/V46__ocr_workspace.sql`、`D/V49__ocr_column_split.sql`、`backend/src/main/resources/schema-h2.sql`|复用主项目三表|PASS：H2；NOT TESTED：MySQL 升级|
|测试|`T/ocr/OcrServiceTest.java`、`frontend/tests/ocr.test.mjs`|同路径、`T/ocr/OcrSourceOwnershipTest.java`、B、P测|按新协议重写，补单图隔离|PASS：第 8 至 11 节；NOT TESTED：原目录独立执行|

## 4. 已完整迁移的功能

按源码与运行链确认：PP-OCRv6 Small 本机服务、双栏拆分与坐标还原、中英混排、手写增强管线、行置信度、复核字段、图片分栏交互及参数传递均在主项目实现。不是只有前端页面。真实模型的通用和手写路径都已调用，但仅能证明管线执行，不能推出真实课堂手写正确率。

## 5. 未迁移与差异

没有发现整套缺失的团队独有算法。以下行为不等价：未照搬临时 Map、一次性文件 ID、multipart、同步处理、空文本成功和 20 张队列；沿用主项目容量、历史及失败语义，旧客户端不能直接混用。原上传 2 分钟和结果 10 分钟过期不再适用，已提交图片按主项目留存策略处理。未复制模型缓存、团队环境文件或业务数据。四种额外专项推理不是团队项目已实现而被遗漏的能力。

没有并行部署第二套 Java OCR 系统。`/history` 和 `/tasks` 部分路径是同一控制器的兼容别名；知识库直接导入扫描件的 `J/knowledge/rag/KnowledgeExtractor.java` 是另一个入口，已有提取文本时不要求再次用视觉模型识别。未发现需要直接删除的旧 Java 客户端或第二套配置。未做全仓运行时死代码覆盖分析。

## 6. 已发现并修复的 Bug

|问题与原因|修复|复测|
|---|---|---|
|工作台“重新检测”只刷新能力；本地健康检查没有专项凭据|点击调用 `POST /api/ocr/engines/{id}/test`，服务端生成图，真实推理后核验。远程需确认，检测中轮询，重新进入时只跟踪已有任务。离线、手写或不适配只刷新，不签发通过|PASS：B-本地通用从未验证到已验证；B-协议授权后故意答错，显示检测失败|
|检测只看终态，语言与引擎设置不同步，专用策略只接收 `auto` 而弹窗没有此选项|按用户、引擎、配置版本、策略、模式、语言取最近非取消探测。模型服务按实际支持语言构造选项，工作台选项改变后重新取值|PASS：J测、B 覆盖检测中、取消恢复、错语言拒绝、切模型与版本失效；NOT TESTED：模型服务弹窗逐项点测|
|模型发现仅凭名称推断图片能力|发现逻辑不再因 DeepSeek-OCR 名称覆盖纯文本声明；校验协议、路由、配置、图片能力，声明不当作验证通过|PASS：J测 `catalogDoesNotInferVisionFromAnIdAgainstExplicitTextCapabilities` 和 B 纯聊天模型不可选|
|不支持图片与普通参数错误混淆|只有明确的拒图错误码映射为不支持；认证、额度、参数、网络等失败单列原因，不直接展示上游响应正文|PASS：B-协议，见第 11 节|
|识别范围下拉永久禁用，未应用裁剪时可能提交整图|联动原裁剪工具，画框时禁止开始与批量识别，切整图清除裁剪，保留旋转|PASS：B-本地 1100×350 变为 528×297，右栏文字不进入结果，切回整图后两栏均可识别|
|失败后改图仍可能重试原服务端文件|改图转为新上传，提交结果未知时先确认；未改图的重试保留原路由和文件|PASS：U 失败后编辑回到 LOCAL；B-协议 401 后原任务重试成功|
|结构化模式返回空数组、表格无首行单元格或空 Markdown 仍可成功|解析时拒绝无有效专项内容的响应；不限制正常跨行单元格的后续占位行|PASS：J测 `emptySpecializedResponsesAreNotSuccessfulRecognitions`|
|测试依赖 Git 未跟踪截图，缺少原项目单图分栏隔离回归|Java 和 Chrome 各自生成位图；增加单图、跨引擎隔离测试，清理失效样式和未用导入|PASS：U、B、Maven 均不读取 `docs/testing/evidence/ocr-known.png`|

## 7. 尚未解决的问题

|事项|结果|影响与需补证据|
|---|---|---|
|真实 New API、多模态模型和 AI 整理|NOT TESTED|没有可用且获授权的外部测试渠道；需用目标模型实测图片输入、五种可自动探测模式的实际返回、手写样本及十项 AI 输出|
|手写质量|NOT TESTED|没有带人工真值的真实手稿，不能用印刷字体代替；手写模式允许主动使用，不自动发放验证结论|
|MySQL 及真实向量索引|NOT TESTED|需要隔离 MySQL 备份副本、Embedding 和 Qdrant；须验证 V49、重启回读、索引 READY、检索及重试|
|原有 20 张容量|FAIL|主项目仍限制 10 张，需确认产品是否接受。不能将 11 至 20 张称为已兼容|
|物理设备和完整发布包|NOT TESTED|真机相机、系统剪贴板、触屏、长文复杂排版、容器冷启动、长时间负载和干净检出构建尚未验证|
|授权与待提交边界|NOT TESTED|尚无团队公开发布授权凭据；未审查全部业务截图和二进制内容，当前工作区不能直接整体提交|

本地 Java 探测图包含中文，缺字会返回 `OCR_PROBE_FONT`，部署镜像需安装可显示中文的字体。Python 自检仅证明启动时模型可读取英文数字。更换本地同名权重而端口和适配器版本不变时，需重新检测；本地 `revision` 不是权重文件摘要。远程只适配 Chat Completions，不能把仅 Responses 协议的模型当作已支持。

## 8. 前端构建与工作台验收

|命令（`frontend`）|结果|依据|
|---|---|---|
|`npm.cmd run typecheck`|PASS|`vue-tsc -b --pretty false` 退出 0|
|`npm.cmd run build`|PASS|Vite 产出 `dist`，含 `OcrView` 独立资源，退出 0|
|`npm.cmd run test:notifications`|PASS|15/15|
|`npm.cmd run test:profile`|PASS|17/17|
|`npm.cmd run test:location`|PASS|10/10|
|`node --test --test-reporter=spec`|PASS|最终 114/114，失败、取消、跳过均为 0；前三组包含其中，不累加|
|通用 `npm test`、`npm run lint`|NOT APPLICABLE|`frontend/package.json` 没有对应脚本，不以类型检查冒充 lint|
|`node tests/ocr-browser.mjs`，设置 `JAVA_BIN`、`OCR_PYTHON`|PASS|独立脚本，退出 0。早期第 5 项 AI 断言期待“生成分层”与实际“结构清晰的课堂笔记”不符，首次 FAIL；按产品指令修正断言后全量重跑，仍逐项核对十种不同指令|

|操作|结果|测试依据及边界|
|---|---|---|
|文件选择、上传、预览|PASS|B 的文件选择器设置 PNG，`naturalWidth`、上传字节和结果均检查|
|拖拽上传|PASS|B `DataTransfer` + `DragEvent` 进入队列，预览宽 1100，之后实际识别|
|粘贴|PASS|B `ClipboardEvent` 加入第 2 张图；NOT TESTED：操作系统粘贴权限|
|拍照|NOT TESTED|入口 `input[capture=environment]` 存在，非独立取景器，无物理摄像头验收|
|裁剪、范围、恢复|PASS|B 下拉选择、鼠标框选、应用、读取实际上传尺寸、恢复原宽|
|旋转、缩放|PASS|B 右转 90 度的变换和放大百分比变化、复位；NOT TESTED：旋转叠加裁剪再识别、触控双指|
|识别语言、引擎|PASS|B 选择专用、通用视觉和本地；本地锁定中英，通用视觉英文提示传到上游；U 不静默换服务|
|高级选项|PASS|B `orientation` 勾选后收到 `Read rotated text`；其他四项段落、表格、公式、版面有独立提示映射，逐项效果 NOT TESTED。仅 VISION 提供|
|开始、进度、失败重试|PASS|B 等待真实任务状态；无百分比时用不定进度，不伪造数值。B-协议 401 出现失败，再点击重试得到成功，历史为两条不同尝试|
|结果编辑、撤销、保存|PASS|U 撤销及原始副本；B 修改后保存，原始输出未改，TXT 回读为校对文本|
|纯文本、原始结果|PASS|B 切换标签，校验 `SF 64291`，本地实际原文见第 10 节|
|Markdown|PASS|B-协议 `# Fixture document` 进入预览后得到标题节点|
|结构化|PASS|B-协议验证公式 MathML、表格单元格 42、试题字段；B-本地有坐标与真实分数|
|复制|PASS|B 断言传入 `navigator.clipboard.writeText` 的值；系统实际写入 NOT TESTED，保护原剪贴板|
|下载|PASS|B 浏览器实际下载 JSON 并核对分栏与框，TXT 接口回读，U 表格 CSV/Markdown；其他文件格式端到端 NOT TESTED|
|历史、刷新、检索、删除|PASS|B 重载后从历史打开、按编辑文字和引擎查询、接口删除；J测覆盖原文与搜索通配符|
|12、14、16、18、20 px|PASS|B 注入全局 `--ui-font-size`，编辑器计算字号为基准 × 15/14，误差小于 0.1px；不是逐控件强制同一字号|
|浅色、深色、强调色、紧凑属性|PASS|B 切换 `data-theme`、`data-compact` 和 `--accent-choice`；面板背景变化，按钮为 `rgb(18, 100, 80)`，紧凑组合无整体横向溢出；紧凑间距差值及设置页操作 NOT TESTED|
|桌面、平板、移动、溢出|PASS|每档字号测 1440、900、390 图片页、390 结果页，共 20 组合，检查工作台 `scrollWidth`；未逐行人工检查换行、浏览器缩放和真机|
|弹窗关闭|PASS|B 修改后 ESC 引发未保存确认、关闭按钮可用；遮罩、放弃关闭分支 NOT TESTED|
|空状态、禁用、加载、错误|PASS|B 初始无图禁止开始、裁剪中禁用、运行中有进度、检测错误展示；U 后端缺失不生成假结果。未全量视觉比对其他模块|

## 9. 后端与算法构建

|步骤|结果|依据|
|---|---|---|
|初次 Maven 沙箱执行|FAIL|本机回环 socket 权限被拒绝，210 项中失败 60、错误 27、跳过 8。未通过跳过测试规避|
|授权后离线 Maven `package`，含编译、测试、打包|PASS|首次复跑 210 项无失败/错误，跳过 8；补空结构测试后最终 211 项，203 通过、0 失败、0 错误、8 跳过，`BUILD SUCCESS`，产物 JAR 用于 B|
|OCR 专测及迁移资源|PASS|最终 Surefire：`OcrServiceTest` 12/12、`OcrSourceOwnershipTest` 1/1、`MigrationResourcesTest` 1/1，已包含在总数|
|`MySqlMigrationTest` 5 项|NOT TESTED|缺 `STUDYFLOW_MYSQL_TEST_URL`；新库、历史表、学习偏好、设备会话、学习计划升级均跳过。未发现本机可用 MySQL 服务端或 Docker 环境|
|`AiChatIntegrationTest` 3 项|NOT TESTED|条件未启用：`vueComposerUploadsAndReloadsThroughTomcat`、`studyBrowserAgainstIsolatedBackend`、`recordingBrowser`。独立 OCR 浏览器脚本不替代这三项|
|Python 环境|PASS|Python 3.13.5，`pip check` 无依赖冲突，`python -m unittest -v test_handwriting test_inference` 6/6，其中 3 项受控算法单测、3 项实际引擎模块测试|
|FastAPI 启动及 Java 调用|PASS|B 通过 `uvicorn app:app` 启动单进程，加载 CPU 模型并识别 `Study 2026` 后才接受 `/health`，Java 校验引擎标识及 `selfTest`，再调用 `/recognize`|

复测时使用 JDK 21、Node 22.16.0；本机 Maven 使用 `-o -s target/recording-offline.xml -Dmaven.repo.local=.m2/repository` 和 `-DargLine=-Djdk.net.unixdomain.tmpdir=./target -Dfile.encoding=UTF-8`，不提交本机 Maven 缓存和 settings。一般环境命令如下，依赖准备与服务启动详见 [集成说明第 8 节](ocr-integration.md)。

```powershell
Push-Location ocr-service
.\.venv\Scripts\python.exe -m pip check
.\.venv\Scripts\python.exe -m unittest -v test_handwriting test_inference
Pop-Location
Push-Location backend
mvn package
Pop-Location
Push-Location frontend
npm.cmd run typecheck
npm.cmd run build
npm.cmd run test:notifications
npm.cmd run test:profile
npm.cmd run test:location
node --test --test-reporter=spec
$env:JAVA_BIN = Join-Path $env:JAVA_HOME 'bin\java.exe'
$env:OCR_PYTHON = (Resolve-Path ..\ocr-service\.venv\Scripts\python.exe).Path
node tests/ocr-browser.mjs
Pop-Location
```

`H2_JAR` 可指定 H2 2.2.224 的绝对路径，默认在 `backend/.m2/repository`；`CHROME_BIN` 可指定 Chrome 路径。省略 `OCR_PYTHON` 将漏测真实推理，不能复现本报告的完整结果。

## 10. 真实 OCR 识别结果

以下为 B-本地实测。Chrome Canvas 生成真实编码的位图，经过 Java 解码、实际 HTTP 发送到本机 PP-OCRv6 Small CPU、结果保存和 API 回读；不是拍摄的真实课堂资料，也不是把已知文字直接当作模型返回。有效结果示例按最后一轮输出记录，换行记为 `\n`。单样本匹配不能外推准确率。

|输入|实际模式|结果|输出或断言|
|---|---|---|---|
|正常双栏 PNG 1100×350|GENERAL|PASS|去空白后 `学习笔记StudyFlow数学课堂English`，至少 4 个四边形，置信度均大于 0，右栏坐标已回填|
|同图手动裁剪左栏|GENERAL|PASS|上传 528×297，含 `StudyFlow`，不含 `数学课堂` 或 `English`|
|中文 JPEG|GENERAL|PASS|`学习笔记`|
|英文 WebP|GENERAL|PASS|`StudyFlow English`|
|公式 PNG|GENERAL|PASS|`x + 1 = 42`，仅普通字符，无 LaTeX 结构|
|带网格表格 PNG|GENERAL|PASS|`Unit\nLabel\n42\nValue`，无行列结构|
|试题 PNG|GENERAL|PASS|`1. What is 4 + 6?\nA.10\nB.12`，无题目对象|
|文档 PNG|GENERAL|PASS|`Course Notes\nStudyFlow 2026`，不是标题层级测试|
|双栏印刷体 PNG|HANDWRITING|PASS|`handwriting=true`、`split_ratio=0.51`，结果含 `English`；P测再切回通用时恢复方向分类与 0.5 阈值|
|空白 PNG|GENERAL|PASS|任务失败 `OCR_NO_TEXT`，无虚构文字，Python 空行不生成置信度|
|损坏 PNG，仅 20 字节|上传校验|PASS|HTTP 400，未送引擎|
|超限 20 MiB + 1 字节|上传校验|PASS|HTTP 413，未送引擎|

**六模式专项判定**：`O/OcrRecognition.java::prompt/parse/probe/verify` 和 `P/app.py::recognize`。LOCAL 只支持中英混合；DEEPSEEK 仅 `auto`；VISION 的 `auto/zh/en/zh-en` 是语言提示，不是翻译选项。模式不会静默切换第三方供应商。

|模式|实际处理机制|测试范围|真实专项验收|
|---|---|---|---|
|通用文字|LOCAL 普通检测；DEEPSEEK `Free OCR.`；VISION 保留行段纯文本|PASS：实际中英、双栏、裁剪；B-协议检查两条远程路径|PASS：仅 LOCAL；远程 NOT TESTED|
|手写笔记|LOCAL 双尺度、去重、数字复核；VISION 手写笔记 Markdown；DEEPSEEK 与文档共用转换提示，并非独立手写增强模型|PASS：印刷体走本地手写分支，受控数字复核，远程 Markdown 解析|NOT TESTED：无真实笔迹真值，手写不自动验证|
|数学公式|VISION 要求 JSON `formulas[].latex/displayMode`，提取 LaTeX，公式预览|PASS：B-协议 `x=2` 解析与 MathML 节点；J测拒空数组|NOT TESTED：外部公式识别；LOCAL、DEEPSEEK NOT APPLICABLE|
|表格识别|VISION `tables[].headerRows/rows`，单元格及行列跨度校验|PASS：B-协议可编辑单元格 42，J测拒绝空表|NOT TESTED：外部表格还原；LOCAL、DEEPSEEK NOT APPLICABLE|
|试题识别|VISION `questions[].stem/options`，不补未印出的答案|PASS：B-协议题干 Q 且未生成答案，J测拒空数组|NOT TESTED：外部试题识别；LOCAL、DEEPSEEK NOT APPLICABLE|
|文档识别|VISION 明确阅读顺序和标题、列表、页眉等；DEEPSEEK 文档转换；解析 Markdown|PASS：B-协议标题渲染，J测拒空 Markdown|NOT TESTED：外部版面识别；LOCAL NOT APPLICABLE|

## 11. 数据库与接口

浏览器后端强制 `jdbc:h2:mem:ocr;MODE=MySQL`、Flyway 关闭，加载 `schema-h2.sql` 和测试所需模块 SQL。资源解析和 H2 升级均不能证明 MySQL 上线安全。未执行生产 DDL 或操作已有用户数据。以下 HTTP 路径默认带 `/api/ocr` 前缀。

|检查|结果|依据|
|---|---|---|
|数据库结构与旧数据|PASS|V46 定义 `ocr_files/ocr_tasks/ocr_results`。J测 `columnMigrationPreservesExistingTasksAndResults` 在临时 H2 构造升级前表及旧结果，执行 V49 原文件 `ADD COLUMN split_ratio DOUBLE NULL` 后旧值 NULL、原文仍可读|
|真实 MySQL Flyway|NOT TESTED|第 9 节的 5 项跳过；上线前在隔离副本执行 migrate/validate、核对历史记录与新任务、再次执行无待迁移项。不能用 `schema.sql` 替代完整迁移链|
|认证、归属与引用|PASS|`users.require`；B 未登录 `GET /history` 401，另一个用户读取文件、任务、结果 404，历史为 0；J测他人重试 404；关联笔记后删除 409|
|上传与任务|PASS|`POST /files?filename=...` 为 `application/octet-stream`；`POST /tasks` 传 `fileId/engineId/revision/mode/language/options/range/consent`，`splitRatio` 仅本地。B 上传，J测不支持参数、越界、NaN、跨引擎分栏拒绝|
|重复请求|PASS|J测同键同参得到同一任务，比例改变 409，探测同键幂等，重试保留原路线和比例；U 队列顺序。不同键重新上传不做内容去重，网络竞争压力 NOT TESTED|
|本地推理与清理|PASS|`GET /health`，`POST /recognize?handwriting=…&split_ratio=…` 二进制回环；Python 内存处理。J测过期孤立上传被删除，已引用及明确保留的图片不删；周期调度跨 24 小时 NOT TESTED|
|结果、历史与导出|PASS|B `GET /tasks/{id}`、`GET/PATCH /tasks/{id}/result`、`GET /history`、`GET /tasks/{id}/export`、`DELETE /tasks/{id}`，版本化编辑保留原始输出，删除返回 204|
|专项检测五态|PASS|B-协议慢响应检查 `TESTING`；错误样本 `OCR_PROBE_MISMATCH → TEST_FAILED`；匹配本次任务标记 `VERIFIED`，其他语言/模式 `UNVERIFIED`；明确拒图 `UNSUPPORTED`。对应未验证、检测中、已验证、不支持、检测失败。停用和离线另属服务可用性|
|探测存储与切换|PASS|`GET /capabilities`、`GET /engines` 使用 `ocr_tasks.file_id IS NULL` 专项任务，不计历史。J测隔离用户及取消恢复；B 修改模型后旧版本提交 409，焦点刷新加载新配置和未验证状态|
|上游图片协议|PASS|B-协议核对 `/v1/chat/completions`、单条 user 的 `image_url` PNG Base64 解码后字节、text 提示和 `stream=false`；J测核对请求体。实际 New API 渠道 NOT TESTED|
|错误分类|PASS|B-协议明确 400 `unsupported_image_input` → `OCR_IMAGE_UNSUPPORTED`；一般 400 → `UPSTREAM_HTTP_400`；401 → `UPSTREAM_HTTP_401`；429 额度错误 → `INSUFFICIENT_QUOTA`。未将所有 400 判为不支持；402、422、DNS 故障逐项注入 NOT TESTED|
|超时、取消、重试|PASS|B-协议挂起后 `TIMEOUT`，在途取消为 `CANCELED`，另测 401 手动重试；`O/OcrWorker.java` 依据终态决定是否写结果。CPU 已开始的工作未必立即终止|

## 12. 其他模块联动

|联动|结果|证据与限制|
|---|---|---|
|保存笔记|PASS|B 调 `notesApi.create`，按返回路径回读正文和 `sourceId`，不是界面提示；测试正文来自受控上游。分类、标签和追加组合 NOT TESTED|
|个人知识库上传与解析|PASS|B 经 `knowledgeApi.upload` 到原业务，回读 `sourceType=OCR`、来源 ID、`PARSED`、`chunkCount>0`|
|真实向量索引、检索和索引重试|NOT TESTED|测试库未设 Embedding，`J/knowledge/task/KnowledgeWorker.java` 仅配置向量模型后进入 EMBEDDING、写向量、READY。本次停在 PARSED；未使用真实 Qdrant，不能据此宣称索引完成|
|发送至 AI 对话|PASS|B 跳转 `/chat`，编辑器出现学习材料；U 验证一次性内存草稿及账号隔离。按设计不自动发送，真实模型回复 NOT TESTED|
|学习任务|PASS|B-本地选中 `StudyFlow`，任务表单仅填选区，任务总数仍为 0，未擅自保存|
|个人中心与删除统计|PASS|B 同一文件通用和手写均成功只计 1，删除其中一条后再删最后记录归零；他人统计 0，探测不计；`/api/users/me/statistics` 和个人中心页核对|
|刷新恢复|PASS|B `Page.reload` 后从历史重开并核对已保存原文，校对另有 PATCH 和导出回读；未保存内容、后端重启恢复 NOT TESTED|

AI 整理均由 `C/OcrAiAssistant.vue` 调主项目 `streamChat`，B 逐个点击、确认、检查 `<ocr_material>` 中的原文、十个不同请求及 SSE 结果显示。下面 PASS 只指交互和协议，非生成质量。

|动作|协议测试及指令断言|真实模型输出|
|---|---|---|
|AI 智能纠错|PASS：纠正明显|NOT TESTED|
|段落排版|PASS：整理段落|NOT TESTED|
|去除多余换行|PASS：仅去除|NOT TESTED|
|提取核心知识点|PASS：提取核心|NOT TESTED|
|生成课堂笔记|PASS：结构清晰的课堂笔记|NOT TESTED|
|生成学习摘要|PASS：学习摘要|NOT TESTED|
|生成复习提纲|PASS：复习提纲|NOT TESTED|
|解释数学公式|PASS：公式的变量|NOT TESTED|
|生成练习题|PASS：生成复习题|NOT TESTED|
|整理为 Markdown|PASS：可直接编辑的 Markdown|NOT TESTED|

## 13. GitHub 提交安全检查

|检查|结果|依据与处理|
|---|---|---|
|分支、暂存区与差异|PASS|`git branch --show-current` 为 `feature/ocr-integration`；`git diff --cached --stat` 空；`git diff --check` 通过。没有执行 add、commit、merge、push 或强推|
|密钥、Token、密码|PASS|仅限工作区文本抽查：`git grep --untracked -IlE` 常见 API Key、GitHub Token、JWT、私钥格式无命中；环境赋值命中为模板或隔离测试值。`application.yml` 密码取环境变量。未对 Git 历史、图片或全部二进制做完整密钥审计，不能保证零泄漏|
|环境文件、缓存、日志和嵌套仓库|PASS|`git ls-files -co --exclude-standard` 按敏感路径过滤只见前后端 `.env.example`；无实际 `.env`、上传目录、node_modules、dist、target、虚拟环境、模型权重、常见缓存或日志，`git ls-files -s` 无 gitlink。未复制队友 `.git`|
|忽略规则|PASS|保留原环境、依赖、构建和运行数据排除规则，补 `.venv/`、`__pycache__/`、`.pytest_cache/`、`*.pyc`、`*.onnx`、`*.onnx.data`、`backend/.m2-cache/` 和根目录临时截图。忽略规则不移除已跟踪文件|
|整仓提交边界|FAIL|检查时有 205 个已修改文件、1 个既有删除和大量未跟踪目录/文件。`docs/testing/evidence/` 含聊天、邮件、个人中心等截图，未审隐私；`deploy/` 有无关 SQL，不能批量纳入。主项目 OCR Java、模型路由、V46/V49 及前序迁移、工作台测试、算法文件也有未跟踪项，不能只提交已跟踪差异|
|大型文件及业务数据|NOT TESTED|尚未人工审核所有资源。已跟踪 `frontend/.font-staging/noto-sans-sc.tgz` 约 4.65 MB、`inter.tgz` 约 1.89 MB；未跟踪 `frontend/public/images/studyflow-ai-avatar.png` 约 2.25 MB。`backend/database.sql` 未见 INSERT。未删除这些文件；不把截图或本机数据库当成验收附件|
|依赖与文档|PASS|两个 `frontend/package-lock.json` SHA256 均为 `4C53BA9C0C3C2207F7106601E5D693D50087A294874CB6E0F2B03521AA9CB016`，Java 复用主项目 Maven 依赖，不覆盖额外的 POI、PDFBox、CSV、MyBatis Plus。Python 两份 requirements SHA256 均为 `C6C95F0F63D8F102390DB71CCCBDED834B93F269A92508A9D400DBE99CD4C478`；固定 RapidOCR 3.10.1、onnxruntime 1.32.0、FastAPI 0.170.4、uvicorn 0.58.0、Pillow 13.0.0。无新增直接依赖，未生成全量传递依赖锁。`backend/.env.example` 已有 `OCR_PORT=8765`，README 和启动说明已同步|
|来源与授权|NOT TESTED|团队目录未见可保留的独立提交历史和明确的团队发布许可。保留团队贡献记录和第三方归属，公开发布前由团队确认作者与授权，分发镜像/模型需保留所需许可及 NOTICE|

来源复核：团队 `P/app.py` SHA256 `D121C8DD34F7F191298D6870F3259F8A0D94327EB9CDF07269A2DC023A3B104C`，`P/handwriting.py` SHA256 `95DEA8144A3FA3561EFC84BAD448CDFE7907FD7437C5B671800AAD9F6EB973DA`。团队贡献包括本地服务、分栏、坐标还原、手写增强及交互。模型和框架归相应第三方权利人，不列作团队训练所得。详见 [集成说明第 10 节](ocr-integration.md)。

## 14. 本轮文件变动

以本轮验收开始时的工作区为准，非相对 Git HEAD。既有未跟踪文件在本轮被编辑时也归为修改。

|类型|文件|
|---|---|
|新增|`docs/OCR-INTEGRATION-REPORT.md`|
|修改：文档和提交边界|`README.md`、`docs/ocr-integration.md`、`.gitignore`|
|修改：Java OCR|`O/OcrService.java`、`O/OcrRecognition.java`、`O/OcrWorker.java`、`O/LocalOcrClient.java`|
|修改：模型|`J/model/router/ModelCatalog.java`、`J/model/client/AiHttpTransport.java`、`J/model/client/UpstreamException.java`|
|修改：工作台|`V`、`W`、`C/OcrImageEditor.vue`、`F/styles/ocr.css`、`F/types/ocr.types.ts`、`frontend/src/modules/provider/components/OcrTestDialog.vue`|
|修改：测试|`T/ocr/OcrServiceTest.java`、`frontend/tests/ocr.test.mjs`、`frontend/tests/ocr-browser.mjs`|
|删除|无。既有 `frontend/src/modules/notification/mocks/notification.mock.ts` 删除不属于本轮，未还原或改动|

Python 算法、Dockerfile、V49、H2 schema、个人中心统计及原工作台属于验收前工作区已有内容，本轮审计和测试，不重复计算为本轮新增。测试产物、临时图片及本机环境不属于交付源码。

## 15. 最终发布结论

|问题|结论|判定依据|
|---|---|---|
|团队 OCR 是否完整迁移？|核心实现已迁入；严格等价验收 FAIL|不是只迁页面。真实 CPU 链路成立，但 20 张容量未保留，旧协议与存储有意替换，手写真值等仍缺证据|
|是否可提交独立功能分支？|有条件可以；当前整仓提交 FAIL|先人工筛选文件，纳入必要的未跟踪源码、迁移和依赖，排除业务截图、数据及无关修改，复核授权和暂存差异，干净检出复测后再由用户确认|
|是否可合并主分支？|否，FAIL|提交边界、真实 MySQL 升级、目标渠道及所声称专项能力未完成验收，需确认批量上限差异|
|是否可部署正式环境？|否，FAIL|还需真实向量检索、手写样本、目标环境模型预热和中文字体、设备验证、资源与数据留存检查|
|是否存在阻塞？|是|优先处理提交边界与授权、MySQL、外部模型及索引。若只发布本地通用文字，也须另行限定发布范围，不能按六模式全功能宣传|

验收结束，保留本地工作区等待确认。未提交、未推送、未合并，未更改团队源项目。
