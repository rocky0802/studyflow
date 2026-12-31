# StudyFlow 界面与智能录音修复

## 根因与修复

| 问题 | 根因 | 修复 |
| --- | --- | --- |
| 字体风格与字号联动 | 旧设置通过 `--interface-font-scale` 间接改变 `rem`，固定 `px` 字号不随设置变化；控件、正文和标题的字重覆盖分散，聊天字号的作用范围也过大。 | 沿用 Git 中已有的字体栈、CJK 回退和本地资源，不新增字体。正文和原生表单默认 400，标题保留层级，按钮与标签按语义保留字重。统一字号令牌，聊天只调整消息正文。 |
| 统计卡片断行 | 固定列数与可断行文本叠加，放大后会把“分钟”等单位拆开。 | 数字与单位共享不可拆分的文本单元，允许在两组时间之间换行，统计网格按可用宽度重排，不靠缩小字号回避。 |
| 录音详情窄、工作台空白 | 工作台与详情串在同一页面，详情沿用双列网格，侧栏拉伸，重复呈现助手功能。 | 历史项进入 `/recording/:recordingId`；工作台只保留简短前置条件和配置入口。转写、总结、知识点、提纲复用一块阅读区，助手操作集中在详情。 |
| 麦克风无法启动 | 原启动路径没有充分区分浏览器、权限、输入源与编码错误，音量分析也与录音初始化耦合。`Could not start audio source` 本身不足以确认物理设备故障。 | 对权限拒绝、设备缺失、设备不可读、编码不支持、非安全上下文分别提示。通过 `MediaRecorder.isTypeSupported` 选择格式；可录时即使音量分析不可用也能继续。结束、取消、设备断开等路径清理输入轨道、计时和音频上下文。 |
| 保存失败与有效统计不符 | 本地音频写入与历史索引的成功边界不一致；请求成功不等于 IndexedDB 事务提交。停止调用也不意味着最终分片已经交付。 | 最后一个 `dataavailable` 随 `stop` 事件完成后组装 Blob，事务提交后才写历史索引并更新有效统计。失败保留 Blob，提供重试、紧急下载和明确确认后的丢弃。 |
| 云端含义不明确 | 服务端已有录音文件接口和存储，前端没有把用户选择、本地成功、服务器副本与模型处理明确分开。学习提纲原先复用摘要字段。 | 默认只保存本机；显式开启或手动操作才上传，显示同步状态并可重试。复用鉴权接口和存储，支持按副本删除。提纲单独存入 `outline_text`，转写变化时使旧 AI 结果失效。 |
| 弹窗关闭不一致 | 各模块分别处理遮罩、键盘和焦点，缺少最上层仲裁和统一清理。 | `overlay.ts` 为自定义浮层管理堆栈、遮罩、ESC、Tab 焦点和背景滚动；原生 `dialog` 沿用浏览器模态行为并统一关闭回调。内部点击不关闭；业务回调对未保存表单、上传和录音等状态执行确认或阻止离开。 |
| 今日任务圆环显示横杠 | 无数据和零任务混在同一种占位状态，完成率与时长目标没有足够清晰地分开。 | 使用当前用户当日 `planned` 和 `completed` 计算完成率；无任务为 `0/0`，加载、失败重试、部分完成和全部完成分别显示。时长目标单独用真实学习秒数和目标分钟数计算。后端继续按现有 `Asia/Shanghai` 业务日和账户过滤，不改业务数据。 |

## 字号、布局和录音机制

