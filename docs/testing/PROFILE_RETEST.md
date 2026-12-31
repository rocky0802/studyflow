# StudyFlow 个人中心与关联功能复测 · 2026-12-28

本轮是[首次验收](TEST_SUMMARY.md)后针对第 2 至 5 项的修复与回归。**本地回归通过，隔离 MySQL、真实第三方收发和部署环境稳定性尚未验收。** 下列数字是自动化测试用例数，不是功能数，不并入原 273 项清单，也不据此重算接入率、通过率或问题等级数量。

## 执行记录

| 环境与执行方式 | 实际结果 | 证据范围 |
|---|---|---|
| Windows，`frontend` 下 `node --test` | 104 通过，0 失败，0 跳过 | 包含个人中心 17 项、消息中心 13 项；单独复跑不重复累加 |
| `npm run typecheck`、`npm run build` | 均通过 | 类型检查与生产构建，不代表浏览器交互验收 |
| `backend` 下 Maven 离线 `test`，首次新 JVM | 182 项，177 通过、5 跳过、0 失败或错误 | 4 项 MySQL 和 1 项可选 UI 集成未执行 |
| 再次新 JVM，启用 `-Dstudyflow.ui.integration=true` | 182 项，178 通过、4 跳过、0 失败或错误 | `target/surefire-reports/TEST-*.xml` 中跳过项全部属于 `MySqlMigrationTest` |

后端使用 H2、Spring 测试上下文和本机夹具。`vueComposerUploadsAndReloadsThroughTomcat` 通过 Node/JSDOM 运行 Vue，连接本机 Tomcat，验证上传及重载；模型由本机模拟。账户恢复使用测试邮件发送器。本轮未新增真实浏览器截图，未向外部账号发送消息，未操作生产数据库。

## 问题复测

编号对应[原问题报告](BUG_REPORT.md)。后端未另注时，用例均位于 [AiChatIntegrationTest](../../backend/src/test/java/com/studyflow/AiChatIntegrationTest.java)。

| 编号 | 操作与实际结果 | 验收边界 |
|---|---|---|
| B02、H01 | `profileStatisticsAndExportMatchActiveRecords` 设置当前账号有效、软删及其他账号记录。`GET /api/users/me/data/statistics` 中任务、笔记各 1；下载 JSON 核对任务、笔记正文及知识文档来源，其他账号请求该下载地址返回 404。 | 统计和导出均排除软删任务、笔记。OCR 只统计来源为 OCR 的知识文档，不代表完成识别。原轮 H01 验证单类笔记 JSON；本轮验证三类组合，不是完整备份或所有截断边界测试。 |
| B03 | `noteHistoryAndSoftDelete` 调用 [NoteHistoryChecks](../../backend/src/test/java/com/studyflow/NoteHistoryChecks.java)：编辑到 v2，旧版本写入抛出 409，短间隔保留一份快照。将测试快照时间前移 6 分钟后再编辑产生 UPDATE，恢复初稿得到 v4 和 RESTORE。最近列表、回收站、统计和还原断言通过。 | 5 分钟快照与 7 天最近查询改用 `TIMESTAMPADD`。实测为 H2 服务层，不是 MySQL 或浏览器 PATCH 复测。 |
| B04 | 登录页可申请、重发并确认验证码。`profileRecovery*` 验证未知或未验证地址不发信；申请返回 202，错码、过期和重用返回 400，连续 5 次错误使验证码失效。成功返回 204，原会话全部失效，旧密码不能登录，新密码可登录。 | 仅已验证邮箱可恢复；202 表示受理，不表示送达。未配置邮件服务时返回 503。“记住邮箱”不延长会话。 |
| B05、B06 | `profileCleanupSkipsBusyAndOtherAccounts` 验证缺确认拒绝、删除当前账号空闲对话 1 条、跳过生成中 1 条、他人数据保留。`profileDeletionRequiresCurrentConfirmationAndRollsBackConflicts` 验证过期、跨会话、任务或机器人冲突和成功后撤销会话。前端测试覆盖本机录音按账号、确认范围清理。 | 注销为 `DELETION_PENDING`，保留学习数据，不是物理删除。对话每次最多 100 条。录音在本机 IndexedDB，无独立云端录音服务；笔记、OCR 文档走各自管理入口。 |
| B07 | `chatPreferencesReachProvider` 先写入 `/api/settings/chat`，再检查真实业务代码发给本机 HTTP 夹具的请求和 `chat_conversations.title`。关闭自动标题和流式、选择 recent 时保留“新对话”，上游非流式、消息 10 条；切换 balanced 并开启流式后消息 14 条，另建对话验证自动标题。系统提示词、`temperature=0.2`、`top_p=0.7`、`max_tokens=237` 均匹配。 | 已验证普通文本对话，不仅是设置回读。关闭上游流式时前端仍通过 SSE 收完整结果。未对 full、smart 做同样对照，未验证外部模型、图片和 Agent。公式开关另由 `typography.test.mjs` 覆盖。 |
| B09、B11 | 设置可进入设备管理、改密、验证邮箱、导出对话或笔记、清理区。`profile.test.mjs` 验证链接只预选或定位，不触发写入。补充隐私说明、前端直接运行依赖许可和更新记录。 | 入口和说明已实现；未逐项做真实浏览器点击验收。JSON 有数量、大小、正文及 24 小时下载期限限制，详见[使用说明](../../frontend/docs/profile-module.md)。 |
| B10 | `workspaceSuggestion` 模拟上游 503，手动再生成按现有契约返回 502 和 `UPSTREAM_HTTP_503`，保留旧建议；`workspaceSuggestionAutomaticFallback` 确认自动路径确实请求上游并降级为 `RULE`。 | 两条路径分别断言，未将手动失败改为成功。 |
| B12 | `profile.test.mjs` 按名称核对累计时长、今日时长、对话、笔记、已完成任务五项及缺失数据占位。 | 修正旧的四项断言，不把缺失值显示成真实的零。 |

