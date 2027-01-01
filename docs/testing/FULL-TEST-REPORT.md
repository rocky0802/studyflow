# StudyFlow 全项目发布前验收

2026-12-31，Windows，`feature/ocr-integration` 当前工作区。不是 HEAD、干净检出或生产环境。结论和计数见文末；[缺陷记录](BUG-REPORT.md)、[OCR 专项](OCR-INTEGRATION-REPORT.md)、[发布门槛和改动清单](RELEASE-CHECKLIST.md)。

**不批准整仓提交、合并或正式部署。** 隔离运行和本地 OCR 可用。110 个场景组中 75 个通过，4 个未达要求，20 个受阻，9 个未执行，2 个不适用；只有 69.44% 的适用场景有通过证据。

## 范围和证据

已核对根 README、前后端依赖、迁移和现有测试。未找到项目级 AGENTS.md 或 Maven Wrapper。保留 Node 内置测试、Vue SFC/JSDOM、Chrome CDP、JUnit 5、Spring Boot Test、MockMvc、H2 和 Python unittest，不增设第二套测试框架。仅隔离账号、合成资料、回环服务及独立内存库；未连默认业务库。H2 初始化不等于在 MySQL 跑过 Flyway。

**计数单位**为下表每个唯一 ID 的验收场景组，不把框架断言、重复运行、浏览器不同尺寸或其他报告中的引用再相加。状态限于测试名称和实际列；PASS 只指执行过的断言，FAIL 指实测或可复现对照不符合要求，BLOCKED 缺设备、权限或依赖，NOT TESTED 未测，NOT APPLICABLE 本项目不适用。优先级为失败影响。修复列“无”指本轮无需改动，“待验”指尚未签收，B 编号见缺陷记录。未通过项不视为成功。

下表前置、源码和证据采用以下缩写，测试方法名未写类时属于 A，可按方法名定位；每行继承本节环境。

- `F` = `frontend/src/modules`；`U` = `frontend/tests`，短名如 `U/profile` 指 `profile.test.mjs`。`N` = Node/JSDOM，按用例使用内存对象、模拟 fetch 或存储。
- `J` = `backend/src/main/java/com/studyflow`；`T` = `backend/src/test/java/com/studyflow`；`D` = `backend/src/main/resources/db/migration`。`A` = `T/AiChatIntegrationTest.java`；`H` = Spring/MockMvc 或 Tomcat + 独立 H2；`L` = H + 本机 HTTP/协议替身，不代表供应商推理或网络。
- `C` = `U/typography-browser.mjs` Chrome + Vite 样式夹具，`CL` = 同脚本的真实 Spring 代理分支，`CR` = `U/recording-browser.mjs` Chrome + 模拟麦克风 + Spring；`CA` = `U/image-ui.test.mjs` 的 live composer，JSDOM + Tomcat，不是 Chrome。`CO` = `U/ocr-browser.mjs`，本机 CPU 推理和远程协议替身分开。`P` = `services/ocr-service`。`R` = 只读源码/配置对照，`E` = 需要独立外部环境。

## 账号及个人中心

|编号|模块|名称|前置|操作|预期|实际|状态|级别|源码|修复|证据|
|---|---|---|---|---|---|---|---|---|---|---|---|
|A-01|账号|注册、重复邮箱和同名|H|用两邮箱重复注册相同显示名|邮箱唯一，昵称可同名|201、409、201，按邮箱登录|PASS|P1|J/auth/AuthService.java|无|accountRegistrationProfileAndPasswordLifecycle|
|A-02|账号|登录及改密|H|独立账号登录，更新简介、昵称和密码再登录|错误输入 401，改密撤销旧会话|不存在账号和错密均 401；资料回读一致，旧会话失效|PASS|P0|J/auth、J/user/UserProfileController.java|无|同 A-01|
|A-03|账号|浏览器身份生命周期|CL|访受保护页、注册、登录、记住邮箱、刷新、退出|回登录页，仅邮箱预填|路由拦截、注册登录、重开个人中心、退出及邮箱回填通过，密码为空|PASS|P0|frontend/src/router/index.ts、F/auth|无|U/typography-browser.mjs live 分支、learning-browser.log|
|A-04|账号|会话及过期|H|退出重登、查设备、过期请求、重置密码|旧状态不可用，个人数据仍在|重登城市保留；过期、重置码过期及复用被拒|PASS|P0|J/auth/SessionService.java、J/user|无|T/LocationWeatherIntegrationTest、profileRecovery*、unauthenticatedExpiredAndOversizedRequestsAreBlocked|
|A-05|账号|邮箱验证和头像表单|N|模拟验证、修改邮箱、上传及取消|错误可见，成功后正确跳转|验证、需重登、multipart 进度/取消和拒绝均断言|PASS|P1|F/profile|无|U/profile:138、404|
|A-06|账号|真实头像持久化、邮箱收信、第三方登录绑定|E|真文件、收码、授权后回读|重登有效|未配隔离邮箱和外部身份应用，头像端到端也未覆盖；QQ 单列|BLOCKED|P1|J/user、J/auth|待验|未发外部邮件，无供应商回执|
|A-07|档案|学习目标、授权和偏好|H/L|保存、换用户、撤回授权并重发|按当前授权携带资料|两协议、重生成和编辑验证资料更新，未授权不携带|PASS|P1|J/user、J/chat、F/profile|无|learningProfileRoundTripValidationAndOwnerIsolation、consentUpdatesAndRevocation*、streamAndModelSwitch*|
|A-08|个人中心|统计、导出和清理|H|建活动/删除记录，导出本人数据|不计回收站及他人，不误清理|活动记录计数、导出范围、忙碌保护及冲突回滚通过|PASS|P0|J/user/UserDataService.java|无|profileStatisticsAndExportMatchActiveRecords、profileCleanup*、profileDeletion*|

## 工作台和学习任务

