# 个人中心模块交付说明

## 访问与运行模式

登录后访问 `/profile`，或点击侧栏底部个人入口。原占位页面已替换。

现有 Spring Boot 的账户相关代码只提供 `/api/auth/register`、`/api/auth/login`，尚未提供个人中心接口。默认 `VITE_PROFILE_MODE=demo`（未设置时同样为预览模式），页面显式显示“本地预览模式”。

- 用户初始身份来自现有登录返回的 `id`、`username`、`email`，无虚构用户名、验证状态、注册日期或学习成果。
- 个人资料修改仅更新当前 Pinia 内存状态，刷新后恢复登录身份；不写入真实身份缓存。
- 学习档案独立维护于内存，默认方向和目标均为空，个性化授权默认关闭；退出登录或切换账号时清空。
- 头像只作本地临时预览，不因“保存资料”而伪造上传成功；更换、取消或销毁组件时释放 Object URL。
- 密码修改、邮箱验证、QQ 绑定码、会话撤销、导出、清理和注销均需真实后端。预览模式提供表单和流程入口，但明确报出尚未接入，不生成假绑定码、不删除真实数据、不伪造成功。

后端实现并确认下述约定后，将 `VITE_PROFILE_MODE=api` 写入前端环境文件并重新启动 Vite。

## 组件与业务分层

- `views/ProfileView.vue`：概览、统计、标签容器、Toast、确认弹窗、未保存离开拦截。
- `components/ProfileOverview.vue`、`ProfileStatistics.vue`、`ProfileTabs.vue`：账户摘要与导航。
- `components/ProfileForm.vue`、`AvatarUploader.vue`：资料校验、头像校验和临时预览。
- `views/AccountSecurityView.vue`：安全列表、登录设备和分页记录；密码与邮箱验证分别使用独立弹窗。
- `views/AccountBindingView.vue`、`QQBindingDialog.vue`：第三方身份关联；QQ 绑定码由后端颁发，支持复制完整指令、有效期和结果轮询。
- `components/LearningProfileForm.vue`、`ProfileTagSelector.vue`：教育背景、方向、目标、习惯、辅导偏好和独立授权。
- `components/DataManagementPanel.vue`、`DeleteAccountDialog.vue`：统计、导出任务、危险清理和身份再验证。
- `components/ProfileDialog.vue`：原生 `dialog.showModal()` 提供模态焦点隔离和键盘导航；支持 ESC、背景关闭和关闭后恢复焦点，提交期间禁止关闭。
- `composables/`：分离资料、安全、绑定、档案和数据操作；`types/` 统一请求响应类型；`api/` 复用统一 API Client；`styles/` 使用现有主题变量。

桌面主内容宽度上限 1180px，个人资料采用主表单与辅助说明分栏。统计在窄屏降为两列，标签横向滚动，手机弹窗采用底部抽屉布局。深色模式复用 `--surface`、`--line`、`--text`、`--accent` 等现有变量。

## 全局身份及业务联动

`modules/auth/stores/user.store.ts` 是当前用户信息的唯一响应式来源。复用并扩展已有 `auth/types/auth.ts` 中的 `UserProfile`，字段为 `id`、`username`、`email`、`avatar`（保留现有字段名）、`bio`、可选的 `emailVerified`、`createdAt`、`updatedAt`。未知验证状态不显示为已验证。

登录通过 `authenticate()` 写入统一状态；API 模式资料/头像修改通过 `updateProfile()` 更新身份缓存，其他页面无需重新加载。以下位置已改用该状态：

1. 侧栏个人入口用户名、邮箱和头像。
2. 顶部用户头像。
3. 学习工作台欢迎语。
4. AI 对话欢迎语。

应用在 API 模式进入其他已登录页面时也会请求 `/users/me` 恢复头像与资料。异步初始化会核对会话，避免旧请求覆盖退出后的状态。登录方式继续使用邮箱，User ID 保持只读。

`useLearningProfileStore()` 与认证信息分离。其 `tutoringContext` 仅在 API 模式且用户已保存授权时提供白名单学习上下文，关闭授权立即返回 `null`。学校、邮箱、第三方账号、User ID、个人简介和自由文本目标不会自动加入上下文。

AI 对话、工作台、计划生成、知识库问答、智能出题和 QQ 助手未来可读取此上下文，并按具体任务再次缩减字段。当前未修改真实聊天发送协议，未向任何模型发送个人档案。后端必须以服务器保存的授权为准，不能相信前端布尔值。

## 待 Spring Boot 实现的接口约定

以下为前端**预留契约**，并非现有后端能力。统一根路径 `/api/users/me`；前端 API Client 自带 `/api` 前缀，模块内只传 `/users/me`。响应兼容现有 `{ success, data, message }` / `{ code, data, msg }` 包装。接口必须根据认证 token 取得当前用户，不接受客户端 User ID 作为授权依据。

