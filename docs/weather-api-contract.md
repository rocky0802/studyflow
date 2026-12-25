# StudyFlow 欢迎页天气接口

## 当前状态

前端已实现独立 Weather Service、20 分钟内存缓存、城市及单位偏好、主动授权单次定位和失败降级。后端已接入真实天气数据，`GET /api/weather/current` 返回归一化后的当前天气；任何失败都不返回模拟温度，前端隐藏天气块，仅保留日期与问候语。

默认后端供应商（无需 API Key）：

- 地理编码：Open-Meteo Geocoding API（`https://geocoding-api.open-meteo.com/v1/search`）
- 天气预报：Open-Meteo Forecast API（`https://api.open-meteo.com/v1/forecast`）
- 坐标逆地理：BigDataCloud Reverse Geocoding（`https://api.bigdatacloud.net/data/reverse-geocode-client`）

## 请求

`GET /api/weather/current?city=杭州&unit=celsius`

使用项目统一 `VITE_API_BASE_URL`（默认 `/api`）。当前登录 token 通过 `Authorization: Bearer …` 传递，接口强制校验登录身份，并按用户限流（默认 30 次/分钟）。

| 参数 | 说明 |
| --- | --- |
| `city` | 用户手动输入的城市名；不自动推断所在地。支持携带省份消歧，例如 `杭州（浙江）`，后端会解析省份提示并在重名城市中选择对应结果 |
| `unit` | `celsius`（缺省）或 `fahrenheit`，返回温度已转换至该单位 |
| `latitude`, `longitude` | 仅用户点击“使用定位”并获得浏览器授权后发送；与 `city` 二选一，前端四舍五入至一位小数，不持久化坐标 |

定位只调用一次 `getCurrentPosition`，不使用 `watchPosition`。后端收到坐标时通过逆地理服务解析为 `城市（省份）` 形式的可复用名称（省份与城市同名时如北京、上海只返回城市名），该名称可再次作为 `city` 参数查询。之后按城市/坐标与单位缓存/查询。浏览器定位被拒绝时不发送天气请求，提示手动输入城市。

## 响应

沿用认证接口的 `success` / `data` 包装。实际响应示例：

```json
{
  "success": true,
  "data": {
    "city": "杭州（浙江）",
    "temperature": 19.4,
    "condition": "partly-cloudy",
    "description": "多云",
    "isDay": true,
    "observedAt": "2026-12-25T07:30:00Z",
    "demo": false
  }
}
```

`condition` 取 `clear`、`partly-cloudy`、`cloudy`、`rain`、`snow`，由后端归一化供应商 WMO 天气码；`description` 为对应中文描述（如晴、少云、多云、阴、雾、小雨、大雪、雷阵雨）。`isDay` 使用当地昼夜信息（`is_day`），前端据此选择晴/夜/月云等 SVG 图标。`observedAt` 由供应商当地时间与 `utc_offset_seconds` 换算为 UTC ISO 时间；前端拒绝超过 60 分钟或未来超过 5 分钟的观测。真实数据 `demo` 恒为 `false`。

## 错误响应

| HTTP | code | 场景 |
| --- | --- | --- |
| 401 | `UNAUTHORIZED` | 未登录或登录失效 |
| 400 | `INVALID_REQUEST` | 缺少城市/经纬度、经纬度缺失成对或格式/范围错误、城市名超过 60 字符、`unit` 非 `celsius`/`fahrenheit` |
| 404 | `WEATHER_CITY_NOT_FOUND` | 城市不存在或坐标无法解析出城市 |
| 429 | `WEATHER_RATE_LIMITED` | 当前用户请求超过每分钟限流 |
| 502 | `WEATHER_UPSTREAM_ERROR` | 上游超时、非 2xx、响应超限、JSON 非法或关键字段非法；不暴露上游详情 |
| 503 | `WEATHER_NOT_CONFIGURED` | 天气服务被禁用或配置无效 |

```json
{ "success": false, "code": "WEATHER_NOT_CONFIGURED", "message": "天气服务暂未配置" }
```

错误统一由 `ApiExceptionHandler` 包装为 `success=false` 的 JSON。任何失败、超时或不合法数据前端均隐藏天气，仅保留日期与问候语。

## 缓存、限流与凭据

后端按城市或坐标（一位小数）与单位缓存 20 分钟（`WEATHER_CACHE_TTL_MINUTES`，可调），并合并同一 key 的并发未命中请求；地理编码与逆地理结果缓存 6 小时，缓存有容量上限。上游单次调用超时默认 3 秒（`WEATHER_TIMEOUT_MS`），不跟随重定向，限制响应大小。

后端环境变量（只存后端 `.env` 或部署密钥管理，禁止添加 `VITE_` 前缀或返回前端；默认供应商无需 Key）：

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `WEATHER_ENABLED` | `true` | `false` 时接口返回 503 |
| `WEATHER_PROVIDER` | `open-meteo` | 当前仅支持 `open-meteo`，其它值返回 503 |
| `WEATHER_GEOCODING_BASE_URL` | `https://geocoding-api.open-meteo.com` | 地理编码服务地址（可指向内网/镜像） |
| `WEATHER_FORECAST_BASE_URL` | `https://api.open-meteo.com` | 天气预报服务地址 |
| `WEATHER_REVERSE_BASE_URL` | `https://api.bigdatacloud.net` | 坐标逆地理服务地址 |
| `WEATHER_TIMEOUT_MS` | `3000` | 上游连接/读取超时 |
| `WEATHER_CACHE_TTL_MINUTES` | `20` | 天气缓存时长 |
| `WEATHER_RATE_LIMIT_PER_MINUTE` | `30` | 每用户每分钟请求上限，`<=0` 关闭限流 |

前端按城市/模糊坐标与单位缓存 20 分钟，合并并发相同请求，不将坐标写入存储；页面不可见时不定时拉取。

设置位置：系统设置 → 通用设置 → 欢迎页天气。开关、城市、温度单位保存在现有 `studyflow.ui-settings.v1` 的 `weather` 节点；旧版设置缺少该字段时自动采用默认值。
