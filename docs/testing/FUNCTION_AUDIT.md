# StudyFlow 功能接入清单 · 2026-12-28

前端为 frontend/src/modules 下模块；API 省略 /api，列的是入口或路由族，不是逐行网络抓包。后端是责任控制器或候选链路。参考 [测试用例](E2E_TEST_REPORT.md) 和 [缺陷](BUG_REPORT.md)。

L0 仅入口或功能缺失；L1 本机交互；L2 接口链存在但业务不完整或只确认部分链路；L3 有业务和存储路径但缺少完整 UI 验证；L4 限所述真实 UI 场景通过；L5 还需异常、权限和稳定性。未测行的级别是静态估计，不代表实测或证明某个独立接口存在。纯客户端功能不因不需要后端而判为失败。

PASS/FAIL 仅针对所述样本，PARTIAL 有实际子步骤但未闭环；NOT_IMPLEMENTED 有缺口，BLOCKED 缺前提，NOT_TESTED 未做。缺失入口即使作过 404 探测也归未实现，不再计失败。每个模块分别计数，跨模块同一操作可验证多个断言。

## 认证

| 模块 | 功能 | 前端 | API | 后端 | 数据库/外部服务 | 接入等级 | 测试结果 | 问题说明 |
|---|---|---|---|---|---|---|---|---|
| 认证 | 注册 | auth | /auth | AuthController | studyflow_users / studyflow_user_sessions | L4 | PASS | E01；单浏览器，非跨重启 |
| 认证 | 登录 | auth | /auth | AuthController | studyflow_users / studyflow_user_sessions | L4 | PASS | E01；单浏览器，非跨重启 |
| 认证 | 退出登录 | auth | /auth | AuthController | studyflow_users / studyflow_user_sessions | L4 | PASS | E01；单浏览器，非跨重启 |
| 认证 | 刷新保持登录 | auth | /auth | AuthController | studyflow_users / studyflow_user_sessions | L4 | PASS | E01；单浏览器，非跨重启 |
| 认证 | 同设备重复登录 | auth | /auth | AuthController | studyflow_users / studyflow_user_sessions | L4 | PASS | E01；单浏览器，非跨重启 |
| 认证 | 记住邮箱 | auth | 本机 | 无 | 浏览器 | L1 | NOT_TESTED | 非延长登录有效期 |
| 认证 | Token 自动刷新 | auth | 未找到 | 无 | 无 | L0 | NOT_IMPLEMENTED | B04；未见独立刷新机制 |
| 认证 | 登录过期 | auth | /auth | AuthController | studyflow_users / studyflow_user_sessions | L3 | NOT_TESTED | 未等到自然过期 |
| 认证 | 忘记密码 | auth | 未找到 | 无 | 无 | L0 | NOT_IMPLEMENTED | B04；无点击处理 |
| 认证 | 邮箱验证 | profile | /users/me/email/verify | UserProfileController | studyflow_user_email_challenges | L3 | BLOCKED | 无专用测试邮箱及授权收件端 |
| 认证 | 修改密码 | profile | /users/me/password/change | UserProfileController | studyflow_users | L3 | PASS | E01；接口修改后 UI 新密码登录 |
| 认证 | 登录设备列表 | profile | /users/me/sessions | UserProfileController | studyflow_user_sessions / studyflow_login_devices | L3 | PASS | E01；仅当前设备 |
| 认证 | 退出指定设备 | profile | /users/me/sessions/{id或others} | UserProfileController | studyflow_user_sessions / studyflow_login_devices | L3 | NOT_TESTED | 未开第二台设备 |
| 认证 | 退出其他设备 | profile | /users/me/sessions/{id或others} | UserProfileController | studyflow_user_sessions / studyflow_login_devices | L3 | NOT_TESTED | 未开第二台设备 |
| 认证 | 用户数据隔离 | profile | /users/me | UserProfileController | studyflow_user_sessions / studyflow_login_devices | L3 | NOT_TESTED | 仅单账号正常路径，不作隔离结论 |

## 个人中心

| 模块 | 功能 | 前端 | API | 后端 | 数据库/外部服务 | 接入等级 | 测试结果 | 问题说明 |
|---|---|---|---|---|---|---|---|---|
| 个人中心 | 编辑资料按钮 | profile | /users/me | UserProfileController | studyflow_users | L1 | NOT_TESTED | 未点击；下两项经 API |
| 个人中心 | 昵称修改 | profile | /users/me | UserProfileController | studyflow_users | L3 | PASS | E02；昵称及简介写入，昵称被工作台读取 |
| 个人中心 | 资料保存 | profile | /users/me | UserProfileController | studyflow_users | L3 | PASS | E02；昵称及简介写入，昵称被工作台读取 |
| 个人中心 | 头像上传与修改 | profile | /users/me/avatar | UserProfileController | studyflow_users | L3 | NOT_TESTED | 未换图 |
| 个人中心 | 学习档案 | profile | /users/me/learning-profile | UserProfileController | studyflow_user_learning_profiles | L3 | NOT_TESTED | 未修改档案 |
| 个人中心 | QQ 绑定候选 | profile | /users/me/bindings/qq/bots | UserProfileController | studyflow_bots | L3 | PARTIAL | E09；空列表，未验证配置后可选 |
| 个人中心 | 第三方绑定 | profile | /users/me/bindings | UserProfileController | studyflow_user_bindings | L3 | BLOCKED | 无授权测试机器人、回调和收件端 |
| 个人中心 | 累计学习时长 | profile | /users/me/statistics | UserProfileController | learning_interval | L3 | PARTIAL | E04；仅 15 秒，小于整分钟 |
| 个人中心 | 历史对话计数 | profile | /users/me/statistics | UserProfileController | chat_conversations | L3 | PARTIAL | 只核对空库 0 |
| 个人中心 | 笔记计数 | profile | /users/me/statistics | UserProfileController | studyflow_notes | L3 | PASS | E05；1→0→1 |
| 个人中心 | 完成任务计数 | profile | /users/me/statistics | UserProfileController | learning_todo | L3 | PASS | E03；1→0 |
| 个人中心 | 知识库及文档计数 | profile | /users/me/data/statistics | UserProfileController | knowledge_base / knowledge_document | L3 | PASS | E07；建删后 1/1→0/0 |
| 个人中心 | 录音计数 | profile | /users/me/data/statistics | UserProfileController | IndexedDB | L1 | PARTIAL | E08；服务端 null，本机另有计数实现，未实录 |
| 个人中心 | OCR 计数 | profile | /users/me/data/statistics | UserProfileController | 无 | L0 | NOT_IMPLEMENTED | B01；固定 null |
| 个人中心 | 定时任务计数 | profile | /users/me/data/statistics | UserProfileController | studyflow_scheduled_tasks | L2 | FAIL | B02；已删除仍计 2 |
| 个人中心 | 个人数据导出 | profile | /users/me/data/export | UserProfileController | studyflow_user_exports | L3 | PARTIAL | E06；更新后笔记 JSON 通过，其余类型和 UI 待验 |
| 个人中心 | 历史数据清理 | profile | /users/me/data/delete | UserProfileController | chat_conversations | L2 | PARTIAL | B05；OCR 501，仅会话有实现，未执行清空 |
| 个人中心 | 自助注销 | profile | /users/me/deletion/request | UserProfileController | 无有效删除链 | L0 | NOT_IMPLEMENTED | B05；501 占位 |

## 学习工作台

