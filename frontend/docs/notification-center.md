# 消息通知中心

消息中心位于 `/notifications`，沿用 MainLayout、Pinia、AppIcon（含 Lucide Ellipsis）、字体与浅色/深色/系统主题变量。通知偏好入口为 `/settings?section=notifications`，复用已有 SettingsSection、SettingsItem 和系统设置页面。

## 完成的功能

- 七种业务类型与四种独立严重程度；紧凑统计、按本地日期分组的 Inbox、已读/未读标签、类型筛选、300ms 防抖全文搜索和服务端分页契约。
- 普通消息行内展开，复杂消息使用全局详情抽屉；未读筛选下统一使用抽屉，避免自动已读后消息移出列表导致详情消失。
- 单条已读/未读、全部已读、当前页选择、批量已读、单条/批量删除确认、处理状态和操作反馈。
- 顶部铃铛展示独立获取的最近五条消息；与侧栏、列表共享一个 Store，99+ 截断、零未读隐藏、折叠侧栏圆点。
- 外部点击/Escape 关闭，详情和确认弹窗焦点约束与焦点恢复，键盘标签切换、菜单方向键、checkbox 半选状态。
- 骨架屏、空列表、暂无未读、搜索无结果、请求失败及重试、分页加载、批量处理中状态。
- 跳转地址限制为现存内部路由白名单；知识库、录音、OCR、QQ Bot、定时任务本身仍是已有占位模块，不伪造详情子路由。
- 会话隔离、退出清理、并发请求去重、旧搜索响应丢弃、失败写入重新同步、删除末页后自动修正页码。

## 演示与真实 API

默认 `VITE_NOTIFICATION_MODE=demo`，界面明确标识演示模式。Mock Adapter 每个认证会话单独创建，数据仅在内存中存在，刷新页面或退出后重置。任何演示操作都不执行 PDF、录音、OCR、模型请求或 QQ 消息发送。

复制 `.env.example` 为 `.env.local`，设置后重启 Vite：

```dotenv
VITE_API_BASE_URL=/api
VITE_BACKEND_URL=http://localhost:8080
VITE_NOTIFICATION_MODE=api
VITE_NOTIFICATION_POLL_INTERVAL=0
```

项目此前没有共享 API Client，新增 `src/shared/api/client.ts` 供通知 Service 复用，统一 JSON、Bearer Token、15 秒请求超时、错误解析。已有认证/模型业务的实现保持原样。Service 路径不再添加 `/api`，Vite 当前代理保留 `/api` 前缀。不会在真实 API 失败时自动降级到假数据。

## 待后端提供的接口

| 方法 | 路径 | 约定 |
| --- | --- | --- |
| GET | `/api/notifications` | `page` 从 1 开始；`pageSize`、`type`、`read`、`keyword`；返回 `{ items: Notification[], total: number }` |
| GET | `/api/notifications/summary` | 返回 `{ totalCount, unreadCount, readCount }`，与列表筛选无关 |
| GET | `/api/notifications/unread-count` | 返回 `{ unreadCount }`；已预留独立 API 方法 |
| GET | `/api/notifications/{id}` | 完整 Notification |
| PATCH | `/api/notifications/{id}/read` | 标记已读 |
| PATCH | `/api/notifications/{id}/unread` | 标记未读 |
| PATCH | `/api/notifications/read-all` | 全部已读 |
| POST | `/api/notifications/batch-read` | JSON `{ ids: string[] }` |
| POST | `/api/notifications/batch-delete` | JSON `{ ids: string[] }` |
| DELETE | `/api/notifications/{id}` | 单条删除 |

支持直接 JSON 或现有 `{ code: '0000', data, msg }` / `{ success: true, data }` 包装；写操作也支持 204。时间为带时区 ISO 8601，前端采用浏览器本地时区显示。后端需对通知归属、查询权限与批量事务执行校验。接入时核对 Spring Boot 的真实 DTO，当前未完成真实后端联调。

Store 的 `fetchUnreadCount` 会刷新完整快照，保持未读、已读、总数与最近消息一致。列表搜索在 API 模式由后端完成；Mock 在完整演示集合上过滤后分页。

