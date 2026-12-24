# StudyFlow 欢迎页天气接口

## 当前状态

前端已实现独立 Weather Service、20 分钟内存缓存、城市及单位偏好、主动授权单次定位和失败降级。后端 `WeatherController` 预留 `GET /api/weather/current`，尚未连接第三方天气服务，明确返回 HTTP 503，不返回模拟温度。前端不会直连第三方天气 API。

## 请求

`GET /api/weather/current?city=杭州&unit=celsius`

使用项目统一 `VITE_API_BASE_URL`（默认 `/api`）。当前登录 token 通过 `Authorization: Bearer …` 传递。后续后端接入时应校验身份与限流。

| 参数 | 说明 |
| --- | --- |
| `city` | 用户手动输入的城市名；不自动推断所在地 |
| `unit` | `celsius` 或 `fahrenheit`，返回温度必须已经转换至该单位 |
| `latitude`, `longitude` | 仅用户点击“使用定位”并获得浏览器授权后发送；与 `city` 二选一，前端四舍五入至一位小数，不持久化坐标 |

定位只调用一次 `getCurrentPosition`，不使用 `watchPosition`。后端收到坐标时需解析并返回可复用的城市名称（重名城市应包含省份）；之后按城市缓存/查询。浏览器定位被拒绝时不发送天气请求，提示手动输入城市。

## 响应

沿用认证接口的 `success` / `data` 包装。例如以下为契约示例，非真实观测：

```json
{
  "success": true,
  "data": {
    "city": "杭州",
    "temperature": 19,
    "condition": "partly-cloudy",
    "description": "多云",
    "isDay": true,
    "observedAt": "2026-12-22T10:00:00Z",
    "demo": true
  }
}
```

`condition` 取 `clear`、`partly-cloudy`、`cloudy`、`rain`、`snow`，由后端归一化供应商天气码。`isDay` 使用当地昼夜信息，前端据此选择晴/夜/月云等 SVG 图标。`observedAt` 必须为 ISO 时间；前端拒绝超过 60 分钟或未来超过 5 分钟的观测。`demo: true` 时页面明确显示“演示数据”；真实数据使用 `false` 或省略。

未配置返回 HTTP 503：

```json
{ "success": false, "code": "WEATHER_NOT_CONFIGURED", "message": "天气服务暂未配置" }
```

参数错误建议 HTTP 400，城市不存在 HTTP 404，上游故障 HTTP 502。任何失败、超时或不合法数据均隐藏天气，仅保留日期与问候语。

## 缓存与凭据

前端按城市/模糊坐标与单位缓存 20 分钟，合并并发相同请求，不将坐标写入存储；页面不可见时不定时拉取。后端接入时应按城市/单位缓存 15–30 分钟，配置请求超时和上游限流。第三方 API Key 只存后端环境变量或凭据系统，禁止添加 `VITE_` 前缀或返回前端。

设置位置：系统设置 → 通用设置 → 欢迎页天气。开关、城市、温度单位保存在现有 `studyflow.ui-settings.v1` 的 `weather` 节点；旧版设置缺少该字段时自动采用默认值。