| 模块 | 功能 | 前端 | API | 后端 | 数据库/外部服务 | 接入等级 | 测试结果 | 问题说明 |
|---|---|---|---|---|---|---|---|---|
| 学习工作台 | 问候与昵称 | dashboard | /workspace/overview | WorkspaceController | studyflow_users / Asia/Shanghai | L4 | PASS | E02；页面、概览，限当日 |
| 学习工作台 | 日期和北京时间 | dashboard | /workspace/overview | WorkspaceController | studyflow_users / Asia/Shanghai | L4 | PASS | E02；页面、概览，限当日 |
| 学习工作台 | 天气 | dashboard | /weather | WeatherController | 天气服务 | L3 | BLOCKED | 无专用天气配置 |
| 学习工作台 | 每日目标同步 | dashboard | /workspace/overview | WorkspaceController | studyflow_user_preferences | L3 | PASS | E02；重登 overview 为 95 |
| 学习工作台 | 今日学习时长 | dashboard | /workspace/sessions / /users/me/statistics | WorkspaceController | learning_session / learning_interval | L3 | PARTIAL | E04；一次 15019 ms，短窗口，未验证跨分钟/长期空闲 |
| 学习工作台 | 累计时长 | dashboard | /workspace/sessions / /users/me/statistics | WorkspaceController | learning_session / learning_interval | L3 | PARTIAL | E04；一次 15019 ms，短窗口，未验证跨分钟/长期空闲 |
| 学习工作台 | 真实采集 | dashboard | /workspace/sessions / /users/me/statistics | WorkspaceController | learning_session / learning_interval | L3 | PARTIAL | E04；一次 15019 ms，短窗口，未验证跨分钟/长期空闲 |
| 学习工作台 | 空闲停止计时 | dashboard | /workspace/sessions / /users/me/statistics | WorkspaceController | learning_session / learning_interval | L3 | PARTIAL | E04；一次 15019 ms，短窗口，未验证跨分钟/长期空闲 |
| 学习工作台 | 多标签计时 | dashboard | /workspace/sessions | WorkspaceController | learning_interval | L3 | NOT_TESTED | 未开第二标签页 |
| 学习工作台 | 每日待办进度 | dashboard | /workspace/overview | WorkspaceController | learning_todo / learning_interval | L3 | PASS | E03；完成率与个人统计同步，两处读取 |
| 学习工作台 | 已完成统计 | dashboard | /workspace/overview | WorkspaceController | learning_todo / learning_interval | L3 | PASS | E03；完成率与个人统计同步，两处读取 |
| 学习工作台 | 待办列表 | dashboard | /workspace/todos | WorkspaceController | learning_todo | L4 | PASS | E03；页面操作及 SQL |
| 学习工作台 | 创建待办 | dashboard | /workspace/todos | WorkspaceController | learning_todo | L4 | PASS | E03；页面操作及 SQL |
| 学习工作台 | 完成待办 | dashboard | /workspace/todos | WorkspaceController | learning_todo | L4 | PASS | E03；页面操作及 SQL |
| 学习工作台 | 取消完成 | dashboard | /workspace/todos | WorkspaceController | learning_todo | L4 | PASS | E03；页面操作及 SQL |
| 学习工作台 | 新用户通用建议 | dashboard | /workspace/daily-suggestion | WorkspaceController | learning_daily_suggestion | L4 | PASS | E02；页面标通用，非 AI |
| 学习工作台 | AI 建议及记录利用 | dashboard | /workspace/daily-suggestion | WorkspaceController | learning_daily_suggestion / 模型 | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；另见 B10 回归分歧 |
| 学习工作台 | 重新生成 | dashboard | /workspace/daily-suggestion | WorkspaceController | learning_daily_suggestion / 模型 | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；另见 B10 回归分歧 |
| 学习工作台 | 真实模型故障降级 | dashboard | /workspace/daily-suggestion | WorkspaceController | learning_daily_suggestion / 模型 | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；另见 B10 回归分歧 |
| 学习工作台 | 近期活动 | dashboard | /workspace/activities | WorkspaceController | learning_document_activity | L3 | NOT_TESTED | 未逐项比对 |
| 学习工作台 | 快捷入口 | dashboard | 前端路由 | 无 | 无 | L1 | NOT_TESTED | 直接访问路由不等于点击 |

## AI 对话

| 模块 | 功能 | 前端 | API | 后端 | 数据库/外部服务 | 接入等级 | 测试结果 | 问题说明 |
|---|---|---|---|---|---|---|---|---|
| AI 对话 | 历史对话 | chat | /chat/conversations | ChatController | chat_conversations / chat_messages | L3 | PARTIAL | E09；只验证空历史 |
| AI 对话 | 新建对话 | chat | /chat/conversations | ChatController | chat_conversations / chat_messages | L3 | NOT_TESTED | 未创建历史样本 |
| AI 对话 | 搜索 | chat | /chat/conversations | ChatController | chat_conversations / chat_messages | L3 | NOT_TESTED | 未创建历史样本 |
| AI 对话 | 重命名 | chat | /chat/conversations | ChatController | chat_conversations / chat_messages | L3 | NOT_TESTED | 未创建历史样本 |
| AI 对话 | 删除 | chat | /chat/conversations | ChatController | chat_conversations / chat_messages | L3 | NOT_TESTED | 未创建历史样本 |
| AI 对话 | 模型切换与请求一致性 | chat | /chat | ChatController | chat_messages / 模型 | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果 |
| AI 对话 | 流式输出 | chat | /chat | ChatController | chat_messages / 模型 | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果 |
| AI 对话 | 停止生成 | chat | /chat | ChatController | chat_messages / 模型 | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果 |
| AI 对话 | 重新生成 | chat | /chat | ChatController | chat_messages / 模型 | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果 |
| AI 对话 | 多轮上下文 | chat | /chat | ChatController | chat_messages / 模型 | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果 |
| AI 对话 | 思考强度传递与支持 | chat | /chat | ChatController | chat_messages / 模型 | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果 |
| AI 对话 | 复制消息 | chat | 前端渲染 | 无 | 浏览器 | L1 | NOT_TESTED | 本机交互未执行 |
| AI 对话 | Markdown 渲染 | chat | 前端渲染 | 无 | 浏览器 | L1 | NOT_TESTED | 本机交互未执行 |
| AI 对话 | LaTeX 渲染 | chat | 前端渲染 | 无 | 浏览器 | L1 | NOT_TESTED | 本机交互未执行 |
| AI 对话 | 代码块渲染 | chat | 前端渲染 | 无 | 浏览器 | L1 | NOT_TESTED | 本机交互未执行 |
| AI 对话 | 个性化学习记忆 | chat | /settings/memory | LearningSettingsController | user_memory / user_memory_summary | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果 |
| AI 对话 | 提示词优化后发送 | chat | /chat | ChatController | chat_tool_settings / 搜索与模型 | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果 |
| AI 对话 | 联网搜索与引用 | chat | /chat | ChatController | chat_tool_settings / 搜索与模型 | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果 |
| AI 对话 | TXT 上传及原件下载 | chat | /chat/attachments | AttachmentController | studyflow_attachments / 文件 | L3 | PASS | E07；35 B 含标记，不代表模型已读取 |
| AI 对话 | 图片上传 | chat | /chat/attachments | AttachmentController | studyflow_attachments | L3 | NOT_TESTED | 未使用对应格式 |
| AI 对话 | PDF 解析 | chat | /chat/attachments | AttachmentController | studyflow_attachments | L3 | NOT_TESTED | 未使用对应格式 |
| AI 对话 | Word 解析 | chat | /chat/attachments | AttachmentController | studyflow_attachments | L3 | NOT_TESTED | 未使用对应格式 |
| AI 对话 | Excel 解析 | chat | /chat/attachments | AttachmentController | studyflow_attachments | L3 | NOT_TESTED | 未使用对应格式 |
| AI 对话 | 附件正文入模 | chat | /chat / /chat/attachments | ChatController | 模型 / 音频 | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果 |
| AI 对话 | 图片理解 | chat | /chat / /chat/attachments | ChatController | 模型 / 音频 | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果 |
| AI 对话 | 语音输入 | chat | /chat / /chat/attachments | ChatController | 模型 / 音频 | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果 |
| AI 对话 | 图片创作 | chat | /ai/images | ImageController | ai_image_tasks / 模型 | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果 |
| AI 对话 | 智能体模式 | chat | /chat/agent / /chat | AgentController / ChatController | agent_execution / agent_tool_execution | L2 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；未核对工具执行与用户回执 |
| AI 对话 | 自动模式 | chat | /chat/agent / /chat | AgentController / ChatController | agent_execution / agent_tool_execution | L2 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；未核对工具执行与用户回执 |
| AI 对话 | 工具调用与失败回执 | chat | /chat/agent / /chat | AgentController / ChatController | agent_execution / agent_tool_execution | L2 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；未核对工具执行与用户回执 |
| AI 对话 | 智能体邮件发送 | chat | /chat/agent / /chat | AgentController / ChatController | agent_execution / agent_tool_execution | L2 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；未核对工具执行与用户回执 |
| AI 对话 | 智能体 QQ 发送 | chat | /chat/agent / /chat | AgentController / ChatController | agent_execution / agent_tool_execution | L2 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；未核对工具执行与用户回执 |
| AI 对话 | 智能体创建定时任务 | chat | /chat/agent / /chat | AgentController / ChatController | agent_execution / agent_tool_execution | L2 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；未核对工具执行与用户回执 |
| AI 对话 | 知识库检索 | chat | /chat/agent / /chat | AgentController / ChatController | agent_execution / agent_tool_execution | L2 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；未核对工具执行与用户回执 |
| AI 对话 | 智能体创建笔记 | chat | /chat/agent / /chat | AgentController / ChatController | agent_execution / agent_tool_execution | L2 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；未核对工具执行与用户回执 |

