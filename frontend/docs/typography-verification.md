# StudyFlow 字体与外观验收

## 根因与实现

原有 Pinia 设置保存在 `studyflow.ui-settings.v1`。界面字号通过根节点的 `--interface-font-scale` 改变 `rem`，但若干业务样式直接用 `px`，不受根字号控制。聊天字号原本通过 `rem` 比值补偿根字号的变化，问题在于作用范围：聊天容器包含非消息元素，知识问答另有固定字号声明，用户气泡也单独缩小了正文。紧凑导航的 `height: 34px` 还被原来的 `min-height: 40px` 抵消。字体初始化依赖布局或视图先访问设置 Store。

现在应用在路由和挂载前初始化同一个 Store。`--ui-font-size` 驱动根字号和界面语义变量，范围 12–20px，按 1px 递增；`--chat-font-size` 独立使用 14/16/18/20px。沿用原有存储、设置导入和重置机制。标题、卡片、导航、表头、输入、按钮、标签、统计值复用统一变量。14px 基准下，页面/章节/模块/卡片为 26/20/16/15px，导航和正文 14px，表头和辅助说明 13px，标签和元数据 12px；现有个别布局保留适用于该区域的标题变体。字重使用 400/500/600/700；标题行高 1.3，正文通常 1.5，阅读区 1.65。沿用本地字体资源与 CJK 回退；代码保留等宽，公式保留 KaTeX 自带字体。

聊天字号只进入 AI 对话及知识问答的消息正文。消息内 Markdown、代码、公式和表格以正文为基准；外侧的元数据、来源列表和操作控件仍使用界面字号。知识库原文、OCR、笔记、录音转写和 AI 课堂整理均走界面字号。笔记默认预览，仍可切换编辑、分屏。

## Chromium 计算样式

改动前在实际登录后的知识详情页测得：根节点、导航、文档正文、知识问答 Markdown 均为 14px，文档元数据 12px，知识助手模型下拉 13px。改动后在默认界面 14px、聊天 16px 的 Chromium 测试中，根节点、导航和正文仍为 14px，模型下拉为 14px，知识问答 Markdown 为 16px。没有采集改动前的 20px baseline。计算样式的 `zoom: 1` 和 `transform: none` 不是对系统 DPI 或用户浏览器缩放比例的测量。

下表为修改后的 Chromium CDP 实测，单位 px，四舍五入到两位小数。使用真实 Vite 前端与隔离 API fixtures；没有改写真账号设置、发送模型请求或操作业务资料。

| 界面档位 | 导航、任务单元格、知识卡片/原文、笔记预览 | 任务表头 | 统计数值 | AI、用户和知识问答正文 |
| ---: | ---: | ---: | ---: | ---: |
| 12 | 12 | 11.14 | 22.29 | 16 |
| 14 | 14 | 13 | 26 | 16 |
| 16 | 16 | 14.86 | 29.71 | 16 |
| 18 | 18 | 16.71 | 33.43 | 16 |
| 20 | 20 | 18.57 | 37.14 | 16 |

聊天切到 20px 后，消息正文为 20px、Markdown 代码及表格为 17.5px、公式外层为 21px。再把界面降到 12px，导航降到 12px 而消息保持 20px。独立验证了设置页自身、工作台、录音、OCR、QQ Bot、消息中心、邮件和模型服务代表元素的五档缩放，以及登录和注册的默认输入字号。还验证了路由切换、刷新、默认外观恢复、浅/深主题、强调色持久化、紧凑布局设置、侧栏和动画状态、模型下拉、任务 Teleport 弹窗、笔记分屏。20px 档下，12 个业务路由在 1440/820/390px 视口均未发现页面级横向溢出；表格、代码和公式保留局部滚动。未逐一验收真实账号下的所有内容、长字段、历史数据与罕见弹窗，也未在 Safari、Firefox、实体移动设备上验证。

复测：在 `frontend` 执行 `node tests/typography-browser.mjs`、`node --test tests/typography.test.mjs tests/workspace.test.mjs`、`npm run typecheck`、`npm run build`。非默认 Chrome 路径可通过 `CHROME_BIN` 指定。

本轮复测中，浏览器与前端全量测试均已通过；全量测试为 105 项。个人中心按现有六项统计进行断言，保留「OCR 识别记录」。

## 文件清单

| 类别 | 文件（相对于 `frontend`） |
| --- | --- |
| 根字号、Markdown、应用外观 | `src/main.ts`，`src/shared/styles/global.css`，`src/shared/styles/markdown.css`，`src/layouts/main-layout.css` |
| 设置 | `src/modules/settings/stores/settings.store.ts`，`src/modules/settings/utils/deviceSettings.ts`，`src/modules/settings/views/SettingsView.vue` |
| 登录与注册 | `src/modules/auth/styles/login.css` |
| 聊天 | `src/modules/chat/styles/chat.css`，`src/modules/chat/views/ChatPage.vue`，`src/modules/chat/components/{ImagePreview,FileBadge,AgentSteps}.vue` |
| 知识库 | `src/modules/knowledge/styles/{knowledge,workspace}.css`，`src/modules/knowledge/components/{KnowledgeAssistant,KnowledgeSources}.vue` |
| 笔记 | `src/modules/notes/styles/notes.css`，`src/modules/notes/components/{NoteEditor,NoteAssistant}.vue`，`src/modules/notes/views/NotesView.vue` |
| 定时任务、消息中心、个人中心、QQ Bot、录音 | `src/modules/tasks/styles/tasks.css`，`src/modules/notification/styles/notification.css`，`src/modules/profile/styles/profile.css`，`src/modules/qq-bot/styles/qq-bot.css`，`src/modules/recording/styles/recording.css` |
| OCR、模型服务 | `src/modules/ocr/styles/ocr.css`，`src/modules/ocr/components/OcrAiAssistant.vue`，`src/modules/provider/components/{OcrTestDialog,ReasoningTestDialog,RemoteModelsDialog}.vue` |
| 测试 | `tests/typography.html`，`tests/typography.test.mjs`，`tests/typography-browser.mjs` |

工作台和邮件的现有 `rem` 变量通过新的根字号生效，无须独立字号状态或修改接口。没有新增运行时依赖或修改后端。