|编号|模块|名称|前置|操作|预期|实际|状态|级别|源码|修复|证据|
|---|---|---|---|---|---|---|---|---|---|---|---|
|D-01|工作台|今日分子和分母|H|跨时区建今日 5 项明日 1 项，完成 2 项|今日 2/5=40%，明日不计入|任务页、日历、overview 和个人中心匹配，空日接口为 0|PASS|P1|J/workspace、F/dashboard|无|studyTaskStatisticsShareAccountDayAndRemainIdempotent|
|D-02|工作台|跨周补做|H|本周新排 1 项，只完成上周任务|实际 1，计划内 0/1|修复前缺字段；修复后返回 1、0/1、0%，今日未误增|PASS|P1|J/workspace/service/WorkspaceService.java、F/dashboard/views/DashboardPage.vue|B02|dashboardSeparatesCatchUpFromThisWeeksPlan|
|D-03|工作台|有效时长和多端|H/N|重复开启、重复心跳、46 秒失联、失焦和切换页面|一段只计一次，失活不补时|冲突返回 409，一条 interval；日/周/月/累计与个人中心相同；任务计时跨路由保持，失焦停止|PASS|P1|J/workspace、F/dashboard、F/learning|无|workspaceSessions、U/workspace:284 起|
|D-04|工作台|日期分割与趋势切换|H/N|跨年、周一午夜，切换 7/30 天|区间按日裁剪，零活动不丢|秒数和活动切换断言通过；单点视觉未单验|PASS|P1|J/workspace、F/dashboard/components/WorkspaceTrend.vue|B03|T/workspace/service/LearningCalendarTest、U/workspace:216|
|D-05|工作台|建议、目标和降级|L|无资料、设置目标、重新生成、上游 503|无模型不假称 AI，频控、失败降级|GENERIC、限频 429、规则 RULE；个性化输入受授权控制|PASS|P1|J/workspace/service|无|workspaceSuggestion、workspaceSuggestionAutomaticFallback|
|D-06|定位|问候、城市、缓存、拒绝|N/L|24 小时边界、手选和定位、天气错误|问候按时段，天气无伪造|时段切换、缓存、用户隔离和异常路径通过|PASS|P2|F/chat、J/location|无|U/chat-contracts、U/location、T/LocationWeatherIntegrationTest|
|D-07|工作台|实时定位天气及真实建议|E|授权实际位置、联网请求|真实城市、天气和建议|未获测试渠道或位置许可|BLOCKED|P2|F/dashboard、J/workspace|待验|无真实地图或模型回执|
|D-08|工作台|连续/最长天数、文档总数、快捷入口|H|构造断档和历史筛选并逐卡跳转|各卡与目标页一致|未逐卡核验及完整回算|NOT TESTED|P1|F/dashboard/views/DashboardPage.vue|待验|已有概览测试不替代专项|
|D-09|工作台|截图原始数据核账|E|按同一账号、时间点重算|相同口径严格一致|没有业务快照，未连接原库；下文仅解释口径|BLOCKED|P1|J/workspace|待验|无原始区间和任务明细|
|L-01|学习任务|创建、日期、完成、反馈、撤销、删除|H|建任务、重复完成和撤销，填 12 分钟反馈后删|幂等，反馈不增有效时长|重复完成时间相同；2→1→0，删除后今日 4 项；另一账号不可见|PASS|P1|J/workspace、F/learning|无|studyTaskStatisticsShareAccountDayAndRemainIdempotent|
|L-02|学习计划|草稿、编辑确认和拒绝|L|无效响应、有效草稿、改 90 再改 25 分钟、重复确认|仅有效且确认后创建一次|无效 502；READY 时任务和计划均 0，超预算 400，确认只生成一项 AI 任务|PASS|P0|J/learning/StudyPlans.java、F/learning|无|studyPlanGenerationValidatesAndRequiresIdempotentConfirmation|
|L-03|学习任务|启动学习与跨页恢复|CL|创建五项，开始学习切页，完成两项，编辑确认 AI 草稿|任务计时不丢失，数据库记录正确|首轮浏览器和 H2 断言通过，生成的第六项为修改后标题|PASS|P1|F/learning、J/workspace|无|studyBrowserAgainstIsolatedBackend、learning-browser.log|
|L-04|学习任务|提醒联动|H|到期提醒、重复分发、核对任务|一次通知不自动完成|去重、日期归属和提醒不提前均符合|PASS|P1|J/workspace、J/notification|无|studyReminderDispatchDeduplicatesAndDoesNotCompleteTasks、earlyReminderIsProjectedOnce*|
|L-05|学习任务|筛选与编辑组合|H|改优先级、课程、时长、截止日期，搜索、未来和逾期再查询|字段与列表一致|35 分钟与截止时间持久化，课程大小写搜索命中，明日不计今日，完成后逾期解除|PASS|P1|J/learning/StudyTasks.java|无|studyTaskEditsAndCombinedFiltersSurviveReload；非逐项 UI 操作|

**截图解释**：今日按账号当地计划日统计，1/2 是 50%，无任务显示空状态，不计算 0/0。本周从当地周一开始；本周实际完成按完成时间，计划内完成按本周排期且已完成，不能直接用前者除以计划 8。只有计划内完成 1 项时才是 1/8。今日 11 分钟可以包含在本周 30 分钟内；最近七个自然日含今日，若同一截点、按未舍入秒数相差恰为 46 分钟，差额应来自周一之前。周日两窗口重合，若仍差 46 分钟则不能用窗口解释。月、累计另算；手填反馈、预计时长不是有效计时。未使用截图数字构造通过结论。

## 对话、模型和知识库

