# StudyFlow 模型服务接口契约

当前前端使用独立的内存 Store 演示供应商和模型管理，尚未向 Spring Boot 发起真实模型服务请求。下列接口是后端接入时需要实现的契约。

## 供应商

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `GET` | `/api/providers` | 返回当前用户可见的供应商实例，不返回完整 API Key |
| `POST` | `/api/providers` | 创建供应商，参数包括 `name`、`protocol`、`baseUrl`、`timeoutMs` |
| `PATCH` | `/api/providers/{providerId}` | 修改非敏感供应商配置 |
| `DELETE` | `/api/providers/{providerId}` | 删除供应商及其模型配置，需返回引用关系 |
| `PUT` | `/api/providers/{providerId}/credentials` | 通过 HTTPS 提交 API Key，响应只返回脱敏状态 |
| `DELETE` | `/api/providers/{providerId}/credentials` | 删除服务端保存的 API Key |

## 连接与模型发现

`POST /api/providers/{providerId}/test` 由后端执行连接测试。前端只展示后端返回的 `success`、`testType`、`httpStatus`、`latencyMs`、`message` 和 `testedAt`。

`POST /api/providers/{providerId}/models/discover` 由后端按供应商协议调用模型列表接口。前端不会直连第三方服务，也不会把静态列表当作远程发现结果。

## 模型配置

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `GET` | `/api/providers/{providerId}/models` | 返回该供应商的模型配置 |
| `POST` | `/api/providers/{providerId}/models` | 新增单个模型 |
| `POST` | `/api/providers/{providerId}/models/batch` | 批量新增模型并去重 |
| `PATCH` | `/api/models/{modelConfigId}` | 编辑模型能力和默认参数 |
| `DELETE` | `/api/models/{modelConfigId}` | 删除模型并返回引用模块 |
| `GET` | `/api/models/available` | 根据类型和能力查询已启用模型，供公共 `ModelSelector` 使用 |

## 默认模型

`GET /api/settings/default-models` 和 `PUT /api/settings/default-models` 用于系统设置中的默认模型偏好。模型被禁用或删除时，接口应返回失效的默认模型引用，前端不会静默切换到其他可能产生费用的模型。