| 方法 | 相对于 `/api/users/me` 的路径 | 请求 / 返回 |
| --- | --- | --- |
| GET | 空路径 | `UserProfile` |
| PATCH | 空路径 | `{ username, bio }` → 更新后的 `UserProfile` |
| POST | `/avatar` | multipart `file` → 更新后的 `UserProfile` |
| DELETE | `/avatar` | 更新后的 `UserProfile` |
| GET | `/statistics` | `UserStatistics`，分钟/对话/笔记/已完成任务均为真实聚合 |
| POST | `/password/change` | `{ currentPassword, newPassword }`，验证当前密码、更新并执行服务端会话策略 |
| POST | `/email/change/request` | `{ currentPassword, newEmail }` → `{ requestId, expiresAt }`；验证当前身份并向新邮箱发送验证邮件 |
| POST | `/email/change/confirm` | `{ requestId, code }` → 更新后的 `UserProfile`；校验新邮箱控制权 |
| GET | `/learning-profile` | `LearningProfile`，未填写字段返回空值 |
| PUT | `/learning-profile` | `LearningProfile` → 完整保存结果（包括授权状态） |
| GET | `/bindings` | `AccountBinding[]`，标识必须后端脱敏 |
| POST | `/bindings/qq/code` | `{ code, command, expiresAt }`；有效期内的一次性绑定码及完整发送指令 |
| GET | `/bindings/qq/status` | `AccountBinding`；只有 Bot 后端核验 QQ 身份后才返回 `bound` |
| DELETE | `/bindings/qq` | 撤销身份关联及相应访问权限 |
| GET | `/sessions` | `LoginSession[]`，包括当前设备标识 |
| DELETE | `/sessions/{id}` | 校验会话所属用户并真实撤销 token / session |
| GET | `/login-history?page=1&pageSize=5` | `{ items: LoginRecord[], total }`，脱敏 IP |
| GET | `/data/statistics` | 六类数据的 `DataCounts` |
| POST | `/data/export` | `{ types, format }` → `ExportJob` |
| GET | `/data/export/{id}` | `ExportJob`：pending / processing / completed / failed |
| POST | `/data/delete` | `{ type, scope: 'all' }`，只允许 conversations / ocr / recordings |
| POST | `/deletion/request` | `{ currentPassword }` → `{ requestId, expiresAt }` |
| POST | `/deletion/confirm` | `{ requestId, confirmation: '注销账号' }`，销毁账户、关联权限与会话 |

### 必须由后端保证的行为

- 头像再次验证真实媒体格式、解码结果、文件大小并安全存储；返回可读取的头像 URL。
- 用户名与注册规则一致（当前前端 2～20 个字符，去除首尾空格，拒绝控制字符）；是否唯一服从现有账号体系。
- 密码、邮箱验证请求、绑定码和注销挑战均不进入长期用户对象，不写浏览器缓存或日志。验证码/挑战需有有效期、防重放、重试限制与正确的认证身份。
- QQ 不允许仅凭填写号码绑定。Bot 后端校验发送者身份、一次性绑定码及账户关联权限。
- 导出检查数据所有权，按格式处理兼容性，提供同源、短期有效且可供浏览器下载的签名 URL；目前前端拒绝跨源下载 URL。
- 清理只删除指定原始数据，不删除已独立保存的学习笔记；原始关联来源链接将失效。前后端必须确认并共同遵循这一删除范围，之后再开启 API 模式。
- 所有数据删除、注销及会话撤销只在服务端成功后展示结果。返回 401 显示重新登录入口，403 显示权限错误。

微信小程序、双因素认证、异常登录提醒当前标为“暂未开放”，需要相应服务端能力。个人中心不重复管理 QQ Bot 的 App ID、Secret、连接协议或模型配置。

## 修改文件清单

新增模块文件：

```text
src/modules/profile/
  api/profile.api.ts
  types/profile.types.ts
  mocks/profile.mock.ts
  styles/profile.css
  composables/useProfile.ts
  composables/useProfileUi.ts
  composables/useAccountSecurity.ts
  composables/useAccountBinding.ts
  composables/useLearningProfile.ts
  composables/useDataManagement.ts
  views/ProfileView.vue
  views/AccountSecurityView.vue
  views/AccountBindingView.vue
  components/ProfileOverview.vue
  components/ProfileStatistics.vue
  components/ProfileTabs.vue
  components/ProfileForm.vue
  components/AvatarUploader.vue
  components/ProfileDialog.vue
  components/ProfileNotice.vue
  components/ChangePasswordDialog.vue
  components/ChangeEmailDialog.vue
  components/QQBindingDialog.vue
  components/LearningProfileForm.vue
  components/ProfileTagSelector.vue
  components/DataManagementPanel.vue
  components/DeleteAccountDialog.vue
```

其他新增文件：`src/modules/auth/stores/user.store.ts`、`tests/profile.test.mjs`、本说明文档。

修改现有文件：`src/modules/auth/types/auth.ts`、`src/modules/auth/composables/useLogin.ts`、`src/layouts/MainLayout.vue`、`src/layouts/main-layout.css`、`src/modules/dashboard/views/DashboardPage.vue`、`src/modules/chat/components/WelcomeGreeting.vue`、`src/shared/api/client.ts`、`src/router/index.ts`、`src/env.d.ts`、`.env.example`、`package.json`。

API Client 的相关修改限于识别 multipart 上传请求、提供带状态码的 `ApiError`，以及清晰呈现 401/403；已有 JSON 请求方式保持兼容。

## 验证

- `npm run typecheck`
- `npm run build`
- `npm run test:profile`：6 项真实组件 DOM 与请求契约测试，覆盖全局用户名同步、未保存离开确认、敏感操作预览拦截、学习档案显式保存、multipart 请求、401/403 与请求失败保留草稿。
- `node --test tests/notifications.test.mjs tests/chat-contracts.test.mjs tests/typography.test.mjs`：相关既有回归检查。

浏览器自动化连接超时，尚未完成实际浏览器截图与设备视口的人工视觉验收；响应式和深色模式已通过主题变量和断点实现，最终外观需浏览器复核。