|编号|模块|名称|前置|操作|预期|实际|状态|级别|源码|修复|证据|
|---|---|---|---|---|---|---|---|---|---|---|---|
|C-01|对话|会话生命周期|H|新建、检索、改名、删除、重新读历史|归属正确，失败不留空壳|CRUD、跨用户隔离和首条回滚断言通过|PASS|P1|J/chat|无|conversationCrudSearchAndUserIsolation、rejectedFirstMessage*|
|C-02|对话|流式输出与上下文|L|连续提问、停止、重生成、断线续看|保存活跃分支、用量和部分回答|分片 UTF-8、停止上游、快照恢复、分支及 token 通过|PASS|P1|J/chat、F/chat|无|streamedChineseMarkdown*、stopCancels*、regenerationAndEdit*、detachedStream*、U/ai-api|
|C-03|对话|图片输入和生成|L|发图提问、生成、编辑、取消、超时|请求路由不混用|视觉对话、生成和 multipart 编辑分别断言，超时不自动重发|PASS|P1|J/model、J/chat|无|visualQuestions*、imageEdit*、imageTimeout*、U/ai-api|
|C-04|对话|搜索、智能体与工具|L|切模型、查询、批准写笔记、拒绝草稿|仅传当前问题，写操作需授权|来源过滤、显式确认、工具降级和拒绝不执行通过|PASS|P1|J/agent、J/chat|无|searchOnlySends*、agentPersistsOnlyApprovedNote*、rejectedNativeTools*|
|C-05|对话|复制、代码语法着色、首字和总耗时精度|C|复制并对照时钟、不同语言代码|内容一致，计时准确|仅核对代码块样式和流事件，未核剪贴板、语法着色及计时精度|NOT TESTED|P2|F/chat、frontend/src/shared/utils/renderMarkdown.ts|待验|未见共享渲染器内的语法着色步骤|
|C-06|对话|Markdown 渲染边界|R|核对 HTML、图片、链接及公式处理|外部内容先处理再展示|原始 HTML/图片转义，DOMPurify 白名单，KaTeX trust=false；仅源码核对|PASS|P1|frontend/src/shared/utils/renderMarkdown.ts|无|renderMarkdown；不构成安全认证|
|M-01|模型|供应商增改删、发现、默认与禁用|L|修改配置、导入同名、禁用后调用|保留显式协议，不回传密钥|保留凭证、去重、默认模型和用户归属通过|PASS|P1|J/model|无|providerCrud*、remoteDiscovery*、modelDefaults*|
|M-02|模型|Chat Completions、Responses、思考和工具能力|L|切换协议，测试流和工具回合，改模型|按路由发请求并使旧结果失效|两种 payload 及事件、思考配置、探测证据通过|PASS|P1|J/model、J/chat|无|responsesAdapter*、solEffort*、probeTracks*、cancelledProbe*|
|M-03|模型|错误与连接限制|L|运行既有错误映射、超时和来源策略测试|单独分类、保留白名单|400/401/403/404/429/500/502/503、TIMEOUT、来源限制通过|PASS|P1|J/model/client|无|connectionTestsClassify*、realHttpTimeout*、urlPolicyRequires*|
|M-04|模型|真实 New API、直连及搜索服务|E|实际执行 Chat、Responses、视觉、绘图、工具与搜索|真实回执和用量|未配置获准的测试渠道，不以回环替代|BLOCKED|P1|J/model、J/chat|待验|无真实调用|
|K-01|知识库|附件导入、批量分块与通知|CA|发真实文件回读；拖入 MD/TXT，检查分块和消息|两项 PARSED 并只有一条通知|中途一次终态断言失败，改为等待终态后两项均分块，通知 1 条，全部已读可回读|PASS|P1|F/knowledge、J/knowledge/task/KnowledgeWorker.java|B05|vueComposerUploadsAndReloadsThroughTomcat、attachment-ui.log|
|K-02|知识库|文档格式、定位和解析|H|构造 PDF、DOCX、PPTX、表格并导入|真实内容、页码可读取|四类正文及页码筛选、PDF 页面可解码；其他账号不可读|PASS|P1|J/attachment、J/knowledge/rag|无|attachmentDocumentsExtractRealTablesSlidesAndPages|
|K-03|知识库|向量、混合、重排与引用|L|两库索引，Top K=3，阈值 0.1，查询后回查引用|维度、模型、范围、来源正确|三维向量、嵌入/重排路径、HYBRID、文档过滤和归属均通过|PASS|P1|J/knowledge/service/impl/RetrievalServiceImpl.java|无|knowledgeVectorWireProtocolIsolationAndRestart、T/VectorProtocolFixture|
|K-04|知识库|失败、重建和清理|L|索引被拒、关键词查询、恢复再索引，切模型和删除|解析不等于索引，旧索引不可混用|解析 1、就绪 0，关键词仍可用，重试 READY；替身检查索引一致性|PASS|P1|J/knowledge/task、F/knowledge/components/KnowledgeSettings.vue|无|knowledgePreservesKeywordSearch*、knowledgeVectorWireProtocol*；重建提示仅源码核对|
|K-05|知识库|关键词检索与无结果|H|两库问 6 题，回查引用|召回至少 .8，无匹配不编造|Recall@3=.8、MRR@3=.8，5/5 引用可回查，负例 1/1 为空，严格模式 NO_MATCH|PASS|P1|J/knowledge/service/impl/RetrievalServiceImpl.java|无|knowledgeKeywordEvaluation、target/knowledge-eval.json|
|K-06|知识库|整篇长 PDF 摘要能力|R|对照 prepare 的取数、预算和输出|覆盖全文或分层聚合|只检索局部片段，缺独立全文策略；已限制提示口径，不能保证真实模型遵守|FAIL|P1|J/knowledge/rag/KnowledgePrompt.java、J/knowledge/service/impl/RetrievalServiceImpl.java|B04 部分|prepare、knowledgeVectorWireProtocolIsolationAndRestart；非真实 PDF 摘要测试|
|K-07|知识库|扫描 PDF 转写流程|L|上传无文本 PDF，显式选择 OCR 后再解析|不能假称已识别，应复用已取得文本|显式作业及转写复用通过，非实拍文字准确率|PASS|P1|J/knowledge/rag/KnowledgeExtractor.java|无|knowledgeScanRequiresExplicitJobAndReusesTranscript|
|K-08|知识库|分类、标签、搜索、分块重叠精度|H|多分类组合检索，对照相邻块原文|命中、重叠符合配置|创建、解析和关键词已覆盖；未逐项核对标签及重叠|NOT TESTED|P2|F/knowledge、J/knowledge/rag/StructuredSplitter.java|待验|CR 不含完整组合|
|K-09|知识库|外部 Embedding、Qdrant、Rerank|E|实际建索引、断点恢复、问答、删除和复查|远端计数和引用一致|无独立 Qdrant 与外部模型，模拟协议不代替|BLOCKED|P0|J/knowledge|待验|仅 VectorProtocolFixture|
|K-10|知识库|附件策略异常|N|返回缺少扩展名的配置并打开导入|不崩溃且禁止上传|曾出现 map 异常；现明确提示并禁用|PASS|P1|F/knowledge/components/KnowledgeImport.vue|B08|U/image-ui：knowledge import rejects incomplete attachment limits|