## 知识库

| 模块 | 功能 | 前端 | API | 后端 | 数据库/外部服务 | 接入等级 | 测试结果 | 问题说明 |
|---|---|---|---|---|---|---|---|---|
| 知识库 | 创建 | knowledge | /knowledge-bases | KnowledgeController | knowledge_base | L3 | PASS | E07；创建改名，列表及数量回读 |
| 知识库 | 编辑 | knowledge | /knowledge-bases | KnowledgeController | knowledge_base | L3 | PASS | E07；创建改名，列表及数量回读 |
| 知识库 | 删除 | knowledge | /knowledge-bases | KnowledgeController | knowledge_base | L3 | PASS | E07；创建改名，列表及数量回读 |
| 知识库 | 文件上传 | knowledge | /knowledge-bases/{id}/documents | KnowledgeController | knowledge_document / knowledge_chunk | L3 | PASS | E07；PARSED，1 块含样本标记 |
| 知识库 | TXT 解析 | knowledge | /knowledge-bases/{id}/documents | KnowledgeController | knowledge_document / knowledge_chunk | L3 | PASS | E07；PARSED，1 块含样本标记 |
| 知识库 | 分块 | knowledge | /knowledge-bases/{id}/documents | KnowledgeController | knowledge_document / knowledge_chunk | L3 | PASS | E07；PARSED，1 块含样本标记 |
| 知识库 | Embedding 生成 | knowledge | /knowledge-bases/{id} / /chat | KnowledgeController | knowledge_chunk / 向量服务 / 模型 | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；PARSED 不等于索引就绪 |
| 知识库 | 向量存储 | knowledge | /knowledge-bases/{id} / /chat | KnowledgeController | knowledge_chunk / 向量服务 / 模型 | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；PARSED 不等于索引就绪 |
| 知识库 | 向量检索 | knowledge | /knowledge-bases/{id} / /chat | KnowledgeController | knowledge_chunk / 向量服务 / 模型 | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；PARSED 不等于索引就绪 |
| 知识库 | Rerank | knowledge | /knowledge-bases/{id} / /chat | KnowledgeController | knowledge_chunk / 向量服务 / 模型 | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；PARSED 不等于索引就绪 |
| 知识库 | 知识库问答 | knowledge | /knowledge-bases/{id} / /chat | KnowledgeController | knowledge_chunk / 向量服务 / 模型 | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；PARSED 不等于索引就绪 |
| 知识库 | 来源引用 | knowledge | /knowledge-bases/{id} / /chat | KnowledgeController | knowledge_chunk / 向量服务 / 模型 | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；PARSED 不等于索引就绪 |
| 知识库 | 索引更新 | knowledge | /knowledge-bases/{id} / /chat | KnowledgeController | knowledge_chunk / 向量服务 / 模型 | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；PARSED 不等于索引就绪 |
| 知识库 | 文件预览 | knowledge | /knowledge-documents/{id} | KnowledgeController | knowledge_document | L3 | NOT_TESTED | 只查文档详情未操作预览 |
| 知识库 | 文件下载 | knowledge | /knowledge-documents/{id} | KnowledgeController | knowledge_document / knowledge_chunk | L3 | PASS | E07；原文命中，关联文档及块归零 |
| 知识库 | 删除文件 | knowledge | /knowledge-documents/{id} | KnowledgeController | knowledge_document / knowledge_chunk | L3 | PASS | E07；原文命中，关联文档及块归零 |
| 知识库 | 知识库隔离 | knowledge | /knowledge-bases | KnowledgeController | knowledge_base | L3 | NOT_TESTED | 未做多用户测试 |

## 智能录音

| 模块 | 功能 | 前端 | API | 后端 | 数据库/外部服务 | 接入等级 | 测试结果 | 问题说明 |
|---|---|---|---|---|---|---|---|---|
| 智能录音 | 麦克风授权 | recording | 浏览器 | 无独立录音控制器 | MediaRecorder / IndexedDB | L1 | BLOCKED | 未使用真实麦克风 |
| 智能录音 | 开始 | recording | 浏览器 | 无独立录音控制器 | MediaRecorder / IndexedDB | L1 | BLOCKED | 未使用真实麦克风 |
| 智能录音 | 暂停 | recording | 浏览器 | 无独立录音控制器 | MediaRecorder / IndexedDB | L1 | BLOCKED | 未使用真实麦克风 |
| 智能录音 | 继续 | recording | 浏览器 | 无独立录音控制器 | MediaRecorder / IndexedDB | L1 | BLOCKED | 未使用真实麦克风 |
| 智能录音 | 结束 | recording | 浏览器 | 无独立录音控制器 | MediaRecorder / IndexedDB | L1 | BLOCKED | 未使用真实麦克风 |
| 智能录音 | 本机保存 | recording | 浏览器 | 无独立录音控制器 | MediaRecorder / IndexedDB | L1 | NOT_TESTED | 仅观察本机空态，未录制 |
| 智能录音 | 播放 | recording | 浏览器 | 无独立录音控制器 | MediaRecorder / IndexedDB | L1 | NOT_TESTED | 仅观察本机空态，未录制 |
| 智能录音 | 下载 | recording | 浏览器 | 无独立录音控制器 | MediaRecorder / IndexedDB | L1 | NOT_TESTED | 仅观察本机空态，未录制 |
| 智能录音 | 本机历史 | recording | 浏览器 | 无独立录音控制器 | MediaRecorder / IndexedDB | L1 | NOT_TESTED | 仅观察本机空态，未录制 |
| 智能录音 | 删除 | recording | 浏览器 | 无独立录音控制器 | MediaRecorder / IndexedDB | L1 | NOT_TESTED | 仅观察本机空态，未录制 |
| 智能录音 | 独立服务能力与云端列表 | recording | /recordings / /recordings/capabilities | 无独立录音控制器 | 无 | L1 | NOT_IMPLEMENTED | B06；两个探测 404，非本机录音失败 |
| 智能录音 | ASR 转写 | recording | /chat/attachments/{id}/transcribe | AttachmentController | 附件 / ASR | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；另走附件接口 |
| 智能录音 | AI 总结 | recording | /settings/learning/points | LearningSettingsController | 模型 | L2 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；未取得转写内容 |
| 智能录音 | 知识点提炼 | recording | /settings/learning/points | LearningSettingsController | 模型 | L2 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；未取得转写内容 |
| 智能录音 | 转学习笔记 | recording | 未确认 | 未确认 | 未确认 | L0 | NOT_TESTED | 未确认直接联动入口 |

