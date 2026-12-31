# 邮件收发接口与部署

邮件 API 使用 StudyFlow JWT，路径统一以 `/api/mail` 开头。邮箱认证凭证只在账户新增、修改或连接测试请求中提交，查询账户接口不返回凭证。

## 接口

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| GET | `/api/mail/accounts` | 查询当前用户邮箱账户 |
| POST | `/api/mail/accounts` | 新增账户 |
| PUT | `/api/mail/accounts/{id}` | 修改账户，凭证留空时保留原值 |
| DELETE | `/api/mail/accounts/{id}` | 删除账户及其邮件数据 |
| POST | `/api/mail/accounts/test` | 分别真实测试 IMAP 与 SMTP 连接和认证 |
| POST | `/api/mail/accounts/{id}/sync` | 增量同步收件箱和识别出的已发送文件夹，按 IMAP UID 和 UIDVALIDITY 去重 |
| GET | `/api/mail/messages?accountId={id}&page=1&pageSize=20` | 查询收件箱 |
| GET | `/api/mail/messages?accountId={id}&folder=flagged&page=1` | 查询重点邮件 |
| GET | `/api/mail/sent?accountId={id}&page=1&pageSize=20` | 查询 StudyFlow 本地发送记录 |
| GET | `/api/mail/messages/{id}` | 查询邮件详情 |
| PATCH | `/api/mail/messages/{id}/read` | 标记已读并同步 IMAP Seen |
| PATCH | `/api/mail/messages/{id}/flag` | 设置 `{"flagged":true}` 并同步 IMAP Flagged |
| POST | `/api/mail/attachments` | 上传不超过 5 MB 的附件 |
| GET | `/api/mail/attachments/{id}/download` | 下载当前用户有权访问的附件 |
| POST | `/api/mail/send` | 经 SMTP 发送并写入 StudyFlow 本地发件记录 |

SMTP 接受邮件后，API 才报告 `sent`。若 SMTP 已接受但本地记录保存失败，会返回 `pending` 并提醒不要直接重发。发件箱包括 StudyFlow 本地发送记录，以及同步时从常见英文或中文文件夹名称识别出的已发送邮件。服务商未使用这些名称时，第三方历史发件可能不会显示。

## 网络访问

邮件 API 接受 HTTP 和 HTTPS，不按客户端 IP 限制本机、内网或公网请求，且允许浏览器从任意 Origin 发起跨域请求。请求仍须携带有效 StudyFlow JWT。通过公网部署时可在反向代理终止 HTTPS，或直接使用 HTTPS 后端。

## 密钥和内部邮箱服务器

使用独立随机 32 字节密钥并以 Base64 写入 `MAIL_CREDENTIAL_ENCRYPTION_KEY`。新邮箱凭证与 `MODEL_ENCRYPTION_KEY` 分离保存。已有版本用模型密钥加密的邮箱凭证会在首次成功读取时用旧密钥解密并立即迁移到邮箱专用密钥。轮换邮箱专用密钥前仍需迁移或重新录入现有邮箱凭证。

邮箱服务器地址策略继续校验 IMAP 和 SMTP 目标地址。企业内部邮箱服务器可由管理员通过 `MAIL_ALLOWED_SERVER_HOSTS` 按精确主机名授权，例如 `imap.corp.example,smtp.corp.example`。

邮箱正文 HTML 由前端 DOMPurify 白名单净化，远程图片不会加载。附件上传及接收单个附件上限为 5 MB，每封邮件最多处理 20 个附件。