## 智能录音和笔记

|编号|模块|名称|前置|操作|预期|实际|状态|级别|源码|修复|证据|
|---|---|---|---|---|---|---|---|---|---|---|---|
|R-01|录音|权限与启动失败|CR/N|拒绝授权、注入 NotReadableError，再启用模拟设备|提示可见，无空记录|拒绝、无法读取、指定设备授权及轨道释放通过|PASS|P1|F/recording|无|CR:104、U/workspace:155|
|R-02|录音|录制、暂停、重点和回放|CR|开始、标记、暂停、继续、结束，重复录制和播放|可生成和重放真实 Blob|MediaRecorder 生成 WebM 6721 字节；模拟音源，不是课堂实录|PASS|P1|F/recording|无|recording-browser.log、CR:114 起|
|R-03|录音|本机失败恢复|CR|触发配额不足、IndexedDB 事务失败、下载和重试|不增加虚假记录，音频可恢复|失败时分别维持 0 和 1 条，紧急下载大于 1000 字节，重试成功|PASS|P0|F/recording/services/audio-storage.service.ts|无|CR:119、149，U/profile:206|
|R-04|录音|云端同步与删除范围|CR/H|断网同步、恢复、删本地副本、刷新服务器回放|本地和服务器状态分离|同步失败提示、重试、回放通过；删除和账号归属检查通过|PASS|P1|F/recording、J/recording|无|CR:160 起、recordingLifecycleAndOwnership|
|R-05|录音|转写、重新转写、课堂总结、知识点及提纲|L|上传 WAV，选 zh，失败重试，生成三种结果后改稿|正确 ASR 协议，旧总结失效|multipart 文件和语言正确，错误后重试、摘要请求含转写，改稿后旧结果清除|PASS|P1|J/recording|无|recordingLocalModelProtocolAndRetry|
|R-06|录音|知识点宽度与转写编辑|CR|编辑表格和公式、保存为笔记、切到知识点|内容可读且占用详情宽度|Markdown、KaTeX，阅读区至少详情宽度 90%，笔记入口可见|PASS|P2|F/recording|无|CR:166–185|
|R-07|录音|物理麦克风和真实课堂识别|E|切换设备，录中文课堂，检查时间、波形和 ASR|音量时间真实，结果可复核|没有实体设备授权或真实 ASR|BLOCKED|P1|F/recording、J/recording|待验|模拟设备不等同实机|
|R-08|录音|倍速、精确进度、音频导入、TXT/JSON|CR|导入、拖进度条、倍速播放并核对导出|逐项内容准确|仅测 WAV 上传、播放、原始下载、Markdown；其余未执行|NOT TESTED|P2|F/recording|待验|CR、recordingLifecycleAndOwnership 覆盖子集|
|N-01|笔记|版本、搜索、回收和恢复|H|创建多版本、旧版本提交、搜索、回收、恢复|拒绝冲突并保留历史|旧版本 409、恢复初稿、最近与回收站数量正确|PASS|P1|J/notes/NotesService.java|无|T/NoteHistoryChecks.java、noteHistoryAndSoftDelete|
|N-02|笔记|防抖、串行、失败保护|N|连续编辑、挂起保存、再编辑，模拟断网、离开、重试|只写最终稿，失败不覆盖|依序写 second@1、third@2，失败保留 fourth，阻止卸载，重试至版本 4|PASS|P0|F/notes/composables/useNotes.ts|无|U/image-ui：note autosave debounces；模拟仓储|
|N-03|笔记|预览及分屏|C|切预览/分屏、测字号|编辑器和 Markdown 独立可见|预览不显示源框，分屏两侧 20px；共享标题/列表/公式/表格/代码断言通过|PASS|P2|F/notes、frontend/src/shared/utils/renderMarkdown.ts|无|C、U/typography|
|N-04|笔记|跨模块来源|H/L|录音转笔记、回收和永久删除，智能体确认后写笔记|本人来源、可追溯、不重复|关联录音 ID，重复保存同一 ID，已批准写入；OCR 另见 O-15|PASS|P1|J/notes、J/agent、J/recording|无|recordingLifecycleAndOwnership、agentPersistsOnlyApprovedNote*|
|N-05|笔记|文件夹、标签、收藏、置顶、导入导出及 AI 整理|C|逐项操作后刷新|属性和内容一致|未逐项操作；普通对话直接转笔记也未单验|NOT TESTED|P2|F/notes|待验|不能用智能体工具代替普通入口|

## 自动化及通信