## 实时机制与通知偏好

`services/notification-stream.ts` 提供统一 Transport 接口和可选 HTTP Polling。默认关闭；设置正整数 `VITE_NOTIFICATION_POLL_INTERVAL` 后，仅 API 模式启用，最短 15 秒。按登录会话单例启动，页面隐藏时跳过，退出时停止，列表/预览按 ID 去重。每次请求独立，失败后下一轮可重试。没有伪造 SSE 连接或在线推送状态；后端提供 SSE 后可通过同一接口替换。

通知偏好沿用系统设置的会话内演示机制，增加模型异常和提示音。偏好保存、渠道分发、桌面通知、QQ Bot 和免打扰执行仍待后端/提醒服务接入，页面均明确说明。浏览器权限仅在用户主动点击时申请，授权不等于已有桌面消息发送能力。免打扰不会过滤或删除消息记录。

## 文件清单

新增：

```text
src/shared/api/client.ts
src/modules/notification/api/notification.api.ts
src/modules/notification/types/notification.types.ts
src/modules/notification/mocks/notification.mock.ts
src/modules/notification/stores/notification.store.ts
src/modules/notification/services/notification-stream.ts
src/modules/notification/composables/useNotificationDialog.ts
src/modules/notification/utils/notification.utils.ts
src/modules/notification/components/NotificationBell.vue
src/modules/notification/components/NotificationDetail.vue
src/modules/notification/components/NotificationEmpty.vue
src/modules/notification/components/NotificationFeedback.vue
src/modules/notification/components/NotificationItem.vue
src/modules/notification/views/NotificationView.vue
src/modules/notification/styles/notification.css
tests/notifications.test.mjs
tests/notifications.html
docs/notification-center.md
```

修改：`src/layouts/MainLayout.vue`、`src/layouts/main-layout.css`（移除旧通知占位样式）、`src/router/index.ts`、`src/env.d.ts`、`src/modules/settings/types/settings.types.ts`、`src/modules/settings/stores/settings.store.ts`、`src/modules/settings/views/SettingsView.vue`、`.env.example`、`package.json`、`README.md`、`tests/typography.test.mjs`（修正 Windows 中文路径重复编码导致的依赖导入失败）。没有添加依赖。

## 验证方式

```bash
npm run typecheck
npm run build
npm run test:notifications
node --test tests/chat-contracts.test.mjs tests/typography.test.mjs
```

通知测试覆盖完整集合搜索、分页、会话隔离、详情/列表/预览统计一致性、批量操作、末页删除、真实 API 路径/请求头/参数、失败保留状态与重试、并发去重、搜索竞态、退出后迟到响应和内部路由校验。

开发服务器 `/tests/notifications.html` 是独立的视觉状态夹具，提供模拟网络失败、骨架屏、空列表和主题切换，不进入生产入口、不调用账户接口。消息中心主页面使用真实组件和 Store 进行浏览器交互检查。

## 实际验收结果

- `npm run typecheck`：通过。
- `npm run build`：通过。
- 新增通知测试 8 项、原有聊天测试 4 项、字体/Markdown 测试 4 项均通过。
- 通过本地浏览器实际检查：页面、类型筛选、标题/全文关键词搜索、清除筛选、详情自动已读、菜单标为未读、全部已读及按钮禁用、单条删除取消/确认、批量选择/已读/删除、页码切换、普通消息展开与复杂详情抽屉、未读筛选中详情保持可见、铃铛最近五条、Escape 与外部点击关闭、侧栏和铃铛数字同步、零未读隐藏、通知偏好跳转。
- 实测 1920×1080、1440×900、768×1024、390×844；响应式布局稳定后无页面横向溢出。移动消息标题 14px、摘要 13px、辅助信息 12px，全屏详情正常；浅色与深色均已查看。主题跟随系统复用现有实现，未修改操作系统主题进行测试。
- 空列表、初始骨架屏和网络失败页面经独立状态夹具模拟验证；真实 API 失败重试由自动测试模拟服务端响应验证，未伪造真实后端联调结果。
- 浏览器检查期间未捕获控制台错误或警告。没有真实桌面推送、QQ 推送或 SSE 联调。
