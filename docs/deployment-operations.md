# 独立基础服务与运维说明

常规整站部署以根目录 README 和 `deploy/compose.yml` 为准。本文保留旧 Qdrant 部署说明中仍有效的独立安装与验证信息，不保留个人服务器地址、账号、登录失败记录或本地排查过程。

## 独立 Qdrant

仅在已自行部署前后端和数据库、确实需要单独管理 Qdrant 时使用。不应与整站 Compose 中的 Qdrant 重复安装。

在 Linux 仓库根目录执行：

```bash
bash deploy/install-qdrant.sh
```

安装器需要 Docker Compose v2、OpenSSL、curl 及常用 Linux 网络工具。默认安装到 `$HOME/docker/qdrant`，持久化到其 `storage/`，首次生成独立 `.env`；也可通过 `QDRANT_INSTALL_DIR` 指定绝对安装目录。不要将整站 `deploy/.env` 复制给独立安装器。

保留的安全行为：

- 默认只监听 `127.0.0.1:6333`，不开放 gRPC，不直接暴露公网。
- 检测同类容器和端口占用，发现已有容器挂载不符时拒绝重建。
- 不覆盖已有密钥，配置自动重启和日志轮转，并检查健康及 API Key 认证。
- 需要局域网访问时，先配置并验证 Docker 感知的来源访问控制，再显式设置本机私网地址 `QDRANT_BIND_IP` 和 `QDRANT_LAN_ACCESS_CONFIRMED=1`。普通 UFW 入站规则不一定能限制 Docker 发布端口。

后端使用实际可达的 `QDRANT_URL` 和同一 `QDRANT_API_KEY`，修改后重启后端。远程连接建议使用受保护的隧道，不要在前端或日志中保存向量库密钥。

在已通过安全环境注入 `QDRANT_API_KEY` 的终端执行：

```bash
QDRANT_URL=http://127.0.0.1:6333 bash deploy/verify-qdrant.sh
```

验证脚本要求健康检查成功、携带密钥访问集合成功、不带密钥访问被拒绝。该检查不证明业务索引或检索质量；还需配置真实 Embedding 和聊天模型，用获准的测试资料执行入库、问答、删除及恢复验证。

## 数据维护

`deploy/*duplicate-reminders*.sql` 及配套 runbook 是限定事故范围的维护材料，不是安装脚本，也不应自动执行或加入 Flyway。未经人工核准、备份和候选范围复核，不执行这些 SQL。

应用更新前保留原始配置和加密密钥，备份数据库、原文件及向量数据。容器配置解析、H2 测试和健康检查都不能替代目标 MySQL 的迁移、数据核对以及备份恢复演练。