|编号|模块|名称|前置|操作|预期|实际|状态|级别|源码|修复|证据|
|---|---|---|---|---|---|---|---|---|---|---|---|
|S-01|定时任务|账号时区与夏令时|H|上海、檀香山同为 12:01；切账号偏好再编辑，纽约切时|本地墙钟不重复偏移|04:01Z 与 22:01Z；旧任务时区不变，跨春秋边界通过|PASS|P1|J/tasks/TaskScheduleCalculator.java、ScheduledTaskService.java|B01|scheduleUsesAccountZone*、T/TaskScheduleCalculatorTest|
|S-02|定时任务|表单等待与预览|C/N|时区读取失败，手填后重试，切换一次性|失败禁止提交，预览本地时刻|檀香山 22:01Z 显示 12:01；原输入保留，单次只请求一次|PASS|P1|F/tasks/components/TaskFormDrawer.vue、frontend/src/shared/utils/businessTime.ts|B01|C、U/business-time、U/image-ui|
|S-03|定时任务|增改删、暂停、周期、手动触发|H|每日/每周、一次性、短月、Cron 和手动重放|按规则执行并记日志|启停、删除、同键运行去重、月末跳月和非法 Cron 通过|PASS|P1|J/tasks|无|beijingSchedulesRaceReplayAndMissedWindows、onceEmptyModelAndDurableRetry、T/TaskScheduleCalculatorTest|
|S-04|定时任务|并发、重启、补偿、通知|H|固定时钟，多实例抢占，重建服务、重放|一次执行一次通知|一条执行记录、一条消息，次日 04:01Z，失败重试不增加逻辑次数|PASS|P0|J/tasks、J/notification|无|beijingSchedulesRaceReplayAndMissedWindows、onceEmptyModelAndDurableRetry，非 OS 冷重启|
|S-05|自动化|AI 复习和周报授权|L|指定库执行，暂停恢复周报、检查授权与邮件|引用存在，授权范围有效|引用原文档，周报授权、拒绝手工篡改及发送确认通过|PASS|P1|J/tasks、J/agent|无|knowledgeScheduledReview*、agentWeeklyGrant*、agentWeeklyMail*|
|S-06|定时任务|模板、跨区月界日历、执行详情及超时|C/H|跨月打开、套模板、触发超时再查日志|时区、月界、状态一致|修改了日历及详情显示，未完整点测混合时区、模板或长超时|NOT TESTED|P1|F/tasks、J/tasks|B01 待验|范围计算源码核对，非浏览器验收|
|Q-01|QQ Bot|绑定、解绑、权限与消息|L|测试网关授权本人，重复事件和解绑后队列重放|只发给授权目标且去重|测试网关及并发去重通过，未知结果不自动重发，无真实投递|PASS|P0|J/bot、J/agent|无|qqBindingEnables*、qqQueueDoesNotResend*、T/bot/BotHistoryIntegrationTest|
|Q-02|QQ Bot|状态、历史、日志|N/H|过期心跳、刷新、筛选分页和清理|不显示伪在线，范围正确|过期状态、清理、回执和重复事件处理通过|PASS|P1|F/bot、J/bot|无|U/qq-bot、T/bot/QqOfficialBotServiceTest、BotHistoryIntegrationTest|
|Q-03|QQ Bot|官方连接、断线重连、收发与 AI 回复|E|授权测试机器人连接并断线再连|真实回执、提醒和回复|无授权目标，未联系真实好友或群|BLOCKED|P1|J/bot|待验|仅本地网关|
|I-01|消息|列表、分类、已读未读、删除和跳转|H/N|筛选、批量、删除并重放，检查目标路由|状态同步且隔离|回滚不发，重复去重，已读/未读切换、删除和导航白名单通过|PASS|P1|J/notification、F/notification|无|notificationInboxAndIsolation、U/notifications|
|I-02|消息|读取过久、SSE 及偏好恢复|CL/CA/N|挂起偏好、断流、重连、保存开关并刷新|超时可重试，旧响应不覆盖|15 个前端用例通过，真实 H2 重开偏好、未读和全部已读一致|PASS|P1|F/notification/stores/notification.store.ts|无|U/notifications、learning-browser.log、attachment-ui.log|
|E-01|邮件|SMTP 发送和已发送记录|L|测试账户审批后投递本地 SMTP|确认前不投递，发送记录匹配|回环收件与已发送记录一致，过期确认不发|PASS|P1|J/mail、J/agent|无|T/LocalSmtp、confirmedAndScopedAutomaticMail*、expiredMailDecision*|
|E-02|邮件|凭据存储、分页和同步失败|N/H|运行加密存储及分页测试、切换文件夹、同步失败|已存邮件不丢，旧结果不覆盖|凭据组件和分页断言通过，3 项前端同步场景通过|PASS|P1|J/mail、F/mail|无|T/mail/MailCredentialCipherTest、MailPaginationTest、U/mail|
|E-03|邮件|IMAP 收件与连接|E|隔离邮箱配置、连接、收件|可回读真实邮件|未配 IMAP 测试端，SMTP 不替代收件|BLOCKED|P1|J/mail|待验|无 IMAP 回执|
|E-04|邮件|附件与全文搜索界面|C|添加附件、按内容搜索、下载核对|命中和字节一致|未执行邮件专项|NOT TESTED|P2|F/mail|待验|聊天文件测试不替代|

**时区规范**：`D/V5__scheduled_tasks.sql` 用 `timezone` + `TIMESTAMP(3)`。本地日期和 HH:mm 在 Java 以任务时区解析，传输使用 `Instant` UTC `Z`，前端仅按任务时区格式化一次。JDBC 默认会话 +08:00 且强制连接会话时区，不能手工再加八小时。未运行 Docker、真实 MySQL 或混合节点回放。学习任务使用 `J/learning` 管理学习目标与反馈；`J/tasks` 是自动调度，运行次数不等于完成学习任务数。

## OCR 复验

