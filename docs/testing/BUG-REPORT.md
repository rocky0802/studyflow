# StudyFlow 缺陷与复测记录

2026-12-31，`feature/ocr-integration` 工作区。编号关联 [验收用例](FULL-TEST-REPORT.md)。优先级按影响而不是修复难度评定。以下“首次”保留修复前现象，不重复计入最终用例数。没有证据将本次发现定为 P0；未覆盖范围不能据此排除 P0。

|编号 / 级别|复现与预期|根因及改动|证据 / 当前边界|
|---|---|---|---|
|B01 P1 定时任务|账号 Pacific/Honolulu，固定 2026-12-31 04:00Z，新建每日 12:01；首次 FAIL 得到 04:01Z，正确为 22:01Z|计算器和服务覆盖为上海时区，前端预览、下次执行、周报和执行详情也固定北京时间。新任务读账号设置，编辑保留任务原时区，时区加载失败锁定保存并可重试；日历按事件当地日期归组，放宽月界查询，日志返回任务时区。按本地日期逐日构造执行点，防止夏令时跳变延续到次日|S-01、S-02；`scheduleUsesAccountZoneForNewTasksAndPreservesSavedZone`、`springGapDoesNotShiftTheFollowingDayAndAutumnOverlapDoesNotRepeat`、`business-time.test.mjs`、`image-ui.test.mjs`。没有批量改写历史数据。未在 MySQL 或容器重放历史截图，不能断言原 20:01 现象只有一个原因|
|B02 P1 工作台周完成口径|本周排一项，今天仅补做上周一项。首次 FAIL：`weekScheduledCompleted` 缺失，卡片把实际完成与计划数并列，可能看似 1/1，完成率却为 0%|原计算已区分完成时间与计划日期，接口漏掉计划内分子。增加字段，显示实际完成 1、计划 0/1、0%，保留旧字段，旧服务缺字段时不伪造分子|D-02；`dashboardSeparatesCatchUpFromThisWeeksPlan`；浏览器另用实际 3、计划 2/5 检查显示。非用户历史数据核账|
|B03 P2 趋势图边界|空序列或一个点不足以插值|`WorkspaceTrend.vue` 空/单点不画折线，单点居中，避免无效 SVG 路径|D-04；空数据浏览器覆盖；单点独立像素比对未做|
|B04 P1 知识库全文范围|`RetrievalServiceImpl.prepare` 仅拼接命中且预算内的片段，不能代表整篇 PDF|`KnowledgePrompt.SYSTEM` 补充检索范围、遗漏及不得声称全文的指令；集成测试检查实际发出的 system 消息。不是全文处理算法|K-05、K-06；提示层处理，端到端全文摘要仍缺失。需另定覆盖策略、费用和大文件限制|
|B05 P2 附件联调竞态|一轮 verify 215 项中 1 失败，`vueComposerUploadsAndReloadsThroughTomcat` 的 `attachment-ui.log` 指向导入两份文档后的终态断言|`KnowledgeWorker` 在 CHUNKING 即置 parsed，分块提交和通知在后续事务。原轮询条件提前放行是可见竞态，首次日志未记录具体中间态。改为等两份进入终态，仍要求两份 PARSED、分块非空、统计为 2 和一条通知；失败打印状态和块数，不打印正文|K-01；没有跳过、加长等待或伪造状态，后两轮全量通过|
|B06 P2 测试维护|前端首轮两项 FAIL：新增标签被计成第二个时间，新增重试测试引用了别处的局部 until|预览标题使用纯文本；组件测试独立有界等待。保留预览次数、时间、禁用和编辑值断言|S-02；修正后 Node 117/117，含新增笔记防抖、在途修改、失败保护及重试|
|B07 P1 OCR 严格等价|同一批 11 至 20 张在两项目上限不同|原服务声明 20，主项目服务和页面上限 10。不是算法缺失。未经产品和资源评估不提高上限|O-02；未修，需确认按 10 张发布或补容量与压力测试|
|B08 P1 附件配置异常|样式夹具返回空数组时，7 次 `KnowledgeImport.vue` 未捕获异常|导入面板直接访问 `extensions.map`；校验扩展名列表、容量与数量后才启用，异常提示重载。补合法夹具和专门的缺字段测试|K-10、U-03；最终 Node 118/118，浏览器异常 0。未证明真实后端会返回空数组|
|B09 P2 浏览器测试与站点图标|初次加强检测发现 26 条“通知设置数据不完整”和 favicon 404|原样式测试未提供通知偏好，修正夹具而非关闭校验；复用已有品牌图形作为 SVG 站点图标|U-03；C 仅剩有意注入的一次 503，CL 无 HTTP 错误，二者 console.error 均为 0|
|B10 P1 Java PDF 转计划丢正文|两轮定向测试 FAIL；问答有正文，但计划请求仅含 PDF 页数、作者与标题|`StudyPlans.references` 的 putIfAbsent 只留首个命中。已有同文档页正文时排除独立元信息，按文档/库分摊原 360/600 字符预算|X-01；最终 `javaPdfReferencesSurvivePlanConfirmationAndFeedbackReachesNextDraft` 验证正文、资源、确认、完成、反馈。仍是 Top K 摘录，不等于解决 B04|
|B11 P1 运行数据提交边界|根目录启动的 data、Qdrant 默认存储和命名环境文件未全部排除|`.gitignore` 补根 data、上传目录、本地库、部署文件和模型目录。未删除文件，不改变已跟踪对象|G-01、G-02；仍需人工筛选历史和截图|
|B12 P1 反馈与每日建议|完成后填反馈，核对自动建议取数|`StudyPlans.history` 在用户勾选后会读反馈，`DailySuggestionService.learningData` 未直接取掌握度、难点和反馈正文。不能默认扩大用户对外发送数据的授权|X-04、X-05；下一次计划请求通过，自动每日建议缺口待确认授权与产品规则|

最终回归：B01、B02、B05、B06、B08、B09、B10 对应断言通过，B03 单点视觉未专测，B11 仅忽略规则通过。B04、B07、B12 和 G-02 未关闭。另有 CA 测试挂载未注册 Vue overlay 指令的警告，不影响本轮真实 Chrome 的弹窗断言，但不将 CA 当作完整浏览器证据。

本轮没有修改团队原目录、数据库结构、模型安全白名单或生产配置。真实外部服务不可用归 BLOCKED，不凭环境缺失判产品缺陷。详见 [发布检查表](RELEASE-CHECKLIST.md)。
