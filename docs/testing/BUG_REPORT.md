# StudyFlow 问题报告 · 2026-12-28

> 下文记录首次复现时的状态。后续修复、复测证据和未验收范围见[个人中心与关联功能复测](PROFILE_RETEST.md)。

本轮先登记问题，不改业务代码。证据见[实测记录](E2E_TEST_REPORT.md)。严重性以所述范围为准：独立契约缺口、测试环境兼容问题、产品功能失败和回归断言差异分开记录。P0 未观察到，不代表完成安全验证。

## B01 · P1 · OCR 识别链未接入

- **复现与结果**：进入 OCR，选用已知内容 `SF 64291` 的测试图。页面能选图，显示待接入；`GET /api/ocr/capabilities` 与 `GET /api/ocr/engines` 都返回 404，无服务端识别结果。见 E08。
- **根因与位置**：`frontend/src/modules/ocr/api/ocr.api.ts` 定义客户端路径，`composables/useOcrWorkspace.ts:45`、`:83` 有未接入处理，未找到对应独立控制器或 OCR 记录表。`backend/src/main/java/com/studyflow/user/UserProfileService.java:104` 附近的个人数据统计返回占位值，而非 OCR 计数。
- **建议**：识别服务未启用前明确禁用识别入口；上线前验证能力探测、真实识别文本、历史回读和删除，不以选图成功作为验收。

## B02 · P2 · 删除定时任务后个人统计仍计入

- **复现与结果**：新账号创建两项定时任务后删除；`GET /api/tasks` 总数 0，`GET /api/users/me/data/statistics` 的 `tasks` 仍为 2。`studyflow_scheduled_tasks` 两行 `deleted_at` 均非空。见 E11。
- **根因与位置**：`backend/src/main/java/com/studyflow/user/UserProfileService.java:108` 的 `dataCounts()` 未对该计数应用 `deleted_at IS NULL`。
- **建议**：统计复用任务列表的有效记录条件，新增创建、软删、重登后的一致性断言。本问题是统计错误，未观察到两次实际执行同一实例。

## B03 · P2 · H2 中编辑笔记返回数据库错误

- **复现与结果**：创建 `SF-Note`，按版本调用 `PATCH /api/notes/{id}`；返回 500 `DATABASE_ERROR`，回读仍是旧正文。日志报 SQLState `42001`。见 E05。
- **根因与位置**：`backend/src/main/java/com/studyflow/notes/NotesService.java:521` 的 `saveVersionIfDue()` 在写 `studyflow_note_versions` 前使用 `CURRENT_TIMESTAMP(3)-INTERVAL 5 MINUTE`，本轮 H2 MySQL 模式不能解析；涉及 `studyflow_notes` 更新事务。
- **建议**：先在隔离 MySQL 全量迁移后复测编辑及版本历史；若保留 H2 回归环境，将时间下限绑定为参数或隔离方言。未证实 MySQL 上有同样问题。

## B04 · P2 · 密码恢复无流程，登录持久化语义有限

- **复现与结果**：登录页的忘记密码入口没有动作；记住选项只写入邮箱，不是长期会话承诺。本轮刷新仍登录，但没有验证过期续期。
- **根因与位置**：`frontend/src/modules/auth/components/LoginForm.vue:41`、`:42`；`AuthController` 提供 `/api/auth/register`、`/login`、`/logout`，未找到独立重置或续期接口。已有会话存于 `studyflow_user_sessions`，未观察到恢复流程新增数据。
- **建议**：明确记住邮箱的文案和会话寿命；若产品承诺找回密码或续期，定义其流程与测试，未提供时不要显示不可用入口。

## B05 · P2 · 个人历史数据清理和自助注销不完整

- **复现与结果**：隔离测试账号执行 `POST /api/users/me/data/delete`，`{ "type": "ocr", "scope": "all" }` 返回 501 `DATA_KIND_UNAVAILABLE`；自助注销路径 `/api/users/me/deletion/request` 仍为 501 源码占位，不把未实跑路径当作动态失败。
- **根因与位置**：`backend/src/main/java/com/studyflow/user/UserDataService.java:139` 附近只有会话清理实现，关联 `chat_conversations`；未找到对应 OCR 表或账户删除业务链，涉及 `studyflow_users` 的注销持久化未实现。
- **建议**：前后端明确支持的数据类型；为实际支持的类型分别测试影响范围和删除后的统计。未实现的清理或注销入口明确标示。

## B06 · P2 · 独立录音服务契约未落实

- **复现与结果**：正常登录访问录音页，探测 `GET /api/recordings` 和 `GET /api/recordings/capabilities`，均 404。见 E08。没有录制真实音频，不作为录音失败证据。
- **根因与位置**：`frontend/src/modules/recording/api/recording.api.ts` 有独立接口约定，但无对应控制器或录音表；实际本机功能走 IndexedDB。`components/RecordingTranscription.vue:47` 另走 `/api/chat/attachments/{id}/transcribe`，对应聊天附件链，不等同于独立录音服务；该 ASR 未联调。
- **建议**：明确只承诺本机录音还是还需云端管理。前者清理未消费的契约并标明存储范围，后者补持久化、前端接入和端到端验证。

## B07 · P2 · 对话偏好落库但缺少消费链

