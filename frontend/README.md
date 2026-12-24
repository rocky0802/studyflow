# StudyFlow 前端

Vue 3、TypeScript 和 Vite 前端工程。业务代码按功能模块组织，登录页面位于 `src/modules/auth`。

## 目录说明

```text
src/
├─ modules/
│  └─ auth/
│     ├─ api/          登录接口
│     ├─ components/   登录表单
│     ├─ composables/  登录状态与交互
│     ├─ styles/       登录页面样式
│     ├─ types/        登录数据类型
│     └─ views/        登录页面
├─ router/             页面路由
├─ shared/
│  ├─ constants/       共享常量
│  └─ styles/          全局样式
├─ App.vue
└─ main.ts
```

## 本地运行

```bash
npm install
npm run dev
```

默认将 `/api` 代理到 `http://localhost:8080`，保留 `/api` 前缀。需要修改地址时，可复制 `.env.example` 为 `.env.local` 后调整配置。

消息中心已接入 `/notifications`，默认使用明确标注的演示数据。功能、修改文件清单、真实 API 切换及验收说明见 [消息中心开发说明](docs/notification-center.md)。

## 登录接口

请求体如下：

```json
{
  "userName": "用户名",
  "password": "密码"
}
```

页面支持直接返回 token，也支持 Soybean Admin 风格的 `data` 包装。推荐 Spring Boot 返回如下结构：

```json
{
  "code": "0000",
  "msg": "登录成功",
  "data": {
    "token": "访问令牌",
    "refreshToken": "刷新令牌"
  }
}
```

认证信息保存在 `localStorage`。登录后页面显示成功状态，后续页面可通过路由扩展。