## OCR

| 模块 | 功能 | 前端 | API | 后端 | 数据库/外部服务 | 接入等级 | 测试结果 | 问题说明 |
|---|---|---|---|---|---|---|---|---|
| OCR | 本机选图与预览 | ocr | 浏览器 | 无 | 内存 | L1 | PASS | E08；已知字图仅本机 |
| OCR | 摄像头拍照 | ocr | 浏览器 | 无 | 摄像头 | L1 | BLOCKED | 未使用真实摄像头 |
| OCR | 上传至服务端 | ocr | /ocr | 未找到独立控制器 | 无对应记录表 | L1 | NOT_IMPLEMENTED | B01；前置能力及引擎均 404，未产生识别数据 |
| OCR | 文字识别 | ocr | /ocr | 未找到独立控制器 | 无对应记录表 | L1 | NOT_IMPLEMENTED | B01；前置能力及引擎均 404，未产生识别数据 |
| OCR | 历史记录 | ocr | /ocr | 未找到独立控制器 | 无对应记录表 | L1 | NOT_IMPLEMENTED | B01；前置能力及引擎均 404，未产生识别数据 |
| OCR | 删除记录 | ocr | /ocr | 未找到独立控制器 | 无对应记录表 | L1 | NOT_IMPLEMENTED | B01；前置能力及引擎均 404，未产生识别数据 |
| OCR | 结果编辑 | ocr | 本地结果 | 无 | 浏览器 | L1 | BLOCKED | 没有真实识别结果 |
| OCR | 复制 | ocr | 本地结果 | 无 | 浏览器 | L1 | BLOCKED | 没有真实识别结果 |
| OCR | 导出 | ocr | 本地结果 | 无 | 浏览器 | L1 | BLOCKED | 没有真实识别结果 |
| OCR | AI 总结 | ocr | /ocr | 未找到独立控制器 | 无对应记录表 | L1 | BLOCKED | 无 OCR 结果，未验证下游 |
| OCR | 转学习笔记 | ocr | /ocr | 未找到独立控制器 | 无对应记录表 | L1 | BLOCKED | 无 OCR 结果，未验证下游 |

## 学习笔记

| 模块 | 功能 | 前端 | API | 后端 | 数据库/外部服务 | 接入等级 | 测试结果 | 问题说明 |
|---|---|---|---|---|---|---|---|---|
| 学习笔记 | 新建 | notes | /notes | NotesController | studyflow_notes | L3 | PASS | E05；创建后读取、命中/空、重启后删除恢复 |
| 学习笔记 | 软删除 | notes | /notes | NotesController | studyflow_notes | L3 | PASS | E05；创建后读取、命中/空、重启后删除恢复 |
| 学习笔记 | 恢复 | notes | /notes | NotesController | studyflow_notes | L3 | PASS | E05；创建后读取、命中/空、重启后删除恢复 |
| 学习笔记 | 关键词搜索 | notes | /notes | NotesController | studyflow_notes | L3 | PASS | E05；创建后读取、命中/空、重启后删除恢复 |
| 学习笔记 | 跨上下文持久化 | notes | /notes | NotesController | studyflow_notes | L3 | PASS | E05；创建后读取、命中/空、重启后删除恢复 |
| 学习笔记 | 编辑笔记 | notes | /notes/{id} | NotesController | studyflow_note_versions / studyflow_notes | L2 | FAIL | B03；H2 专项，MySQL 受阻 |
| 学习笔记 | 自动保存 | notes | /notes | NotesController | studyflow_notes | L2 | BLOCKED | H2 更新失败，未逐个点击保存 |
| 学习笔记 | 手动保存 | notes | /notes | NotesController | studyflow_notes | L2 | BLOCKED | H2 更新失败，未逐个点击保存 |
| 学习笔记 | 分类管理 | notes | /note-folders | NotesController | studyflow_note_folders | L3 | PASS | E05；创建改名删除 |
| 学习笔记 | 标签管理 | notes | /note-tags | NotesController | studyflow_note_tags | L3 | PASS | E05；创建改名删除，未测关联 |
| 学习笔记 | Markdown 编辑 | notes | /notes | NotesController | studyflow_notes | L2 | NOT_TESTED | 未验证编辑器及关联 |
| 学习笔记 | 图片及附件 | notes | /notes | NotesController | studyflow_notes | L2 | NOT_TESTED | 未验证编辑器及关联 |
| 学习笔记 | 来源关联 | notes | /notes | NotesController | studyflow_notes | L2 | NOT_TESTED | 未验证编辑器及关联 |
| 学习笔记 | AI 总结 | notes | /settings/learning/points | LearningSettingsController | 模型 | L2 | BLOCKED | 无获准测试模型；未验证供应商报文及结果 |
| 学习笔记 | 知识点提炼 | notes | /settings/learning/points | LearningSettingsController | 模型 | L2 | BLOCKED | 无获准测试模型；未验证供应商报文及结果 |
| 学习笔记 | 单篇 Markdown 导出 | notes | /notes/{id}/export | NotesController | studyflow_notes | L3 | PASS | E05；9 字节匹配 |
| 学习笔记 | PDF 与 Word 导出 | notes | 无对应格式 | NotesController | 无 | L0 | NOT_IMPLEMENTED | 不按 Markdown 通过推算 |

## QQ Bot