|编号|模块|名称|前置|操作|预期|实际|状态|级别|源码|修复|证据|
|---|---|---|---|---|---|---|---|---|---|---|---|
|O-01|OCR|来源和本地引擎|CO/P|比对两目录，启动 CPU 服务，传中英图|通过 Java 真推理|健康自检和实际识别得到“学习笔记”、StudyFlow English|PASS|P0|P/app.py、J/ocr/LocalOcrClient.java|无|CO Real GENERAL；专项报告指纹|
|O-02|OCR|团队批量容量|R|对照两端引擎声明和 UI 限制|保留 20 张|原 20，主 10；配置对照失败，未压测|FAIL|P1|J/ocr/OcrService.java、F/ocr/utils/image.utils.ts|B07 未修|两项目 maxBatchSize|
|O-03|OCR|图片入口和处理|CO|上传、拖放、粘贴事件、旋转缩放、裁剪和分栏|选区与坐标正确|1100×350 裁至 528×297，右栏移除；整图恢复，51% 分栏坐标正确|PASS|P1|F/ocr/components/OcrImageEditor.vue、P/app.py|无|CO:478、524；旋转仅验预览|
|O-04|OCR|手写增强管线|CO/P|印刷图送手写模式，切回通用；受控候选|有框，标记和阈值恢复|手写分支有 English，后处理及切换通过|PASS|P1|P/handwriting.py、P/app.py|无|P/test_handwriting.py、test_inference.py、CO:558|
|O-05|OCR|真实手写质量|E|课堂手稿和人工真值比对|可量化错误率|缺授权手稿和真值|BLOCKED|P1|P/handwriting.py|待验|印刷体不代替|
|O-06|OCR|视觉专项协议和渲染|CO/L|逐模式传图、解析及渲染|不同指令、拒空结构|Markdown 标题、MathML、表格和试题字段通过，仅回环|PASS|P1|J/ocr/OcrRecognition.java、F/ocr/components|无|CO:341 起、T/ocr/OcrServiceTest|
|O-07|OCR|引擎语言和探测|CO/L|本地重检，远程错答/拒图、换语言、模型版本、超时重试|状态按条件隔离，不凭名字通过|本地实际验证；远程五态、英文和方向提示、401 重试、额度和取消通过|PASS|P1|J/ocr、F/ocr/composables/useOcrWorkspace.ts|无|CO:405、617 起，OcrServiceTest|
|O-08|OCR|历史、校对和异常文件|CO|改稿、检索、导出、刷新、删除并查统计；空白/损坏/超限|原稿保留，按文件计数，无假成功|JSON、TXT 和复制参数正确，去重再归零；OCR_NO_TEXT、400、413|PASS|P1|J/ocr/OcrService.java、F/ocr|无|CO:336、524、559、571、604|
|O-09|OCR|归属、幂等和旧记录|H/CO|两账户回读、同键提交、过期清理，H2 执行 V49|隔离、同参不重复、不删有效结果|他人 404，分栏参数冲突拒绝；旧结果保留|PASS|P0|J/ocr、D/V49__ocr_column_split.sql|无|T/ocr/OcrServiceTest 12 项及 OcrSourceOwnershipTest 1 项|
|O-10|OCR|实拍与系统剪贴板|E|手机拍照、EXIF 和系统复制粘贴|实机可用|无设备权限；仅合成浏览器事件|BLOCKED|P1|F/ocr/components/OcrImageEditor.vue|待验|未改系统剪贴板|
|O-11|OCR|公式专项|E|公式图转 LaTeX|结构正确|通用只读出 x + 1 = 42，缺视觉模型|BLOCKED|P1|J/ocr/OcrRecognition.java|待验|CO Real GENERAL Formula|
|O-12|OCR|表格专项|E|网格图恢复行列|单元格正确|本地只得文字，无结构|BLOCKED|P1|J/ocr/OcrRecognition.java|待验|CO Real GENERAL Table|
|O-13|OCR|试题专项|E|选择题转结构|题干与选项分离|通用仅文字，真试题模型未接|BLOCKED|P1|J/ocr/OcrRecognition.java|待验|CO Real GENERAL Question|
|O-14|OCR|文档专项|E|标题和正文恢复 Markdown|阅读层次正确|通用识别 Course Notes 和 StudyFlow 2026，未验层次|BLOCKED|P1|J/ocr/OcrRecognition.java|待验|CO Real GENERAL Document|
|O-15|OCR|笔记、资料、对话及 AI 整理|CO/L|提交识别结果、查来源、打开聊天、逐点十项整理|回读和请求携带原文|保存笔记及来源、知识库 PARSED 有分块、聊天草稿、十种不同指令；未完成真实向量化|PASS|P1|F/ocr/components、J/knowledge、J/notes|无|CO:273–323；内容为替身输出|

## UI、构建及发布检查

