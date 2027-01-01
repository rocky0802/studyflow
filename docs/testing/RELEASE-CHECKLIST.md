# StudyFlow 发布检查表

> 本文为 2026-12-31 的历史验收记录，不代表后续整理状态。目录及部署文档整理的最新检查见 [发布整理报告](RELEASE-PREPARATION.md)；未在新报告复测的历史限制仍需独立验收。

2026-12-31，`feature/ocr-integration`，当前工作区，**发布门槛未通过**。依据：[全项目 110 个场景](FULL-TEST-REPORT.md)、[缺陷和复测](BUG-REPORT.md)、[OCR 复验](OCR-INTEGRATION-REPORT.md)。状态与总报告的唯一编号对应，不另计数。

## 15 项答复

|问题|判断和证据|
|---|---|
|1. 整个项目能否运行？|隔离环境可以启动 Vue、Spring、H2 和本机 FastAPI OCR；未验证原部署配置或完整生产栈。B-01、B-05、B-06。|
|2. 所有已实现功能都做了真实测试吗？|否。20 组阻塞、9 组未执行，且若干通过项限于本机协议或源码对照。|
|3. 存在哪些 Bug？|本轮发现跨区调度、周计划口径、趋势边界、知识导入缺字段、PDF 转计划丢正文、站点图标和测试竞态。未过需求见第 5 项。|
|4. 哪些已修复？|上述调度和统计已修；增加导入保护，修正多片段摘录、图标和测试；通过证据及局部未测见 B01 至 B11。|
|5. 尚未实现什么？|未发现完整长文分层摘要、反馈直接驱动每日建议的链路。原本机 OCR 没有四种专项结构识别；主项目远程适配存在但未真测。未确认独立答题评分回写，不将其当成已实现。|
|6. 哪些受环境阻塞？|MySQL、真实 Qdrant、外部大模型/搜索/向量/ASR/视觉、地图、邮件接收、官方 QQ、授权手稿、实机触控和 Ubuntu 容器。详见 BLOCKED 行。|
|7. 团队 OCR 是否完整迁移？|算法和本机识别链已接通；不满足严格等价。原 20 张现 10 张，临时存储和旧接口按主项目设计替换。O-01、O-02。|
|8. 前后端与数据库联调了吗？|Chrome、JSDOM 到 Tomcat 和 H2 已实测。真实 MySQL 的新库及四条升级路径全部跳过，不能签署数据库上线。|
|9. 任务和统计准确吗？|已测今日分母、撤销删除、跨周补做、重复计时与个人中心一致。没有原截图账号明细，不能替用户历史数字背书。D-01 至 D-09。|
|10. 移动端可用吗？|六种视口 84 组合通过整页横滚检查，部分移动弹窗、预览、录音回放通过；未确认物理设备和全控件触摸。|
|11. 四个 AI 学习闭环形成了吗？|未全部形成。Java PDF 和课堂链通过本机协议验收；拍照自测未贯通；勾选历史后计划能读反馈，不等于每日建议自动调整。X-01 至 X-06。|
|12. 可否提交 GitHub？|当前不能整仓提交。仅在筛选源码、确认授权、排除数据并在干净检出复验后，由用户决定是否提交独立分支。未暂存、提交或推送。|
|13. 可否合并主分支？|否。G-02、DB-02 和真实依赖验收未完成，产品范围差异未确认。|
|14. 可否部署 Ubuntu？|不批准正式部署。缺独立 Ubuntu 冷启动、依赖安装、中文字体、模型预热、数据库迁移、TLS、备份恢复和回滚验证。|
|15. 是否达到比赛演示版本要求？|未达到四场景全真实演示门槛。可排练本机 OCR、笔记、计时、统计和任务；不得将协议夹具或普通字符提取作为真实 AI 六模式演示。|

## 提交检查