| 模块 | 功能 | 前端 | API | 后端 | 数据库/外部服务 | 接入等级 | 测试结果 | 问题说明 |
|---|---|---|---|---|---|---|---|---|
| QQ Bot | 机器人列表 | qq-bot | /bots | BotController | studyflow_bots / QQ | L3 | PARTIAL | E09；仅空态，未验证模型名称 |
| QQ Bot | 创建 | qq-bot | /bots | BotController | studyflow_bots / QQ | L3 | BLOCKED | 无授权测试机器人、回调和收件端 |
| QQ Bot | 配置 | qq-bot | /bots | BotController | studyflow_bots / QQ | L3 | BLOCKED | 无授权测试机器人、回调和收件端 |
| QQ Bot | 启动 | qq-bot | /bots | BotController | studyflow_bots / QQ | L3 | BLOCKED | 无授权测试机器人、回调和收件端 |
| QQ Bot | 停止 | qq-bot | /bots | BotController | studyflow_bots / QQ | L3 | BLOCKED | 无授权测试机器人、回调和收件端 |
| QQ Bot | 真实在线状态 | qq-bot | /bots | BotController | studyflow_bots / QQ | L3 | BLOCKED | 无授权测试机器人、回调和收件端 |
| QQ Bot | 心跳 | qq-bot | /bots | BotController | studyflow_bots / QQ | L3 | BLOCKED | 无授权测试机器人、回调和收件端 |
| QQ Bot | QQ 账号绑定 | qq-bot | /users/me/bindings/qq | UserProfileController | studyflow_user_bindings / QQ | L3 | BLOCKED | 无授权测试机器人、回调和收件端 |
| QQ Bot | 申请绑定码 | qq-bot | /users/me/bindings/qq | UserProfileController | studyflow_user_bindings / QQ | L3 | BLOCKED | 无授权测试机器人、回调和收件端 |
| QQ Bot | 验证绑定码 | qq-bot | /users/me/bindings/qq | UserProfileController | studyflow_user_bindings / QQ | L3 | BLOCKED | 无授权测试机器人、回调和收件端 |
| QQ Bot | 私聊接收 | qq-bot | /bots / /qq-bot/callback / /chat/agent | BotController / QqOfficialCallbackController / AgentController | studyflow_bot_messages / studyflow_bot_logs / QQ | L2 | BLOCKED | 无授权测试机器人、回调和收件端；未对平台权限下判断 |
| QQ Bot | 群聊接收 | qq-bot | /bots / /qq-bot/callback / /chat/agent | BotController / QqOfficialCallbackController / AgentController | studyflow_bot_messages / studyflow_bot_logs / QQ | L2 | BLOCKED | 无授权测试机器人、回调和收件端；未对平台权限下判断 |
| QQ Bot | AI 自动回复 | qq-bot | /bots / /qq-bot/callback / /chat/agent | BotController / QqOfficialCallbackController / AgentController | studyflow_bot_messages / studyflow_bot_logs / QQ | L2 | BLOCKED | 无授权测试机器人、回调和收件端；未对平台权限下判断 |
| QQ Bot | 知识库问答 | qq-bot | /bots / /qq-bot/callback / /chat/agent | BotController / QqOfficialCallbackController / AgentController | studyflow_bot_messages / studyflow_bot_logs / QQ | L2 | BLOCKED | 无授权测试机器人、回调和收件端；未对平台权限下判断 |
| QQ Bot | 主动发送与平台回执 | qq-bot | /bots / /qq-bot/callback / /chat/agent | BotController / QqOfficialCallbackController / AgentController | studyflow_bot_messages / studyflow_bot_logs / QQ | L2 | BLOCKED | 无授权测试机器人、回调和收件端；未对平台权限下判断 |
| QQ Bot | 智能体 QQ 工具 | qq-bot | /bots / /qq-bot/callback / /chat/agent | BotController / QqOfficialCallbackController / AgentController | studyflow_bot_messages / studyflow_bot_logs / QQ | L2 | BLOCKED | 无授权测试机器人、回调和收件端；未对平台权限下判断 |
| QQ Bot | 消息记录与去重 | qq-bot | /bots / /qq-bot/callback / /chat/agent | BotController / QqOfficialCallbackController / AgentController | studyflow_bot_messages / studyflow_bot_logs / QQ | L2 | BLOCKED | 无授权测试机器人、回调和收件端；未对平台权限下判断 |
| QQ Bot | 运行日志 | qq-bot | /bots / /qq-bot/callback / /chat/agent | BotController / QqOfficialCallbackController / AgentController | studyflow_bot_messages / studyflow_bot_logs / QQ | L2 | BLOCKED | 无授权测试机器人、回调和收件端；未对平台权限下判断 |
| QQ Bot | 消息统计 | qq-bot | /bots / /qq-bot/callback / /chat/agent | BotController / QqOfficialCallbackController / AgentController | studyflow_bot_messages / studyflow_bot_logs / QQ | L2 | BLOCKED | 无授权测试机器人、回调和收件端；未对平台权限下判断 |
| QQ Bot | 模型名展示 | qq-bot | /bots / /qq-bot/callback / /chat/agent | BotController / QqOfficialCallbackController / AgentController | studyflow_bot_messages / studyflow_bot_logs / QQ | L2 | BLOCKED | 无授权测试机器人、回调和收件端；未对平台权限下判断 |
| QQ Bot | 失败重试 | qq-bot | /bots | BotController | studyflow_bots / QQ | L2 | NOT_TESTED | 未确认自动重试边界 |

## 定时任务

| 模块 | 功能 | 前端 | API | 后端 | 数据库/外部服务 | 接入等级 | 测试结果 | 问题说明 |
|---|---|---|---|---|---|---|---|---|
| 定时任务 | 创建 | tasks → /scheduler | /tasks | ScheduledTaskController | studyflow_scheduled_tasks | L3 | PASS | E10；响应、列表和 SQL；计数另见 B02 |
| 定时任务 | 编辑 | tasks → /scheduler | /tasks | ScheduledTaskController | studyflow_scheduled_tasks | L3 | PASS | E10；响应、列表和 SQL；计数另见 B02 |
| 定时任务 | 删除 | tasks → /scheduler | /tasks | ScheduledTaskController | studyflow_scheduled_tasks | L3 | PASS | E10；响应、列表和 SQL；计数另见 B02 |
| 定时任务 | 启用 | tasks → /scheduler | /tasks | ScheduledTaskController | studyflow_scheduled_tasks | L3 | PASS | E10；响应、列表和 SQL；计数另见 B02 |
| 定时任务 | 暂停 | tasks → /scheduler | /tasks | ScheduledTaskController | studyflow_scheduled_tasks | L3 | PASS | E10；响应、列表和 SQL；计数另见 B02 |
| 定时任务 | 下次执行时间 | tasks → /scheduler | /tasks | ScheduledTaskController | studyflow_scheduled_tasks | L3 | PASS | E10；响应、列表和 SQL；计数另见 B02 |
| 定时任务 | 手动执行 | tasks → /scheduler | /tasks/{id}/run / /tasks/executions | ScheduledTaskController | studyflow_task_execution_logs / studyflow_notifications | L3 | PASS | E11；两次各一条，非外发 |
| 定时任务 | 单次到期 | tasks → /scheduler | /tasks/{id}/run / /tasks/executions | ScheduledTaskController | studyflow_task_execution_logs / studyflow_notifications | L3 | PASS | E11；两次各一条，非外发 |
| 定时任务 | 执行记录 | tasks → /scheduler | /tasks/{id}/run / /tasks/executions | ScheduledTaskController | studyflow_task_execution_logs / studyflow_notifications | L3 | PASS | E11；两次各一条，非外发 |
| 定时任务 | 执行结果 | tasks → /scheduler | /tasks/{id}/run / /tasks/executions | ScheduledTaskController | studyflow_task_execution_logs / studyflow_notifications | L3 | PASS | E11；两次各一条，非外发 |
| 定时任务 | 站内通知关联 | tasks → /scheduler | /tasks/{id}/run / /tasks/executions | ScheduledTaskController | studyflow_task_execution_logs / studyflow_notifications | L3 | PASS | E11；两次各一条，非外发 |
| 定时任务 | 每日调度 | tasks → /scheduler | /tasks/schedule/preview | ScheduledTaskController | Asia/Shanghai | L3 | PARTIAL | E10；仅预览，未等真实周期触发 |
| 定时任务 | 每周调度 | tasks → /scheduler | /tasks/schedule/preview | ScheduledTaskController | Asia/Shanghai | L3 | PARTIAL | E10；仅预览，未等真实周期触发 |
| 定时任务 | Cron 调度 | tasks → /scheduler | /tasks/schedule/preview | ScheduledTaskController | Asia/Shanghai | L3 | PARTIAL | E10；仅预览，未等真实周期触发 |
| 定时任务 | 服务重启恢复 | tasks → /scheduler | /tasks | ScheduledTaskController | studyflow_scheduled_tasks / studyflow_task_instances | L3 | PARTIAL | E11；同 JVM Spring 重建，非进程重启 |
| 定时任务 | 失败重试 | tasks → /scheduler | /tasks/executions | ScheduledTaskController | studyflow_task_instances / studyflow_task_execution_logs | L3 | NOT_TESTED | 未注入失败、未运行多实例 |
| 定时任务 | 多实例幂等与错过补偿 | tasks → /scheduler | /tasks/executions | ScheduledTaskController | studyflow_task_instances / studyflow_task_execution_logs | L3 | NOT_TESTED | 未注入失败、未运行多实例 |
| 定时任务 | AI 自动化 | tasks → /scheduler | /tasks | ScheduledTaskController | studyflow_scheduled_tasks | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果 |
| 定时任务 | 定时发邮件 | tasks → /scheduler | /tasks | ScheduledTaskController | studyflow_scheduled_tasks | L2 | BLOCKED | 无专用测试邮箱及授权收件端；未确认独立任务类型 |
| 定时任务 | QQ 定时提醒 | tasks → /scheduler | /tasks | ScheduledTaskController | studyflow_scheduled_tasks | L3 | BLOCKED | 无授权测试机器人、回调和收件端 |