|编号|模块|名称|前置|操作|预期|实际|状态|级别|源码|修复|证据|
|---|---|---|---|---|---|---|---|---|---|---|---|
|U-01|外观|五档字体、聊天独立|C|从设置逐项改 12、14、16、18、20，再单改聊天 20|UI 随变量、聊天独立|导航、表格、卡片、笔记、文档分别等于五档，聊天初始 16，单独改 20 后 UI 12 仍保持|PASS|P1|F/settings、frontend/src/shared/styles|无|C 字体矩阵、U/typography|
|U-02|外观|主题、强调、紧凑、侧栏、动画、重置|C|改变开关后重新进入再重置|持久化且基准恢复|深浅模式、内边距、强调色、折叠和过渡改变，重置 14/16|PASS|P2|F/settings|无|C readAppearance|
|U-03|布局|六档真实浏览器尺寸|C|20px 逐页校验路由、内宽高、scrollWidth 和全局缩放|14 页 × 6 无整页横滚|84 组合通过，zoom 1、transform none；异常和 console.error 各 0，仅注入一次 overview 503|PASS|P1|frontend/src/layouts、F 各视图|B08、B09|C Viewport、Browser diagnostics|
|U-04|交互|弹窗、焦点、空状态、加载与重试|CR/C/CO|遮罩、ESC、关闭按钮、未保存确认、慢响应和 503|可恢复，关键操作受保护|录音遮罩与焦点恢复、学习弹窗 ESC、OCR 未保存确认、overview 重试、空任务不显示 0/0|PASS|P1|frontend/src/shared/directives/overlay.ts、F/dashboard|无|CR:93、CO、C Dashboard browser OK|
|U-05|交互|系统跟随、触摸和逐控件复核|E|真机旋转、软键盘、手势、滚动及系统主题切换|控件可点、内容无截断|无真机；未逐项测系统跟随、点击热区、内部表格裁切和所有弹窗|BLOCKED|P1|frontend/src/layouts、F/settings|待验|CDP DOM 点击不代表物理触控|
|B-01|前端|类型与生产构建|N|运行 typecheck、build|退出码 0|vue-tsc 成功，Vite 438 模块，末轮 4.65 秒|PASS|P0|frontend/package.json|无|命令输出、frontend/dist|
|B-02|前端|已配置专项与全量|N|执行三个 npm 专项再运行 node --test|无失败跳过|15/15、17/17、10/10，最终全量 118/118，跳过 0，子集不累加|PASS|P1|U、frontend/package.json|B06、B08|Node spec 汇总|
|B-03|前端|独立 lint、npm test|R|核对 scripts|存在才运行|未定义这两个脚本|NOT APPLICABLE|P2|frontend/package.json|无|scripts|
|B-04|前端|干净安装|E|独立空目录 npm ci 后复建|锁文件可完整还原|已有可用 node_modules，未覆盖重装|NOT TESTED|P1|frontend/package-lock.json|待验|仅当前工作区构建|
|B-05|后端|编译、测试、打包和 verify|H/L|开启三项集成运行 Maven verify|已执行用例无失败并生成 JAR|217 总计，212 通过，0 失败/错误，5 跳过另列；A 为 132/132，JAR 59570795 字节|PASS|P0|backend/pom.xml、T|B01、B02、B04、B05、B10|Surefire XML 汇总，最终 BUILD SUCCESS|
|B-06|算法|依赖、启动、接口和回归|P/CO|pip check、unittest、实际健康检查和识别|依赖一致且推理有效|无冲突；6/6，空图告警符合预期；实际 Java 到 Python 请求通过|PASS|P0|P/requirements.txt、P/app.py|无|test_handwriting、test_inference、CO|
|DB-01|后端|事务、DTO、隔离、分页与临时文件|H|批量失败回滚、重复运行、分页、文件类型和清理|无半成品和误删|H2 事务、用户过滤、并发、附件归属及 OCR 过期清理断言通过|PASS|P0|J/knowledge、J/attachment、J/ocr、J/tasks|无|knowledgeQuotaIsSharedAndBatchRollsBack、attachmentsValidate*、MailPaginationTest、O-09|
|DB-02|数据库|MySQL Flyway 迁移与保留数据|E|新库、偏好、计划、设备、历史升级并 validate|五种路径通过|缺 STUDYFLOW_MYSQL_TEST_URL，5 项全部跳过|BLOCKED|P0|D、T/MySqlMigrationTest.java|待验|Surefire skipped=5；不使用已有库|
|DB-03|数据库|连接池、索引及跨服务一致性|E|生产相似负载、慢查询和断电恢复|无耗尽，索引与业务一致|未配独立 MySQL/Qdrant；未做容量和故障验收|BLOCKED|P1|backend/src/main/resources/application.yml、D|待验|H2 与协议替身不足|
|DB-04|数据库|Redis 联调|R|检查依赖与配置|使用时验收|主项目 Maven 和配置未发现 Redis 接入|NOT APPLICABLE|P2|backend/pom.xml、application.yml|无|依赖及配置检索|
|G-01|Git|忽略和常见敏感格式|R|检查工作区、历史差异、构建 JS/HTML 和测试日志|限定规则无命中|匹配 0，路径筛查只余环境模板；运行目录忽略验证通过|PASS|P0|.gitignore、backend/.gitignore、frontend/.gitignore|B11|发布清单列明规则边界|
|G-02|Git|整仓发布边界|R|核对状态、文件和迁移|可独立检出，无未审数据|43 份迁移未跟踪，23 张证据图未细审，混有其他修改，不可整体提交|FAIL|P0|D、docs/testing/evidence、deploy|待处理|git status、git ls-files，非已泄密结论|
|G-03|发布|依赖安全与完整历史复核|E|受控环境核查依赖公告、全部历史二进制与私密配置|形成可追溯审查记录|未完成依赖安全审计、完整历史和图片人工审阅|NOT TESTED|P1|各依赖清单、Git|待验|pip check 不是漏洞审计|
|G-04|部署|Ubuntu 冷启动|E|容器、中文字体、权重、重启、备份恢复|可重复部署|无目标测试主机/Docker，未部署|BLOCKED|P0|P/Dockerfile、deploy/compose.qdrant.yml|待验|仅 Windows 本地启动|

六种视口是 360×800、390×844、768×1024、1024×768、1366×768、1920×1080；逐个核实浏览器实际 `innerWidth/innerHeight`。覆盖工作台、学习、聊天、知识库、录音、OCR、笔记、Bot、定时、消息、邮件、模型、设置、个人中心。字体五档为独立矩阵，不是 84×5 全排列。CL 的 HTTP≥400、控制台错误、未处理异常均为 0；C 注入 503 后恢复。CA 的 JSDOM 挂载仍有未注册 overlay/dialog-overlay 的 Vue 警告，故弹窗证据取自真实 Chrome 而非该测试。

## 四个比赛场景

