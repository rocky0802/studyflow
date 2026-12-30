# 部署说明（单机 Docker Compose）

本目录收录 StudyFlow 的服务器部署编排，与源码同仓管理。运行时产生的文件（`.env`、jar、dist、日志）不入库。

```
deploy/
├── compose.yaml          # mysql + backend + web 三容器编排
├── .env.example          # 环境变量模板（复制成 .env 后填真实值）
├── gen-env.sh            # 生成随机密码与 MODEL_ENCRYPTION_KEY
└── asr-server/           # 录音转写服务（两种引擎，都走 OpenAI 兼容 HTTP）
    ├── main.py           # faster-whisper 版：GET /health、POST /v1/audio/transcriptions
    ├── run.sh            # faster-whisper 启动脚本（端口 17860，用于快速验证）
    ├── run-large.sh      # faster-whisper 正式启动脚本（端口 17861，默认 large-v3，走 GPU）
    ├── sensevoice_main.py # SenseVoice 版：同样接口，纯 CPU，音频用 ffmpeg 解码 + VAD 切段
    └── run-sv.sh         # SenseVoice 启动脚本（端口 17863）
```

## 一、准备环境变量

```bash
cd deploy
cp .env.example .env
./gen-env.sh            # 补齐 MYSQL_PASSWORD / MYSQL_ROOT_PASSWORD / MODEL_ENCRYPTION_KEY
```

`MODEL_ENCRYPTION_KEY` 是数据库中服务商密钥的解密主密钥，**首次生成后不可更换**，否则已存密钥无法解密。

## 二、准备构建产物

编排使用预构建产物，不打镜像内构建（服务器访问 Maven/npm 仓库不稳定时更可靠）：

```bash
# 后端 jar
docker run --rm -v "$PWD/../backend:/app" -v "$HOME/.m2:/root/.m2" -w /app \
  maven:3.9-eclipse-temurin-17 mvn -B -DskipTests package
mkdir -p backend && cp ../backend/target/studyflow-backend-0.0.1-SNAPSHOT.jar backend/

# 前端静态资源
cd ../frontend && npm ci && npm run build && cd -
mkdir -p web/dist && cp -r ../frontend/dist/* web/dist/
```

## 三、启动

```bash
docker compose up -d --build
docker compose ps          # 三个容器应为 healthy / running
```

- `web` 只监听 `127.0.0.1:13000:80`，对外访问请走 SSH 转发或反向代理：
  `ssh -N -L 13001:127.0.0.1:13000 <user>@<host>`，然后浏览器开 `http://127.0.0.1:13001`
- 后端 8080 与 MySQL 3306 不映射到宿主机，只在 compose 内网互通
- 首次启动由 Flyway 自动建表（V1…V7）

## 四、启动转写服务（可选）

录音模块的语音转写通过 OpenAI 兼容接口调用，`ASR_BASE_URL` 留空时前端显示「转写服务未接入」，录音、回放、导出仍可用。

```bash
python3 -m venv ~/asr-venv && ~/asr-venv/bin/pip install \
  faster-whisper fastapi uvicorn python-multipart
# 首次启动会从 HF 镜像下载模型（large-v3 约 3GB）
setsid nohup env WHISPER_MODEL=large-v3 bash deploy/asr-server/run-large.sh \
  > ~/asr-large.log 2>&1 < /dev/null &
```

宿主机监听 17861，容器内经 docker 网桥地址访问：`.env` 里写
`ASR_BASE_URL=http://172.17.0.1:17861/v1`、`ASR_MODEL=large-v3`。

开机自启（无需 root）：

```bash
( crontab -l 2>/dev/null; echo '@reboot cd $HOME/asr-server && setsid nohup env WHISPER_MODEL=large-v3 bash run-large.sh > $HOME/asr-large.log 2>&1 < /dev/null' ) | crontab -
```

## 四点五、第二种转写引擎：SenseVoice-Small（可选，纯 CPU）

与 faster-whisper 版接口完全一致，`ASR_BASE_URL` 改端口即可互换，后端无需重编。

```bash
python3 -m venv ~/asr-sv-venv && ~/asr-sv-venv/bin/pip install \
  sherpa-onnx==1.13.6 soundfile numpy fastapi "uvicorn[standard]" python-multipart imageio-ffmpeg
# 模型（int8，约 229MB）+ VAD，放 ~/asr-sv-models/sense-voice/{model.int8.onnx,tokens.txt,silero_vad.onnx}
setsid nohup bash deploy/asr-server/run-sv.sh > /dev/null 2>&1 < /dev/null &
```

宿主机监听 17863，`.env` 写 `ASR_BASE_URL=http://172.17.0.1:17863/v1`、`ASR_MODEL=sensevoice-small`、`ASR_API_KEY=` 留空。

实测对比（同一段 4 分 57 秒中文课堂音频，24 核 CPU）：

| 引擎 | 耗时 | RTF | 术语准确度 |
|---|---|---|---|
| faster-whisper large-v3（GPU） | 14.0s | 0.047 | 自顶向下/递归/LR 记错，无标点 |
| SenseVoice-Small int8（CPU 8 线程） | 5.5s | 0.018 | 术语基本正确、标点完整，个别专名错 |

两个工程坑（都已修正，改代码时别踩回去）：

1. **启动必须加 `--http h11`**。Java HttpClient 会带 h2c 升级头，uvicorn 默认的 httptools 解析器会把这类请求的 body 丢掉，后端稳定拿到 `422 {"detail":[{"loc":["body","file"],"msg":"Field required"}]}`。症状是后端日志 `ASR upstream returned 422`，而服务端日志只有一行 `WARNING: Unsupported upgrade request.`
2. **长音频必须先切段**。SenseVoice 是短句模型，直接喂 40 分钟音频质量会崩，`sensevoice_main.py` 用 silero VAD 切成 ≤25s 语音段再逐段识别、按标点拼接。

## 五、配置大模型（AI 摘要与对话）

服务启动后用管理员账号登录，在「模型服务」页添加服务商并导入模型，或直接调接口：

```bash
POST /api/ai/providers     # name/providerType/baseUrl/apiKey/endpointType=openai-chat-completions
POST /api/ai/models/import # providerId + modelIds[]
PUT  /api/ai/models/default
```

密钥经 `MODEL_ENCRYPTION_KEY` 加密入库，接口只返回 `••••••••`。未配置默认模型时，录音转写会正常完成，摘要会以「请先选择或配置默认聊天模型」失败并写入 `last_error`。

## 六、跨域说明

后端各 Controller 使用 `originPatterns`：`http://localhost:[*]`、`http://127.0.0.1:[*]`、`https://*.xmyy.ccwu.cc`。
换端口或换域名访问前，请把新域名加入该列表（`@CrossOrigin` 与 `AiConfiguration` 各一处），否则浏览器请求会被 403 拒绝——无 Origin 头的脚本请求不受影响，容易误判为「后端正常」。