## 消息中心

| 模块 | 功能 | 前端 | API | 后端 | 数据库/外部服务 | 接入等级 | 测试结果 | 问题说明 |
|---|---|---|---|---|---|---|---|---|
| 消息中心 | 站内接收 | notification | /notifications | NotificationController | studyflow_notifications | L4 | PASS | E12；3 条，含两条任务及一条解析通知 |
| 消息中心 | 未读与顶部角标 | notification | /notifications | NotificationController | studyflow_notifications | L4 | PASS | E12；3 条，含两条任务及一条解析通知 |
| 消息中心 | 定时提醒显示 | notification | /notifications | NotificationController | studyflow_notifications | L4 | PASS | E12；3 条，含两条任务及一条解析通知 |
| 消息中心 | 已读状态 | notification | /notifications | NotificationController | studyflow_notifications | L3 | PASS | E12；3→2→0，删除时间非空 |
| 消息中心 | 单条已读 | notification | /notifications | NotificationController | studyflow_notifications | L3 | PASS | E12；3→2→0，删除时间非空 |
| 消息中心 | 全部已读 | notification | /notifications | NotificationController | studyflow_notifications | L3 | PASS | E12；3→2→0，删除时间非空 |
| 消息中心 | 删除 | notification | /notifications | NotificationController | studyflow_notifications | L3 | PASS | E12；3→2→0，删除时间非空 |
| 消息中心 | 批量删除 | notification | /notifications | NotificationController | studyflow_notifications | L3 | NOT_TESTED | 未操作相应控件 |
| 消息中心 | 分类筛选 | notification | /notifications | NotificationController | studyflow_notifications | L3 | NOT_TESTED | 未操作相应控件 |
| 消息中心 | 消息搜索 | notification | /notifications | NotificationController | studyflow_notifications | L3 | NOT_TESTED | 未操作相应控件 |
| 消息中心 | 详情 | notification | /notifications | NotificationController | studyflow_notifications | L3 | NOT_TESTED | 未操作相应控件 |
| 消息中心 | 跳转 | notification | /notifications | NotificationController | studyflow_notifications | L3 | NOT_TESTED | 未操作相应控件 |
| 消息中心 | 浏览器通知 | notification | 浏览器 | 无 | Notification API | L1 | BLOCKED | 未授权桌面通知 |
| 消息中心 | 实时更新 | notification | /notifications/stream / /notifications | NotificationController | studyflow_notifications | L3 | PARTIAL | E12；样本无重渲染，未验证重连或同事件重放 |
| 消息中心 | 去重 | notification | /notifications/stream / /notifications | NotificationController | studyflow_notifications | L3 | PARTIAL | E12；样本无重渲染，未验证重连或同事件重放 |

## 邮件

| 模块 | 功能 | 前端 | API | 后端 | 数据库/外部服务 | 接入等级 | 测试结果 | 问题说明 |
|---|---|---|---|---|---|---|---|---|
| 邮件 | 邮箱账号配置 | mail | /mail | MailController | studyflow_mail_accounts / studyflow_mail_messages / SMTP / IMAP | L3 | BLOCKED | 无专用测试邮箱及授权收件端；仅访问未配置页 |
| 邮件 | SMTP 连接 | mail | /mail | MailController | studyflow_mail_accounts / studyflow_mail_messages / SMTP / IMAP | L3 | BLOCKED | 无专用测试邮箱及授权收件端；仅访问未配置页 |
| 邮件 | IMAP 连接 | mail | /mail | MailController | studyflow_mail_accounts / studyflow_mail_messages / SMTP / IMAP | L3 | BLOCKED | 无专用测试邮箱及授权收件端；仅访问未配置页 |
| 邮件 | 邮件接收 | mail | /mail | MailController | studyflow_mail_accounts / studyflow_mail_messages / SMTP / IMAP | L3 | BLOCKED | 无专用测试邮箱及授权收件端；仅访问未配置页 |
| 邮件 | 发送 | mail | /mail | MailController | studyflow_mail_accounts / studyflow_mail_messages / SMTP / IMAP | L3 | BLOCKED | 无专用测试邮箱及授权收件端；仅访问未配置页 |
| 邮件 | 附件 | mail | /mail | MailController | studyflow_mail_accounts / studyflow_mail_messages / SMTP / IMAP | L3 | BLOCKED | 无专用测试邮箱及授权收件端；仅访问未配置页 |
| 邮件 | 搜索 | mail | /mail | MailController | studyflow_mail_accounts / studyflow_mail_messages / SMTP / IMAP | L3 | BLOCKED | 无专用测试邮箱及授权收件端；仅访问未配置页 |
| 邮件 | 同步 | mail | /mail | MailController | studyflow_mail_accounts / studyflow_mail_messages / SMTP / IMAP | L3 | BLOCKED | 无专用测试邮箱及授权收件端；仅访问未配置页 |
| 邮件 | 读状态 | mail | /mail | MailController | studyflow_mail_accounts / studyflow_mail_messages / SMTP / IMAP | L3 | BLOCKED | 无专用测试邮箱及授权收件端；仅访问未配置页 |
| 邮件 | 发送记录 | mail | /mail | MailController | studyflow_mail_accounts / studyflow_mail_messages / SMTP / IMAP | L3 | BLOCKED | 无专用测试邮箱及授权收件端；仅访问未配置页 |
| 邮件 | 服务端草稿保存 | mail | 未找到 | 无 | 无 | L0 | NOT_IMPLEMENTED | B08；无相应写路由，删除账号不等于删信 |
| 邮件 | 单封邮件删除 | mail | 未找到 | 无 | 无 | L0 | NOT_IMPLEMENTED | B08；无相应写路由，删除账号不等于删信 |
| 邮件 | 智能体发信 | mail | /mail / /chat/agent / /tasks | MailController / AgentController / ScheduledTaskController | agent_mail_dispatch / SMTP | L2 | BLOCKED | 无专用测试邮箱及授权收件端；未证实调度及重试完整链路 |
| 邮件 | 定时发送 | mail | /mail / /chat/agent / /tasks | MailController / AgentController / ScheduledTaskController | agent_mail_dispatch / SMTP | L2 | BLOCKED | 无专用测试邮箱及授权收件端；未证实调度及重试完整链路 |
| 邮件 | 失败重试 | mail | /mail / /chat/agent / /tasks | MailController / AgentController / ScheduledTaskController | agent_mail_dispatch / SMTP | L2 | BLOCKED | 无专用测试邮箱及授权收件端；未证实调度及重试完整链路 |

## 模型服务