原 P1 **B01 独立 OCR 识别链**仍未接入；B08 服务端邮件草稿与单封删除也未补齐。原报告未观察到 P0，本轮不作新的全系统安全结论。

## 时间与稳定性

| 场景 | 已执行 | 不覆盖 |
|---|---|---|
| 跨日 | `LearningCalendarTest` 用固定时间跨上海时区年末午夜，前一天 11 秒、后一天 7 秒分别计入。 | 持续跨真实午夜运行、外部任务实际投递。 |
| 并发与回放 | `beijingSchedulesRaceReplayAndMissedWindows` 在同一 JVM 内交替调用两个调度服务实例，共 24 次并发调度；重建服务并回放同一触发点，执行与通知各 1 次。 | 两个独立进程共享 MySQL 时的锁竞争、异常退出与接管。 |
| 冷启动 | 两次全新测试 JVM 均启动成功，第二次包含 Vue 与 Tomcat 回环集成。 | 生产配置启动时间、持久库迁移、重启后真实积压任务恢复。 |
| 断线重连与短时稳定性 | [通知回归](../../frontend/tests/notifications.test.mjs) 模拟 6 次 429，按 1、2、4、8、16、30 秒退避，反复 40 次连接后断流。验证心跳延后 55 秒空闲截止时间、卡住后仅替换一次连接、恢复后停止备用轮询、重连同步未读、401 或登出停止。 | 虚拟时钟和模拟事件流不等于真实网络中断、长时间压力或资源泄漏验证。 |

## 受阻项与续测

1. **隔离 MySQL**：未配置 `STUDYFLOW_MYSQL_TEST_URL`，本机无可用 MySQL 服务或 Docker，尝试获取独立安装包超时。仅在获授权的隔离实例注入该 JDBC 地址及 `STUDYFLOW_MYSQL_TEST_USERNAME`、`STUDYFLOW_MYSQL_TEST_PASSWORD`，账号需能创建和删除测试库。在 `backend` 执行 `mvn -Dtest=MySqlMigrationTest test`，确认 **4 项执行且无跳过**。每项创建和清理独立 `studyflow_migration_test_<UUID>` 库。[迁移用例](../../backend/src/test/java/com/studyflow/MySqlMigrationTest.java) 包含全量迁移、Flyway 校验、重复迁移零新增、旧版升级和同一套笔记历史断言。
2. **外部联调**：尚无明确授权的模型、向量与搜索服务、QQ 沙箱收件对象、测试邮箱与调用额度。配置后使用带测试标识的内容，核对请求参数、服务回执、落库、接收端和去重；邮箱需核对验证码实际送达及重置后的登录。不要在报告或聊天中写入凭据、验证码或真实收件人。
3. **部署验证**：隔离环境启动两个独立进程共享测试库，核对冷启动、跨日和进程重启前后同一任务仅执行与通知一次；再做真实断网恢复及持续运行，记录连接数、线程数、内存趋势、消息漏收或重复和恢复耗时。未执行前维持未验收状态。
