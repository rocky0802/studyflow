# StudyFlow OCR 修复与联调报告

验收日期：2026-12-29（洛杉矶时间）。

**结论：已修复未验证引擎被禁用及图片上传 500，并用真实 Spring Boot、Vite、Chrome 和 H2 验证了核心链路。上游是本机固定响应夹具，不是真实 OCR。现有供应商识别仍为 BLOCKED，不能视为上线验收通过。**

## 根因与修复

| 问题 | 根因及处理 |
| --- | --- |
| 有配置却没有可选引擎 | `OcrService.engines/create/retry` 曾把 `ocr_tasks` 中 `file_id IS NULL` 的专项测试通过记录当作识别前置条件，`useOcrWorkspace.ts` 又过滤未验证模式。现在先检查账号归属、启用状态、模型能力、协议、配置完整性与 `UrlPolicy`，再单独展示验证结果。测试失败不等于禁止主动尝试。 |
| DeepSeek-OCR 被漏选 | `ModelCatalog` 识别实际模型 ID `deepseek-ai/DeepSeek-OCR` / `DeepSeek-OCR`，兼容此前按 `CHAT` 保存的条目；显式配置不兼容时仍拒绝，不自动改供应商或协议。 |
| 图片上传 500 | 在真实 Spring 容器中，`OcrService.upload` 直接读取 `@Repository` CGLIB 代理实例上的 `repo.db` 字段，该字段为 `null`。`OcrRepository` 已将 `JdbcTemplate` 私有化，上传、排队、取消、编辑、删除和清理由代理转发的仓库方法执行。 |
| 配置改动导致验证记录过期或发送目标变化 | `OcrService` 按模型及供应商有效配置生成路由修订；提交、专项测试、重试以及 `OcrWorker` 发起请求前校验该修订。更新后的配置使用新的验证记录；旧授权不能发送到新目标。 |
| 历史筛选与统计 | 修复历史过滤 SQL 拼接，支持按引擎和原始/编辑文本搜索。`UserProfileService`、`ProfileStatistics.vue` 在学习概览显示本账号识别记录数，排除无源图片的专项测试。 |

前端复用现有 OCR 工作台和结果组件。`useOcrWorkspace.ts` 保留页面手选，其次按账号恢复上次有效选择，再考虑默认值和候选；已手选的引擎不因改变模式而静默切换。配置变化监听、窗口回焦和重新进入可触发能力刷新。识别前向用户展示将接收图片的供应商和模型。`OcrTestDialog.vue` 发起获授权的专项测试并显示状态、错误、耗时和供应商实际返回的用量。

数据继续使用 `V46__ocr_workspace.sql` 的 `ocr_files`、`ocr_tasks`、`ocr_results`，未新建迁移、未修改已执行迁移。校对内容与原文独立。笔记和知识库记录保留原 OCR 来源，被引用的 OCR 记录不能直接删除。权限校验覆盖任务、文件及来源绑定。

## 请求与能力

`OcrController` → `OcrService` → `OcrWorker` → `OcrRecognition` → 现有 `ModelRequestRouter` / `AiHttpTransport`。本机 HTTP 夹具已验证请求方法、路径、模型 ID、Bearer 鉴权、非流式请求和用户上传的 PNG 字节。默认资源路径为相对 Base URL 的 `/chat/completions`，保留受 `UrlPolicy` 校验的路由覆盖。请求体仅含 `model`、`stream:false` 和单条 `user` 消息；消息由 `image_url` 的 MIME data URL 加 OCR 提示组成。不传聊天历史、系统提示、推理、工具、`response_format`、采样参数或显式输出 Token 限制。后端管理密钥，不向浏览器或日志发送密钥及图片 Base64。

现有原生策略对 `GENERAL` 使用 `Free OCR.`，对 `HANDWRITING`、`DOCUMENT` 使用文档 Markdown 提示；仅提供自动识别。兼容视觉策略可用六种模式，可通过提示指定语言，不使用独立的语言协议字段。公式、表格和试题要求返回并通过结构验证的 JSON。专项测试用已知文字或结构对比响应，而不只检查 HTTP 200；按账号、引擎、路由修订、模式及语言独立记录。一张普通图片识别成功不会给其他能力标记已验证。