- Pinia 在应用启动时恢复 `studyflow.ui-settings.v1`。`--ui-font-size` 是界面字号的唯一来源，默认 14px，可调 12–20px；根 `rem` 和标题、正文、辅助说明、表单、统计等语义令牌一起变化，不使用 `zoom` 或 `transform: scale()`。默认页标题和正文分别为 26px、14px，字号放大不取消层级。
- `--chat-font-size` 只控制 AI 对话和知识库问答的消息正文，消息里的代码、引用、表格和公式随它调整。工具栏、输入框、来源列表、知识原文、笔记、OCR、录音转写及 AI 课堂结果均随界面字号变化。[字体验收与细项文件](../frontend/docs/typography-verification.md)记录了实际计算样式。
- 录音工作台保留导入、设置、波形、计时、音量、暂停/继续、课堂标记和历史。桌面布局允许紧凑的助手说明并排，窄屏改为单列。详情保留音频播放和处理状态，默认以 Markdown 阅读模式显示，支持编辑、复制、重新生成、保存笔记和导出；宽表格与代码块按内容局部滚动，不让整页横向溢出。设置页保留适中的宽度，录音详情、知识库和笔记按各自用途使用可用宽度。
- 正常录音按待录、请求权限、录音中、已暂停、保存中和本机成功或失败流转。完整 Blob 与检查点清理在同一 IndexedDB 事务完成；本机索引在提交后写入。如果索引写入失败，重试复用已提交的音频。失败项不进入有效历史或统计；页面可能丢失未保存音频时提示。历史和统计按录音 ID 合并已验证的本机音频与有效服务端副本，不重复计数。
- 选择「录音结束后同步到 StudyFlow 服务器」或手动同步后才上传；上传成功以前保留本机副本，并显示同步中、成功或失败。服务端走有归属校验的 `/recordings` 和 `/recordings/{id}/audio` 接口，复用 `AttachmentStorage`。`CHAT_ATTACHMENT_DIRECTORY` 默认来自 `${PROFILE_STORAGE_DIRECTORY:./data}/chat-attachments`。同账号可在访问同一部署的其他设备上列出并播放、下载已同步的录音。删除前明确区分当前浏览器的副本、服务器副本和两者；仅删一边不删除另一边。
- 本地保存和服务器同步不是模型调用。单纯同步不会启动转写或 AI 整理。转写把音频交给选定的语音识别服务，AI 整理把转写文本交给选定的文本模型；只在用户请求处理或主动开启对应自动处理选项时执行。转写和 AI 整理状态独立于副本状态。

## 修改文件清单

路径按模块归组；括号内是同目录的文件名，不含工作区原有的其他改动。

