# StudyFlow 学习任务与 AI 学习计划

## 使用入口

从「学习空间 → 学习任务」管理今日任务、全部任务、日历和学习计划。可直接新建任务，关联自己的知识库、资料、笔记，开始计时，完成或取消完成，延期并提交学习反馈。关联资料链接打开对应文档。工作台的每日建议可以转换为任务；AI 对话的「添加到学习任务」仅移交文本并打开任务表单，不会自动写入任务。

## 文件清单

| 范围 | 新增或修改的文件 |
| --- | --- |
| 学习任务前端 | `frontend/src/modules/learning/` 下的 `LearningPage.vue`、`LearningDialog.vue`、`TaskFields.vue`、`ResourcePicker.vue`、`PlanFields.vue`、`GenerationFields.vue`、`AssistantDialog.vue`、`api.ts`、`handoff.ts`、`time.ts`、`learning.css` |
| 前端联动 | `frontend/src/router/index.ts`、`frontend/src/layouts/MainLayout.vue`、`frontend/src/modules/dashboard/` 下的 `views/DashboardPage.vue`、`styles/dashboard.css`、`api/workspace.ts`、`composables/useLearningSession.ts`；`frontend/src/modules/profile/components/ProfileStatistics.vue`、`frontend/src/modules/chat/views/ChatPage.vue` |
| 本地代理和浏览器验收 | `frontend/vite.config.ts`、`frontend/tests/typography-browser.mjs` |
| 学习任务后端 | `backend/src/main/java/com/studyflow/learning/` 下的 `PlanDtos.java`、`StudyLearningController.java`、`StudyTasks.java`、`StudyPlans.java`、`StudyRoutines.java` |
| 后端联动 | `backend/src/main/java/com/studyflow/` 下的 `workspace/dto/WorkspaceRequests.java`、`workspace/mapper/WorkspaceReadRepository.java`、`workspace/service/WorkspaceService.java`、`workspace/service/LearningTodos.java`、`workspace/service/LearningSessions.java`、`workspace/service/DailySuggestionService.java`、`tasks/TaskScheduler.java`、`notification/event/NoticeKind.java`、`notification/service/impl/NotificationServiceImpl.java`、`common/security/AiRequestFilter.java` |
| 迁移与后端测试 | `backend/src/main/resources/db/migration/V48__learning_plans.sql`；`backend/src/test/java/com/studyflow/` 下的 `AiChatIntegrationTest.java`、`MySqlMigrationTest.java`、`NoteHistoryChecks.java`（OCR 测试数据修正，不涉及 OCR 生产逻辑） |

## 数据迁移

Flyway `V48__learning_plans.sql` 在现有数据基础上增量升级，不创建第二张学习任务表，也不删除旧记录。

| 表 | 变更 |
| --- | --- |
| `learning_todo` | 新增计划 ID、来源、课程、目标、预计时长、开始时间、手填实际时长、反馈、显式提醒和下次提醒；新增计划外键和用户/计划、用户/状态、提醒扫描索引。保留旧的计划日期、截止时间、状态、完成时间和软删除标记。存量任务默认来源 `MANUAL`、预计 30 分钟，不回填为实际时长。 |
| `learning_interval` | 新增可空 `todo_id` 与用户/任务索引，已有学习时长区间无需回填。 |
| `learning_plan` | 正式计划、所有者、日期范围、每日预算、来源、状态、模型及时间戳。 |
| `learning_generation` | 生成请求 UUID、所有者、模型、来源、状态、待确认草稿、调整目标及确认后的计划 ID。 |
| `learning_todo_resource` | 任务与知识库、文档、笔记的多对多关联。资源的归属在写入时校验。 |
| `learning_routine` | 每个用户的自动规划配置、下次规划/每日提醒时间。无配置时两项均关闭。 |

兼容存量 `OPEN` 状态及旧工作台接口。新的任务列表接收 `PENDING` 作为 `OPEN` 的筛选别名，响应保留 `OPEN`。