|项目|状态|核验范围或放行条件|
|---|---|---|
|G-01 Git 基线|PASS|`git diff --cached --stat` 无输出，`git diff --check` 通过。原工作区大量未提交修改；最后 `git status --short` 分组 206 M、1 D、206 ??，目录折叠，非本轮修改数。未操作主分支或重写历史。|
|G-01 路径及忽略|PASS|`git ls-files -co --exclude-standard` 路径筛查仅见前后端 `.env.example`；未见实际 .env、node_modules、dist、target、.venv、上传目录、本地数据库、日志和常见权重扩展，gitlink 为 0。`git check-ignore -v` 验证根 data、backend/uploads、deploy/storage、deploy/qdrant.env 和模型目录等。忽略规则不移除已跟踪文件。|
|G-01 有限敏感信息筛查|PASS|工作区文本 `git grep --untracked -IlE`、本地可达历史 `git log --all -G` 的改动文本、最终 dist JS/HTML 和 target 日志常见 sk 类密钥、GitHub Token、JWT、私钥头匹配数均为 0。只记录数量。配置敏感字段由环境注入，运行与启动日志回归通过。不保证任意格式的数据库/邮件密码、QQ Token、JWT 签名密钥或所有二进制内容均安全。|
|G-02 提交范围|FAIL|`git status --short --untracked-files=all` 显示 43 份迁移脚本 V7 至 V49 尚未跟踪，另有多个业务目录。只提交 tracked diff 会漏源码。`docs/testing/evidence` 23 张图片需隐私审阅；`deploy` 的两份历史提醒 SQL 不属本轮。已有 `frontend/.font-staging/*.tgz` 和其他二进制须核对来源、必要性和授权；不能整体 add。|
|G-03 依赖及人工复核|NOT TESTED|无本轮新增依赖，沿用 pom、package-lock、requirements。缺离线依赖安全报告、干净安装和完整历史/截图复核。若发现真实泄露，先撤销或轮换、复核日志和使用范围，再按团队审批处理历史，不在报告里写出原值。|
|DB-02 迁移|BLOCKED|仅为专用临时测试实例提供 `STUDYFLOW_MYSQL_TEST_URL`；该测试会创建和移除独立测试库，不得指向业务库。需验证新库、旧 ID/外键、偏好、计划/区间及设备会话，核对迁移前后行数、时区并验证备份恢复。|
|G-04 启动材料|BLOCKED|该轮仅核对前后端 `.env.example`、`deploy/qdrant.env.example`、`deploy/compose.qdrant.yml`、`services/ocr-service/Dockerfile`（按现路径列出），未启动容器。该轮的组合文件仅部署 Qdrant。|
|X-06 真实外部依赖|BLOCKED|先给专用低额度渠道、真 Qdrant、测试机器人和测试邮箱，限定成本和允许的收件方；用获准样本及真机重放四条链。未向真实外部联系人发送消息。|

## 本轮文件

相对于本次全项目验收开始时，不是相对于 HEAD。原本未跟踪但本轮编辑的文件归为修改；不含缓存、日志、JAR、dist 及之前 OCR 专项的既有修改。`J` = `backend/src/main/java/com/studyflow`，`T` = `backend/src/test/java/com/studyflow`，`F` = `frontend/src/modules`。

|类型|文件|
|---|---|
|新增报告|`docs/testing/FULL-TEST-REPORT.md`、`docs/testing/BUG-REPORT.md`、`docs/testing/OCR-INTEGRATION-REPORT.md`、`docs/testing/RELEASE-CHECKLIST.md`|
|新增静态资源|`frontend/public/studyflow.svg`，图形沿用现有 `SystemLogo.vue`|
|修改说明及提交边界|`README.md`、`.gitignore`|
|修改后端|`J/tasks/ScheduledTaskService.java`、`J/tasks/TaskScheduleCalculator.java`、`J/workspace/service/WorkspaceService.java`、`J/workspace/vo/WorkspaceViews.java`、`J/knowledge/rag/KnowledgePrompt.java`、`J/learning/StudyPlans.java`|
|修改前端工作台与导入|`frontend/index.html`、`frontend/src/shared/utils/businessTime.ts`、`F/dashboard/api/workspace.ts`、`F/dashboard/components/WorkspaceTrend.vue`、`F/dashboard/views/DashboardPage.vue`、`F/knowledge/components/KnowledgeImport.vue`|
|修改前端定时任务|`F/tasks/views/ScheduledTasksView.vue`、`F/tasks/components/TaskFormDrawer.vue`、`F/tasks/components/TaskCalendar.vue`、`F/tasks/components/ExecutionDetailDrawer.vue`、`F/tasks/types/tasks.ts`|
|修改测试|`T/AiChatIntegrationTest.java`、`T/TaskScheduleCalculatorTest.java`、`frontend/tests/business-time.test.mjs`、`frontend/tests/image-ui.test.mjs`、`frontend/tests/typography-browser.mjs`|
|删除|无。既有 `frontend/src/modules/notification/mocks/notification.mock.ts` 删除不属于本轮。未修改队友源目录、迁移 SQL、数据库结构或真实用户数据。|

本地验收止于此，等待用户确认后再考虑提交或推送。