| 范围 | 文件 |
| --- | --- |
| 应用入口、导航与公共样式 | `frontend/src/main.ts`、`frontend/src/layouts/main-layout.css`、`frontend/src/shared/styles/{global,markdown}.css`、`frontend/src/shared/directives/overlay.ts` |
| 字号与业务布局 | `frontend/src/modules/settings/stores/settings.store.ts`、`frontend/src/modules/chat/styles/chat.css`、`frontend/src/modules/knowledge/styles/{knowledge,workspace}.css`、`frontend/src/modules/notes/styles/notes.css`、`frontend/src/modules/ocr/styles/ocr.css`、`frontend/src/modules/profile/components/ProfileStatistics.vue`、`frontend/src/modules/profile/styles/profile.css`；各模块的其余字号接入见[字体清单](../frontend/docs/typography-verification.md#文件清单) |
| 工作台 | `frontend/src/modules/dashboard/views/DashboardPage.vue`、`frontend/src/modules/dashboard/styles/dashboard.css` |
| 录音前端 | `frontend/src/router/index.ts`；`frontend/src/modules/recording/` 下的 `views/RecordingView.vue`、`components/RecordingTranscription.vue`、`stores/recording.store.ts`、`services/audio-storage.service.ts`、`types/recording.types.ts`、`styles/recording.css`、`api/recording.api.ts` |
| 弹窗接入：内容模块 | `frontend/src/modules/` 下的 `chat/{views/ChatPage,components/ConversationMenu,components/ImagePreview,components/MessageAttachment}.vue`、`knowledge/components/KnowledgeSettings.vue`、`notes/views/NotesView.vue`、`ocr/views/OcrView.vue`、`ocr/components/{OcrIntegrationDialog,OcrHistoryList,OcrExportDialog}.vue` |
| 弹窗接入：任务、通知与账户 | `frontend/src/modules/` 下的 `tasks/views/ScheduledTasksView.vue`、`tasks/components/{TaskTemplateDialog,TaskFormDrawer,ExecutionDetailDrawer}.vue`、`notification/views/NotificationView.vue`、`notification/components/NotificationDetail.vue`、`notification/composables/useNotificationDialog.ts`、`profile/components/ProfileDialog.vue`、`settings/components/LearningPanel.vue` |
| 弹窗接入：服务与机器人 | `frontend/src/modules/` 下的 `provider/views/ProviderView.vue`、`provider/components/{AddProviderDialog,CustomProviderDialog,ImageTestDialog,ModelConfigDialog,OcrTestDialog,ReasoningTestDialog,RemoteModelsDialog}.vue`、`qq-bot/components/{BotConfigDrawer,BotCreateDialog,BotHistoryPanel}.vue` |
| 录音后端 | `backend/src/main/java/com/studyflow/recording/` 下的 `dto/RecordingDtos.java`、`entity/Recording.java`、`mapper/RecordingMapper.java`、`vo/RecordingView.java`、`service/RecordingWorker.java`、`service/impl/RecordingServiceImpl.java`；`backend/src/main/resources/schema-h2.sql`、`backend/src/main/resources/db/migration/V47__recording_outline.sql` |
| 回归测试与文档 | `frontend/tests/{typography-browser,recording-browser}.mjs`、`frontend/tests/{typography,profile}.test.mjs`、`frontend/tests/typography.html`、`backend/src/test/java/com/studyflow/AiChatIntegrationTest.java`、`frontend/docs/typography-verification.md`、本文件 |

## 实际验收

| 检查 | 结果 |
| --- | --- |
| 前端 `npm run typecheck`、`npm run build` | 均通过，生产构建转换 420 个模块。 |
| 前端 `node --test` | 105 项通过，0 失败。 |
| Chromium 字体与布局 (`frontend/tests/typography-browser.mjs`) | 通过。验证 12/14/16/18/20px 实际计算字号、独立聊天字号、刷新持久化、浅/深主题、工作台数据状态和时长目标、个人中心长数值。20px 下的 12 个业务路由在 1440/820/390px 视口无页面级横向溢出。 |
| 后端 Maven 录音、工作台与迁移资源专项 | 11 项通过，0 失败、0 跳过。包含 Chrome、Vite 和 H2 联动；知识库导入、解析、检索和引用高亮回归一并通过。 |
| Chrome 录音端到端 (`frontend/tests/recording-browser.mjs`) | 通过。用模拟输入采集真实 WebM Blob（日志记录 6721 字节），验证两次录音、暂停/继续、权限拒绝及设备不可读、配额限制与事务中止、失败计数和重试下载、离线同步重试、遮罩/ESC、全宽知识点、Markdown 表格与公式、保存笔记。点击「删除本机副本」后刷新，实测仍可从服务器播放和下载，再验证服务器删除。 |

## 尚未验证或不在本次范围内

- 未访问用户的物理麦克风，不能从报错字符串断定操作系统权限、设备占用、驱动或硬件故障。Chrome 使用可控音源和错误注入；Safari、Firefox 和实体手机未验证。
- 工作台和字体浏览器测试使用隔离响应；录音联调用本地协议夹具验证 ASR 与文本模型的请求、轮询及渲染，没有调用真实供应商。部署环境的 MySQL 迁移和存储权限仍需运维验收；本次迁移只新增字段，不重写已有录音。无法可靠判断旧摘要中是否混入历史提纲，未尝试自动拆分。
- 未提交的录音 Blob 仍依赖当前页面；强制关闭或刷新后不会自动从检查点重建。遇到保存失败，应在离开前重试或下载。服务器副本不是第三方网盘或异地备份，能否跨设备访问取决于设备是否登录同一账号并连接同一部署。