## 接口

所有接口使用现有登录令牌和统一响应；权限由服务端按当前登录用户校验，不接受请求体中的所有者。除注明外，以下路径均以 `/api/learning` 为前缀。

| 方法与路径 | 用途 |
| --- | --- |
| `GET /tasks` | 查询任务。支持 `from`、`to`（含端点，ISO 日期）、`keyword`、`status`、`priority`、`origin`、`planId`、`sort`、`limit`、`offset`。列表返回 `items` 和 `total`。 |
| `GET /tasks/today` | 按账户时区查询今日任务，支持关键词、状态、优先级、来源、排序和分页。 |
| `GET /tasks/calendar?from=YYYY-MM-DD`、`GET /tasks/statistics` | 获取日历每日任务数和学习任务统计。 |
| `POST /tasks`、`POST /tasks/batch` | 手动创建；批量请求体为 `{ "tasks": [...] }`，最多 42 项。 |
| `GET/PUT/DELETE /tasks/{id}` | 查详情、编辑、软删除；延期使用 `PUT` 修改 `date`、`deadline` 并相应调整 `remindAt`。 |
| `POST /tasks/{id}/{action}` | `start`、`pause`、`complete`、`reopen`、`cancel`。完成与取消完成可幂等重试。 |
| `PUT /tasks/{id}/feedback` | 保存完成后的掌握程度、难度、手填实际时长、薄弱点和学习心得。 |
| `GET /resources?kind=BASE|DOCUMENT|NOTE` | 查询可关联的资源；可按 `baseId`、`keyword` 筛选。 |
| `GET/POST /plans`、`GET/PUT/DELETE /plans/{id}` | 查询及创建计划；查看、修改或归档（不删除历史任务）。 |
| `POST /plans/{id}/tasks` | 在指定计划中新增关联任务。 |
| `POST /plans/generate` | 以 `{ "requestId": "<UUID>", "input": {...} }` 请求 AI 生成草稿。原计划调整通过 `input.adjustPlanId` 指定。 |
| `GET /plans/generations`、`GET/DELETE /plans/generations/{id}` | 查看最近生成记录、读取草稿、取消生成或丢弃草稿。 |
| `POST /plans/confirm` | 提交 `{ "draftId": "<UUID>", "draft": {...} }`，原子化保存用户确认的计划与任务。 |
| `GET/PUT /routine` | 读取、设置每日或每周自动规划，以及每日任务提醒。 |

复用的既有接口：`GET /api/workspace/overview` 与 `GET /api/workspace/statistics` 返回工作台进度及统计；`POST /api/workspace/daily-suggestion/todos` 将用户选中的每日建议转为正式任务；`POST /api/workspace/sessions` 支持关联 `taskId`，继续沿用会话心跳与结束接口记录实际时长；`GET /api/users/me/statistics` 返回个人中心的累计完成任务数量 `completedTasks`。

## AI 生成与动态调整

1. 输入目标、方向、基础、周期、每日预算、截止日、资料和可选生成模型；也可填写一段自然语言目标。生成周期为 1–14 天，最多 42 项任务，每日最多 3 项。未选模型时使用账户默认文本模型。
2. 服务端通过现有模型服务调用供应商。仅在勾选使用学习档案或历史记录后加载对应数据；档案共享权限仍生效。检索所选知识库、文档的少量相关片段，发送受限的参考内容，不传整个知识库。
3. 服务端解析并校验 JSON，检查任务日期、数量、单日预算、已有任务占用、重复任务和资源归属。生成状态独立记录，支持取消、失败提示和重试；未确认的草稿不参加正式任务统计。
4. 用户可按日预览、编辑、删除草稿任务。确认时再次校验，并在同一事务保存正式计划及任务；同一草稿重复确认不会重复创建。调整已有计划只替换指定周期内尚未开始的未来任务，保留已开始、已完成和历史任务。

## 统计与调度