|编号|模块|名称|前置|操作|预期|实际|状态|级别|源码|修复|证据|
|---|---|---|---|---|---|---|---|---|---|---|---|
|X-01|知识学习|同一 Java PDF 的协议闭环|L|PDFBox 生成并上传 PDF，索引、问答、选同文档生成计划、确认、完成、查统计|正文和资源 ID 贯通|首次计划仅有元信息；修复后摘要含 default methods，问答引用、任务资源 ID 一致，确认前 0，完成后工作台 1|PASS|P1|J/learning/StudyPlans.java、J/knowledge|B10|javaPdfReferencesSurvivePlanConfirmationAndFeedbackReachesNextDraft；人工选择同一资源，非自动传递上一条 AI 回复|
|X-02|课堂学习|同一录音至复习完成|L|WAV 转写、总结、知识点、提纲、校对、保存笔记、显式关联复习任务并完成|正文、笔记与任务回查一致|笔记含校对后的课堂总结，任务关联同一笔记 ID，今日完成 1|PASS|P1|J/recording、J/notes、J/learning|无|recordingLocalModelProtocolAndRetry；模拟上游，浏览器录制另见 R-02|
|X-03|移动拍照|手机到自测|E|拍照、OCR、整理、保存、练习、用户答题|全链同一材料可追溯|实拍和真 AI 缺失；分段有真实本机推理、替身练习请求与笔记，未证实自动判题/自测回写|BLOCKED|P1|F/ocr、F/learning|待验|O-01、O-10、O-15，非连续实机操作|
|X-04|个性化|授权、目标、建议、任务后反馈传递|L|分别验档案建议，完成 PDF 任务，勾选参考历史再生成|授权后把反馈传入下次计划，未确认不增任务|建议请求有档案与 135 分钟目标；另测未勾选时无 history，勾选后有 17 分钟和 gaps，二次草稿未创建任务|PASS|P1|J/learning/StudyPlans.java、J/workspace/service/DailySuggestionService.java|无|workspaceSuggestion、X-01；两段分别验证，不等于每日建议自动适应|
|X-05|个性化|反馈自动改变后续每日建议|R|核对反馈入库与每日建议上下文|反馈可被下一次建议直接使用|StudyPlans.history 可选读最近 8 项，DailySuggestionService 未直接读取 mastery/difficulty/gaps；不能承诺已闭环|FAIL|P1|J/workspace/service/DailySuggestionService.java|待确认授权范围|learningData、LearningData.context 与 StudyPlans.history 对照|
|X-06|比赛演示|四条全真实演示|E|同一真实账号和环境逐条贯通|无替身，最终结果可复查|缺真实模型、向量服务、设备及独立 MySQL，四条均未取得全真实证据|BLOCKED|P0|F、J、P|待验|X-01 至 X-05 的执行边界|

## 构建与复现

在各模块目录分别运行。Node 22.16.0、JDK 21（目标 17）、Spring Boot 3.3.5、IDEA 自带 Maven、Python 3.13.5。`mvn` 代表本机 Maven 完整路径；这台机器额外使用已有离线 `-o -s target/recording-offline.xml -Dmaven.repo.local=.m2/repository` 和 `-DargLine=-Djdk.net.unixdomain.tmpdir=./target -Dfile.encoding=UTF-8`。不要提交缓存或测试配置。需安装 Chrome；`JAVA_BIN` 可指向 JDK 的 java.exe。

```powershell
# backend
mvn '-Dstudyflow.test.learning-browser=true' '-Drecording.browser=true' '-Dstudyflow.ui.integration=true' verify
# services/ocr-service
.\.venv\Scripts\python.exe -m pip check
.\.venv\Scripts\python.exe -m unittest -v test_handwriting test_inference
# frontend
npm.cmd run typecheck
npm.cmd run build
npm.cmd run test:notifications
npm.cmd run test:profile
npm.cmd run test:location
node --test --test-reporter=spec
node tests/typography-browser.mjs
$env:OCR_PYTHON=(Resolve-Path ..\services\ocr-service\.venv\Scripts\python.exe).Path
node tests/ocr-browser.mjs
```

编译、JUnit、Spring 集成、打包及 Boot 重打包经 `verify` 运行；`backend/target/studyflow-backend-0.0.1-SNAPSHOT.jar` 用于最后的 CO。原始临时证据 `backend/target/surefire-reports/TEST-*.xml`、`learning-browser.log`、`recording-browser.log`、`attachment-ui.log`、`knowledge-eval.json` 会被重跑覆盖，不纳入提交。前端专项分别 15、17、10 项均包含在 Node 118 项中；三项跨端测试属于 Maven 217 项；Python 6 项独立。三个框架合计发现 341 项，336 通过、0 失败、5 跳过；不是业务验收用例分母。

复测链：基线 verify 211/206 通过/5 跳过；新时区和统计断言先失败，修复后通过。中间一轮 215 项的附件测试失败，修复等待条件后 verify 通过。新 PDF 计划测试又两次定位到原文缺失，修复后最终 217 项中 212 通过，5 跳过。前端过程出现过两项组件测试失败和浏览器异常，均保留原因于 B06、B08、B09。最终 typecheck、build、118 项以及新 JAR 的 CO 复测通过。未通过跳过失败用例更改结果。

## 总计与结论

逐行匹配 `^\|[A-Z]+-\d+\|`，按第八列状态计数，编号无重复。PASS 75，FAIL 4，BLOCKED 20，NOT TESTED 9，NOT APPLICABLE 2，共 110。已执行或实际对照 79 项，**执行通过率 75/79 = 94.94%**；不适用之外 **适用项通过率 75/108 = 69.44%**；含全部条目 75/110 = 68.18%。包括明确标注的静态对照和协议用例，不能解释为真实外部服务成功率。未过项 K-06、O-02、G-02、X-05。发布决策以阻塞项而非通过率为准。15 个验收问题逐项答复见 [发布检查表](RELEASE-CHECKLIST.md)。