| 模块 | 功能 | 前端 | API | 后端 | 数据库/外部服务 | 接入等级 | 测试结果 | 问题说明 |
|---|---|---|---|---|---|---|---|---|
| 模型服务 | 供应商首屏空态 | provider | /ai/providers / /ai/models | ProviderController / ModelController | ai_providers / ai_models / ai_model_test_logs | L4 | PASS | E09；新用户 0，不代表已配置状态 |
| 模型服务 | 创建供应商 | provider | /ai/providers / /ai/models | ProviderController / ModelController | ai_providers / ai_models / ai_model_test_logs | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果 |
| 模型服务 | API Key 配置 | provider | /ai/providers / /ai/models | ProviderController / ModelController | ai_providers / ai_models / ai_model_test_logs | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果 |
| 模型服务 | Base URL 配置 | provider | /ai/providers / /ai/models | ProviderController / ModelController | ai_providers / ai_models / ai_model_test_logs | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果 |
| 模型服务 | 获取模型列表 | provider | /ai/providers / /ai/models | ProviderController / ModelController | ai_providers / ai_models / ai_model_test_logs | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果 |
| 模型服务 | 启用停用 | provider | /ai/providers / /ai/models | ProviderController / ModelController | ai_providers / ai_models / ai_model_test_logs | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果 |
| 模型服务 | 连接测试 | provider | /ai/providers / /ai/models | ProviderController / ModelController | ai_providers / ai_models / ai_model_test_logs | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果 |
| 模型服务 | Chat Completions | provider | /ai/models / /chat / /ai/images | ModelController / ChatController / ImageController | 上游供应商 / ai_model_test_logs | L2 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；配置或适配层不代表全部协议可用 |
| 模型服务 | Responses | provider | /ai/models / /chat / /ai/images | ModelController / ChatController / ImageController | 上游供应商 / ai_model_test_logs | L2 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；配置或适配层不代表全部协议可用 |
| 模型服务 | 流式输出 | provider | /ai/models / /chat / /ai/images | ModelController / ChatController / ImageController | 上游供应商 / ai_model_test_logs | L2 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；配置或适配层不代表全部协议可用 |
| 模型服务 | 工具调用 | provider | /ai/models / /chat / /ai/images | ModelController / ChatController / ImageController | 上游供应商 / ai_model_test_logs | L2 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；配置或适配层不代表全部协议可用 |
| 模型服务 | 结构化输出 | provider | /ai/models / /chat / /ai/images | ModelController / ChatController / ImageController | 上游供应商 / ai_model_test_logs | L2 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；配置或适配层不代表全部协议可用 |
| 模型服务 | 思考强度 | provider | /ai/models / /chat / /ai/images | ModelController / ChatController / ImageController | 上游供应商 / ai_model_test_logs | L2 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；配置或适配层不代表全部协议可用 |
| 模型服务 | 多模态输入 | provider | /ai/models / /chat / /ai/images | ModelController / ChatController / ImageController | 上游供应商 / ai_model_test_logs | L2 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；配置或适配层不代表全部协议可用 |
| 模型服务 | Embedding | provider | /ai/models / /chat / /ai/images | ModelController / ChatController / ImageController | 上游供应商 / ai_model_test_logs | L2 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；配置或适配层不代表全部协议可用 |
| 模型服务 | Rerank | provider | /ai/models / /chat / /ai/images | ModelController / ChatController / ImageController | 上游供应商 / ai_model_test_logs | L2 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；配置或适配层不代表全部协议可用 |
| 模型服务 | ASR | provider | /ai/models / /chat / /ai/images | ModelController / ChatController / ImageController | 上游供应商 / ai_model_test_logs | L2 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；配置或适配层不代表全部协议可用 |
| 模型服务 | 图片生成 | provider | /ai/models / /chat / /ai/images | ModelController / ChatController / ImageController | 上游供应商 / ai_model_test_logs | L2 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；配置或适配层不代表全部协议可用 |
| 模型服务 | 异常处理 | provider | /ai/models / /chat / /ai/images | ModelController / ChatController / ImageController | 上游供应商 / ai_model_test_logs | L2 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；配置或适配层不代表全部协议可用 |
| 模型服务 | 请求超时 | provider | /ai/models / /chat / /ai/images | ModelController / ChatController / ImageController | 上游供应商 / ai_model_test_logs | L2 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；配置或适配层不代表全部协议可用 |
| 模型服务 | 重试机制 | provider | /ai/models / /chat / /ai/images | ModelController / ChatController / ImageController | 上游供应商 / ai_model_test_logs | L2 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；配置或适配层不代表全部协议可用 |
| 模型服务 | 模型使用记录 | provider | /ai/models / /chat / /ai/images | ModelController / ChatController / ImageController | 上游供应商 / ai_model_test_logs | L2 | BLOCKED | 无获准测试模型；未验证供应商报文及结果；配置或适配层不代表全部协议可用 |
| 模型服务 | OCR 模型联动 | provider | /ocr/engines | 无 | 无 | L1 | NOT_IMPLEMENTED | B01；识别业务没有可用服务端入口 |

## 系统设置

| 模块 | 功能 | 前端 | API | 后端 | 数据库/外部服务 | 接入等级 | 测试结果 | 问题说明 |
|---|---|---|---|---|---|---|---|---|
| 系统设置 | 通用设置 | settings | 本机；城市见设置验证矩阵 | 城市例外，其余无独立后端 | 浏览器；城市对应 studyflow_user_preferences | L1 | NOT_TESTED | 通用本机偏好不等于账号同步；城市仅静态核线 |
| 系统设置 | 外观 | settings | 本机 | 无独立后端 | 浏览器 studyflow.ui-settings.v1 | L1 | NOT_TESTED | 本地偏好，不等于账号同步 |
| 系统设置 | 设置文件导入导出 | settings | 本机 | 无独立后端 | 浏览器 | L1 | NOT_TESTED | 本地偏好，不等于账号同步 |
| 系统设置 | 本地缓存清理 | settings | 本机 | 无独立后端 | 浏览器 | L1 | NOT_TESTED | 本地偏好，不等于账号同步 |
| 系统设置 | 模型偏好 | settings | /ai/models/preferences | ModelController | ai_user_preferences | L3 | BLOCKED | GET 200；未修改，无获准测试模型验证业务效果 |
| 系统设置 | 对话偏好写入与重登 | settings | /settings/chat | ChatSettingsController | studyflow_user_preferences | L3 | PASS | E02；两字段，非业务生效 |
| 系统设置 | 自动会话标题 | settings | /settings/chat | ChatSettingsController | studyflow_user_preferences | L2 | PARTIAL | B07；已落库，实际策略未接入 |
| 系统设置 | 上下文策略 | settings | /settings/chat | ChatSettingsController | studyflow_user_preferences | L2 | PARTIAL | B07；已落库，实际策略未接入 |
| 系统设置 | 默认流式开关 | settings | /settings/chat | ChatSettingsController | studyflow_user_preferences | L2 | NOT_TESTED | B07；仍统一 SSE，未改此字段 |
| 系统设置 | 联网搜索设置 | settings | /chat/tools/search | ChatController | chat_tool_settings | L3 | BLOCKED | 无获准测试模型；未验证供应商报文及结果 |
| 系统设置 | 学习偏好每日目标 | settings | /settings/learning | LearningSettingsController | studyflow_user_preferences | L4 | PASS | E02；保存、刷新、重登、工作台目标 |
| 系统设置 | 旧版本写入冲突 | settings | /settings/learning | LearningSettingsController | studyflow_user_preferences | L3 | PASS | E02；409 保留 95，提示 UI 未测 |
| 系统设置 | AI 教学方式 | settings | /settings/learning | LearningSettingsController | studyflow_user_preferences | L3 | NOT_TESTED | 只读默认值，未变更或验证消费 |
| 系统设置 | 总结详细程度 | settings | /settings/learning | LearningSettingsController | studyflow_user_preferences | L3 | NOT_TESTED | 只读默认值，未变更或验证消费 |
| 系统设置 | 知识点格式 | settings | /settings/learning | LearningSettingsController | studyflow_user_preferences | L3 | NOT_TESTED | 只读默认值，未变更或验证消费 |
| 系统设置 | 复习时间 | settings | /settings/learning | LearningSettingsController | studyflow_user_preferences | L3 | NOT_TESTED | 只读默认值，未变更或验证消费 |
| 系统设置 | 自动生成知识点 | settings | /settings/learning | LearningSettingsController | studyflow_user_preferences | L3 | NOT_TESTED | 只读默认值，未变更或验证消费 |
| 系统设置 | 自动复习建议 | settings | /settings/learning | LearningSettingsController | studyflow_user_preferences | L3 | NOT_TESTED | 只读默认值，未变更或验证消费 |
| 系统设置 | 个性化记忆 | settings | /settings/learning | LearningSettingsController | studyflow_user_preferences | L3 | NOT_TESTED | 只读默认值，未变更或验证消费 |
| 系统设置 | 通知设置 | settings | /notification-preferences | PreferenceController / PreferenceMapper | studyflow_user_preferences | L3 | NOT_TESTED | GET 200；未修改偏好 |
| 系统设置 | 麦克风权限 | settings | 本机 | 无独立后端 | 浏览器 | L1 | BLOCKED | 未变更系统授权 |
| 系统设置 | 摄像头权限 | settings | 本机 | 无独立后端 | 浏览器 | L1 | BLOCKED | 未变更系统授权 |
| 系统设置 | 浏览器通知权限 | settings | 本机 | 无独立后端 | 浏览器 | L1 | BLOCKED | 未变更系统授权 |
| 系统设置 | 设备管理入口 | settings | 此处未调用 | 见个人中心与笔记 | 不适用 | L0 | NOT_IMPLEMENTED | B09；设置页禁用，不代表底层全部缺失 |
| 系统设置 | 改密入口 | settings | 此处未调用 | 见个人中心与笔记 | 不适用 | L0 | NOT_IMPLEMENTED | B09；设置页禁用，不代表底层全部缺失 |
| 系统设置 | 聊天记录导出入口 | settings | 此处未调用 | 见个人中心 | 不适用 | L0 | NOT_IMPLEMENTED | B09；设置入口未接，聊天导出实际产物未验收 |
| 系统设置 | 笔记导出入口 | settings | 此处未调用 | 见个人中心与笔记 | 不适用 | L0 | NOT_IMPLEMENTED | B09；设置入口未接，单篇 Markdown 与个人笔记 JSON 已分别实测 |
| 系统设置 | 隐私说明 | settings | 未发布 | 无 | 无 | L0 | NOT_IMPLEMENTED | B11；占位或提示 |
| 系统设置 | 开源许可 | settings | 未发布 | 无 | 无 | L0 | NOT_IMPLEMENTED | B11；占位或提示 |
| 系统设置 | 更新日志 | settings | 未发布 | 无 | 无 | L0 | NOT_IMPLEMENTED | B11；占位或提示 |