- 工作台、学习任务页和个人中心共享 `WorkspaceReadRepository` 的任务聚合。今日任务按账户时区的计划日期计算，排除取消及软删除；无任务时按 0 显示，失败单独显示重试。完成率是四舍五入后的整数百分比。学习任务接口分别返回待开始和进行中，工作台进度中的待完成包含二者。
- 个人中心使用全部日期的有效 `COMPLETED` 任务数量，点击跳转至已完成筛选。重复完成、取消完成、删除或延期后重新查询聚合，不维护冗余计数。
- 工作台时长来自实际学习区间，与任务完成率独立。预计时长和手填的任务反馈不会增加工作台时长。任务详情有手填实际时长时优先显示该值，否则显示关联计时区间。
- 系统调度器处理显式提醒、到期前提醒、逾期提醒、每日摘要及周期草稿，通过消息中心发送。周计划在账户当地时间周一触发。提醒不改变任务完成状态；删除、取消或完成任务会取消尚未触发的提醒。周期生成使用确定性的请求 ID，提醒使用事件去重键。

## 验收与部署

- 前端验收：类型检查、生产构建和 105 项 Node 测试通过。Chrome 夹具测试通过，覆盖工作台加载、失败重试、任务进度与时长独立显示、全局字号及不同视口、个人中心完成筛选和学习任务操作。
- 后端验收：启用学习任务浏览器联调的 `mvn package` 成功。203 项用例中 196 项通过、7 项跳过（5 项 MySQL 迁移测试与 2 项未启用的浏览器测试），无失败或错误。
- 端到端验收：Chrome 经 Vite 访问 Spring HTTP 和隔离 H2，创建 5 项任务后进度为 `0/5`，完成 2 项后为 `2/5`（`40%`），个人中心显示累计完成 2 项并可进入已完成列表。AI 草稿确认前不写入正式任务；编辑并确认后新增 1 项 AI 来源任务，刷新工作台仍显示 `2/6`。后端集成测试另验证了跨日统计、用户隔离、完成/取消完成幂等、软删除、非法模型响应不入库及提醒去重。
- 尚未验收：真实 MySQL 上的 Flyway 升级与旧数据保留、真实模型供应商及实际知识库检索。隔离联调未连接这些服务。

### 重跑与部署

- 前端：`npm run typecheck`、`npm run build`、`node --test`；安装 Chrome 后运行 `node tests/typography-browser.mjs` 测试界面、字号及不同视口，可通过 `CHROME_BIN` 指定浏览器。
- 后端：在 `backend` 运行 `mvn package`。真实浏览器联调命令为 `mvn '-Dtest=AiChatIntegrationTest#studyBrowserAgainstIsolatedBackend' '-Dstudyflow.test.learning-browser=true' test`（需本机可运行 Node、Chrome，允许使用回环端口）。该用例使用真实 Vue 与 Spring HTTP 接口、隔离 H2 和本地模型协议夹具，不连接生产库、外部模型或向量服务。
- MySQL：在专用测试实例配置 `STUDYFLOW_MYSQL_TEST_URL`、`STUDYFLOW_MYSQL_TEST_USERNAME` 和 `STUDYFLOW_MYSQL_TEST_PASSWORD`，运行 `mvn -Dtest=MySqlMigrationTest test`。测试账号需要创建和删除临时数据库的权限，不要使用生产实例。生产部署前应在预发布库执行 Flyway 升级并核对旧任务、时长及统计，不手工修改 Flyway 历史。
- 真实环境还需配置现有模型供应商/New API 及文本模型，并按所用知识库策略配置检索。跨域部署设置精确的 `FRONTEND_URL`；同源代理应保留前端 Host 或使后端接受明确配置的前端来源。
- 已知边界：当前周期调度在模型调用前锁定并推进下一次执行，进程此时中断可能漏掉本次草稿，不自动补偿；修改账户时区后请重新保存周期配置。生成记录保存状态和草稿，不保留用于完整重放的原始请求；重新生成历史草稿需重新核对参数。