上述为 **StudyFlow 实际发送的协议**，不代表现有供应商接受它。当前未确认真实供应商及其官方接口、Base URL、精确模型 ID、允许的图片编码、供应商图片/Token 限额和响应约束。20 MiB 是 **StudyFlow 上传限制**，不是供应商承诺。未连接配置中的私有 MySQL、未运行 Flyway、未向真实供应商发送图片或产生调用费用。

`GET /api/ocr/capabilities` 已用临时账号实测：无配置时 HTTP 200、`available=false`；隔离配置后 `available=true`。以下摘录使用夹具供应商，不含生产数据；`verification` 另按模式和语言返回，部署字段还包括 `defaultEngineId`、`latestTest`、`latestTestReason`、不可用原因和上限。

```json
{
  "available": true,
  "formats": ["image/jpeg", "image/png", "image/webp"],
  "maxFileSize": 20971520,
  "outputFormats": ["txt", "md", "json", "latex", "csv", "html"],
  "engines": [{
    "modelId": "deepseek-ai/DeepSeek-OCR",
    "providerName": "Loopback OCR Fixture",
    "available": true,
    "status": "UNVERIFIED",
    "supportedModes": ["GENERAL", "HANDWRITING", "DOCUMENT"],
    "supportedLanguages": ["auto"]
  }]
}
```

`UNVERIFIED`、`VERIFIED`、`TEST_FAILED` 表示可尝试引擎的验证状态；`DISABLED`、`UNSUPPORTED`、`UNAVAILABLE` 不可选并给出原因。实际语言由所选引擎约束，不把全局语言目录当成所有供应商的能力。

## 验收结果

| 场景 | 状态 | 证据或边界 |
| --- | --- | --- |
| NIO2 Spring Boot、H2、Vite 代理 | PASS | 本机健康检查直连和经代理均返回 `UP`；测试没有连 MySQL。 |
| 未验证引擎、授权、图片上传、结果与刷新恢复 | PASS | Chrome 选中测试记录 `DeepSeek OCR Fixture`，确认第三方目标后上传 `docs/testing/evidence/ocr-known.png`、预览并读取 `SF 64291`；刷新后从 H2 恢复。文字来自夹具，不是实际提取。 |
| 历史与数据隔离 | PASS | 任务、源图片跨账号读返回 404，另一账号历史为空；编辑后按引擎和编辑文本搜索，TXT 导出对应该编辑。 |
| 引擎切换与错误 | PASS | 手选后的另一个模型 ID 到达夹具；错误 Key 的 401、手动重试、超时及在途取消均按真实 HTTP 响应或中断处理。 |
| Markdown / 公式 / 表格的完整浏览器预览 | NOT_TESTED | 上一轮文档源码已加载，但 Markdown 页签不可见导致预览断言未运行完。脚本固定桌面视口后，重新运行审批超时。独立 Vue 用例已验证公式渲染。 |
| 学习笔记 | PASS | Chrome 保存后通过 API 读回真实 H2 笔记内容和 OCR 来源 ID。 |
| 知识库接收导入 | PASS | Chrome 导入后读到带 `sourceType=OCR` 及正确 `sourceId` 的资料。 |
| 无 Embedding 的知识库后处理 | FAIL | 上次隔离联调资料创建后到达 `FAILED`，未观察到 `PARSED`。隔离 H2 当时未加载 `V23`，Worker 在分块阶段还需写 `learning_document_activity`。复测脚本已补充现有迁移，但审批超时，未证实该修正已解决后处理。 |
| 真实 Embedding / Qdrant 检索 | NOT_TESTED | 未配置或调用真实向量服务，不把入库或 `PARSED` 当成 `READY`。 |
| 发送至 AI | PASS | Chrome 跳转 AI 页面并填入实际 OCR 资料草稿；没有自动发送，也未调用真实聊天模型。 |
| 个人中心 OCR 记录数 | PASS | 后端 H2 测试：当前用户有一条真实文件关联任务和一条无图片专项测试，统计为 1；另一用户为 0。新增页面卡片通过类型检查和构建，Chrome 卡片断言尚未跑。 |
| 修改模型配置后页面刷新 | NOT_TESTED | 已新增浏览器回焦刷新、旧修订拒绝和验证重置断言，尚未重新运行。 |
| 专项测试校验分支 | PASS | 后端聚焦测试验证内容校验及路由修订隔离；新增 HTTP 夹具刻意不匹配及匹配的断言未运行。真实专项测试为 BLOCKED，手写专项测试另缺少已知内容的真实手写样本。 |
| 前端检查 | PASS | `npm run typecheck`、`npm run build`、OCR Node 测试 11/11；浏览器脚本语法检查通过。 |
| 后端编译及聚焦测试 | PASS | `OcrServiceTest`、`OcrSourceOwnershipTest` 共 7 项通过。 |
| 完整后端套件 | FAIL | 此前 198 项中通过 71 项、错误 123 项、跳过 4 项、断言失败 0 项；123 项来自 `AiChatIntegrationTest` 初始化 Java Selector loopback pipe 失败。没有据此宣称 AI 对话、录音和其他模块全量回归通过。 |
| 可执行 Jar 重包 | FAIL | 最近重包在 Windows 将 Jar 改名为 `.jar.original` 时失败，根因未确认。此前通过编译类路径实际启动后端。 |
| MySQL/Flyway、真实 DeepSeek-OCR | BLOCKED | 尚无确认可用的开发/测试实例与许可调用范围。没有真实供应商响应、识别准确率或 Token 用量证据。 |
| 摄像头、剪贴板、拖拽、旋转与区域识别端到端 | NOT_TESTED | 保留现有功能；不能用本地上传或组件测试替代这些交互的验收。 |