### 设置验证矩阵（补充证据，不重复计数）

覆盖上表 30 项；同证据的设置合并展示，通用设置中的城市单列。**实测**表示本轮实际操作或读取；**静态**表示只核源码或入口；**未测**表示未执行该步骤；**受阻**表示缺外部依赖、授权或可用流程；**不适用**表示没有该环节。默认值读取、GET 200 或保存成功都不等于功能生效。动态证据见 [E02 与 E09](E2E_TEST_REPORT.md)，缺口见 [B07、B09、B11](BUG_REPORT.md)。

| 设置或断言 | UI 修改 | 保存请求 | 后端接收 | SQL 持久化 | 页面刷新 | 重新登录 | 业务影响 | 失败提示 |
|---|---|---|---|---|---|---|---|---|
| 通用与外观：落地页、天气开关和单位等 | 静态：本机控件 | 不适用：本机存储 | 不适用 | 不适用 | 未测 | 未测：非账户同步 | 静态：`studyflow.ui-settings.v1`；未对照改值效果 | 未测 |
| 通用：天气城市 | 静态：城市选择控件 | 静态：定位 API | 静态：城市保存与查询 | 静态：`UserLocationPreference`；未实写 | 未测 | 未测 | 未测切换后天气 | 未测 |
| 设置文件导入导出、本地缓存清理 | 静态：本机操作 | 不适用 | 不适用 | 不适用 | 未测 | 未测 | 未测导入、产物与清理范围 | 未测 |
| 模型偏好 | 静态：有入口 | 未测写入；实测 GET 200 | 实测读取；未测接收写入 | 静态：`ai_user_preferences` | 未测 | 未测 | 受阻：无获准模型 | 未测 |
| 对话偏好写入与重登、自动会话标题、上下文策略 | 未测 UI 改值 | 实测 API PUT：`autoTitle=false`、`contextStrategy=recent` | 实测接受写入 | 实测值一致 | 未测刷新 | 实测重登 GET 一致 | 静态：标题仍截首条，上下文最多 12 轮；真实模型 A/B 受阻 | 未测 |
| 默认流式开关 | 静态：有控件 | 未改该字段 | 未测该字段变更 | 未测该字段改值落库 | 未测 | 未测 | 静态：正常路径仍走 SSE；未做开关对照 | 未测 |
| 联网搜索设置 | 静态：有入口 | 未测 | 未测 | 静态：`chat_tool_settings` | 未测 | 未测 | 受阻：未配置获准搜索及模型 | 未测 |
| 每日学习目标 | 实测 `60 → 95` | 实测浏览器保存 | 实测新值可读 | 实测 `95`，修订号 `1` | 实测保留 `95` | 实测重登 GET 为 `95` | 实测工作台 `targetMinutes=95` | 成功场景不适用；冲突见下行 |
| 学习偏好旧版本写入冲突 | 未测 UI 冲突 | 实测 API 用旧修订号写 `80` | 实测拒绝 `409 LEARNING_CHANGED` | 实测保留 `95`，未覆盖 | 未单测冲突后刷新 | 未单测冲突后重登 | 实测旧写入未影响目标值 | 实测 API 错误码；UI 提示未测 |
| AI 教学方式、总结详细程度、知识点格式、复习时间、自动生成知识点、自动复习建议、个性化记忆 | 实测读取默认值，未改值 | 未测写入 | 未测写入 | 未测改值持久化 | 未测改值 | 未测改值 | 未测改值消费 | 未测 |
| 通知设置 | 静态：有入口 | 未测写入；实测 GET 200 | 实测读取；未测接收写入 | 静态：通知字段；未实写 | 未测 | 未测 | 未测改值；默认站内通知通过不等于偏好生效 | 未测 |
| 麦克风、摄像头和浏览器通知权限 | 受阻：未变更授权 | 不适用：浏览器权限 | 不适用 | 不适用 | 未测 | 未测 | 受阻：未验证授权变化 | 未测 |
| 设备管理、改密、聊天记录导出、笔记导出入口 | 静态：禁用 | 不适用：未接线 | 不适用：指本入口 | 不适用：指本入口 | 不适用 | 不适用 | 入口不能操作；另有会话列表、改密、单篇 Markdown 及个人笔记 JSON 实证；聊天导出未验收 | 静态：占位，未测错误流程 |
| 隐私说明、开源许可、更新日志 | 静态：占位 | 不适用 | 不适用 | 不适用 | 不适用 | 不适用 | 没有可验收的内容入口 | 不适用 |

七项学习偏好读取的默认值按矩阵中的顺序为 `step-by-step`、`balanced`、`outline`、`20:00`、`false`、`true`、`false`。

静态路由与存储补充：

- 通知设置：`GET/PUT /api/notification-preferences`，以及 `PATCH` 下的 `channels`、`events`、`quiet-hours`。`notification/controller/PreferenceController.java` 和 `notification/mapper/PreferenceMapper.java` 映射 `studyflow_user_preferences` 中的 `notification_enabled`、`email_notification`、`qq_notification`、`notification_options`。
- 天气城市：`WeatherPreferences.vue`、`settings.store.ts` 通过 `locationApi` 调 `POST /api/location/manual` 或 `POST /api/location/reverse-geocode/save`，用 `GET /api/location/current` 读取。`UserLocationPreference` 对应 `studyflow_user_preferences`，不同于本机天气开关和单位。