- **复现与结果**：`PUT /api/settings/chat` 修改 `autoTitle=false`、`contextStrategy=recent`；重登 GET 和 `studyflow_user_preferences` 一致。无合规模型配置，未执行关闭后生成新对话标题、历史窗口对照或流式开关对照。见 E02。
- **根因与位置**：`frontend/src/modules/settings/views/SettingsView.vue:255`、`:256`、`:272`；`backend/src/main/java/com/studyflow/chat/service/ChatPreferences.java:25` 至 `:43`。当前对话路径仍使用首条消息截断作为标题、固定最多 12 轮和默认 SSE，代码未见对应开关或策略进入实际业务路径。
- **建议**：为三项设置定义可见效果、将其接入实际生成路径；用同账号两组请求对照标题、上下文和响应模式。不要仅以 PUT/GET 一致验收业务效果。

## B08 · P2 · 邮件草稿与单封删除未接

- **复现与结果**：打开邮件并比对 UI 能力和 `MailController`，未找到服务端草稿写入或单封删除路径。未配置邮箱，无发送、草稿落库或删除实测。见 E09。
- **根因与位置**：`frontend/src/modules/mail/` 与 `backend/src/main/java/com/studyflow/mail/` 的 `MailController.java` 当前覆盖账号、同步、发送、读取和标记；账号删除不能代替删信。`studyflow_mail_messages` 没有通过这些入口执行对应动作。
- **建议**：明确草稿是否仅在客户端，补服务端草稿与删信契约或收窄入口文案；通过授权邮箱验证本地和远端状态。

## B09 · P2 · 设置页未调用已有个人与笔记能力

- **复现与结果**：系统设置显示设备管理和改密尚未接入，聊天历史、笔记导出也提示不支持。个人中心相关 API 实测能列出会话、改密后用新密码登录；笔记单篇 Markdown 下载实测包含正文；新版个人数据 JSON 笔记导出也单独实测通过。见 E01、E05、E06。
- **根因与位置**：`frontend/src/modules/settings/views/SettingsView.vue:288`、`:289`、`:303`、`:304` 为禁用或静态文案，未连接 `UserProfileController` 的 `/api/users/me/sessions`、`/password/change`，也未引流至 `/api/notes/{id}/export` 或个人导出。关联 `studyflow_user_sessions`、`studyflow_users`、`studyflow_notes`、`studyflow_user_exports`。没有在新版实测所有聊天导出类型。
- **建议**：复用现有工作流，或导向正确页面；逐条区分单篇导出、个人数据导出和聊天批量归档，不统一写成未实现。

## B10 · P2 · 每日建议手动再生成的回归契约不一致

- **复现与结果**：运行 `AiChatIntegrationTest#workspaceSuggestion`，模拟上游 503；用例期待 `200` 并降级为 `RULE`，实际返回 `502`。整套和单例各失败一次；这不是一次真实模型宕机。见回归记录。
- **根因与位置**：`backend/src/test/java/com/studyflow/AiChatIntegrationTest.java:675`；`backend/src/main/java/com/studyflow/workspace/service/DailySuggestionService.java:166` 至 `:179` 明确区分手动 `refresh=true` 与自动降级。涉及 `/api/workspace/daily-suggestion` 的重新生成及表 `learning_daily_suggestion`；不据此判断数据损坏。
- **建议**：先确认手动失败应提示重试还是明确显示降级来源，再对齐接口、UI、测试。自动建议和手动再生成分别验收。

## B11 · P3 · 隐私、许可与更新记录为占位

- **复现与结果**：系统设置的相关项目为静态提示或占位，未见可核对的内容入口。无接口或数据库写入。
- **根因与位置**：`frontend/src/modules/settings/views/SettingsView.vue:305`、`:314`、`:315`。没有关联发布内容。
- **建议**：发布适用版本的说明，或隐藏尚未准备好的入口。

## B12 · P3 · 个人统计前端回归仍断言 4 项

- **复现与结果**：前端回归中 `profile.test.mjs` 预期 `.pf-stat-value` 数量为 4，实际 5，85 项中仅此项失败。
- **根因与位置**：`frontend/tests/profile.test.mjs:63` 与 `frontend/src/modules/profile/components/ProfileStatistics.vue:9` 至 `:15` 不一致，组件明确显示累计时长、今日时长、对话、笔记、已完成任务。失败来自组件断言，不是 `/api/users/me/statistics` 或数据库写入故障。
- **建议**：确认五项产品定义，按指标名称及数据来源断言，不只检查卡片数量。

## H01 · 历史 P1 · 导出假成功，已复测所列场景

- **旧版复现**：创建带 `SF-MARK-A` 的笔记，`POST /api/users/me/data/export` 请求 `types=["notes"]`、`format="zip"` 后标为 `completed`。返回的复数下载路径 404；改用单数实际路径可下载 738 字节 JSON，但不是 ZIP 且缺正文。`studyflow_user_exports` 记录格式是 `json`。这是真实观察到的假成功。
- **旧版根因与位置**：`backend/src/main/java/com/studyflow/user/UserDataService.java:37` 至 `:65` 当时只封装资料、统计、请求类型和生成时间，并拼出与 `UserProfileController.java:155` 至 `:171` 不一致的路径。
- **当前证据**：测试期间已有代码变化，不是本轮修复。独立复测 ZIP 返回 400 `INVALID_REQUEST`；受支持的 JSON 下载地址成功，335 字节，笔记正文与写入值完全相同，`studyflow_user_exports` 大小一致。该场景自当前 P1 移出。其他类型、分页及前端下载流程仍需独立验收。