### 六种模式

| 模式 | 隔离夹具传输、解析、H2 | 当前 DeepSeek 原生策略 | 真实供应商 |
| --- | --- | --- | --- |
| 通用文字 | PASS：纯文本并在 Chrome 显示 | 可尝试 | BLOCKED |
| 手写笔记 | PASS：Markdown 入库 | 可尝试；不代表已验证手写准确率 | BLOCKED |
| 文档识别 | PASS：Markdown 源码入库 | 可尝试；不保证复杂版面 | BLOCKED |
| 数学公式 | PASS：从兼容视觉夹具解析 LaTeX | UNSUPPORTED：原生请求返回 422 | BLOCKED：需手选兼容视觉模型 |
| 表格识别 | PASS：从兼容视觉夹具解析单元格 | UNSUPPORTED：未接入原生结构解析 | BLOCKED：需手选兼容视觉模型 |
| 试题识别 | PASS：从兼容视觉夹具解析题干，不添加答案 | UNSUPPORTED：未接入原生结构解析 | BLOCKED：需手选兼容视觉模型 |

## 使用与复测

1. 确认开发/测试环境及已有模型配置可用后启动后端和前端。若本机默认 Java Selector 无法启动监听，可用 `scripts/dev-start.ps1 -Nio2`，再执行 `scripts/dev-check.ps1`。默认启动会读取配置，勿用于未经确认的数据库。
2. 在 OCR 页直接选已有 `deepseek-ai/DeepSeek-OCR`，不必新增供应商或设置默认模型。选通用文字和自动识别，上传只含已知内容的小图，核对授权对话框的目标后提交。若要识别公式、表格或试题，显式选支持相应模式的视觉引擎。
3. 核对真实返回、历史恢复和导出，再按需保存笔记、导入知识库或送至 AI 草稿。真实供应商验收应记录实际使用的协议与模型、响应结果和对预期文字的比对，不记录密钥或图片 Base64。

复现本地夹具：用 Maven 运行 `OcrServiceTest` 后，在仓库根目录执行以下命令。它仅启动临时 H2、本地 Vite、Chrome 和回环夹具；需要允许本机回环操作。

```powershell
$report = [xml](Get-Content backend/target/surefire-reports/TEST-com.studyflow.ocr.OcrServiceTest.xml -Raw -Encoding utf8)
$env:OCR_TEST_CLASSPATH = ($report.testsuite.properties.property | Where-Object name -eq 'java.class.path').value
node frontend/tests/ocr-browser.mjs
```
