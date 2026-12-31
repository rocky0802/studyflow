# 团队 OCR 迁移复验

2026-12-31，全项目验收附录。**核心算法已接入；不能判为功能完全等价，也未完成六模式实机验收。** 本页是本轮证据，保留 [上轮逐项路径与协议对照](../OCR-INTEGRATION-REPORT.md) 和 [启动、部署与贡献说明](../ocr-integration.md)。下文 O 编号为 [总报告](FULL-TEST-REPORT.md) 同名用例的补充，不重复计数。

## 来源与实现

只读源目录 `F:\学习\全国大学生软件创新大赛\studyflow-feature-ocr\studyflow-feature-ocr`，目标为 `F:\学习\全国大学生软件创新大赛\studyflow`。路径均相对各自根；`P` = `ocr-service`，`F` = `frontend/src/modules/ocr`，`J` = `backend/src/main/java/com/studyflow/ocr`，`D` = `backend/src/main/resources/db/migration`。

|原功能|原路径|目标路径|迁移结论|证据|
|---|---|---|---|---|
|PP-OCRv6 Small CPU，EXIF、左右栏与坐标还原|P/app.py|P/app.py、J/LocalOcrClient.java|保留，增加启动自检|O-01、O-03；分栏实测，带 EXIF 实拍未测|
|手写 1.0/0.78 双尺度、去重、数字复读、标记|P/handwriting.py|P/handwriting.py、F/components/OcrResultPanel.vue|保留，限制候选批量和内存|O-04；真实手稿 O-05|
|本地识别、语言和服务状态|J/OcrClient.java、J/OcrService.java|J/LocalOcrClient.java、J/OcrService.java、J/OcrWorker.java|Java 经 HTTP 调用 FastAPI 而非只有 Vue；本机只通用/手写和 zh-en|O-01、O-07；健康与识别不是同一证明|
|上传、处理和保留|J/OcrController.java、J/OcrService.java|同名入口、J/OcrRepository.java、D/V46__ocr_workspace.sql、D/V49__ocr_column_split.sql|原 5 MiB multipart、同步、一次性文件和短时 Map 被二进制、异步任务及持久化替代；非旧客户端兼容|O-02、O-08、O-09，原端无等价业务表|
|选图、粘贴、拖放、相机入口和裁剪旋转、手动分栏|F/components/OcrImageEditor.vue、F/composables/useOcrWorkspace.ts|同路径、F/utils/image.utils.ts|主工作台复用，仍非独立相机取景器|O-03、O-10|
|队列与批量容量|F/utils/image.utils.ts、J/OcrService.java|同路径|原 20，现 10，两端一致但不等价|O-02，未提高资源上限|
|公式、表格、试题、文档界面|F/types/ocr.types.ts、F/components/OcrResultPanel.vue|同路径、J/OcrRecognition.java|原服务没有四个专用引擎；主项目使用视觉模型的不同提示和解析器|O-06、O-11 至 O-14|
|校对、导出、历史、笔记、知识库、对话|F/components、F/utils|F/components、F/api/ocr.api.ts、J/OcrRepository.java|主项目补后端并复用既有业务，不新建笔记或对话系统|O-08、O-15；知识库 PARSED 非 READY|
|测试与运行配置|P/requirements.txt、P/README.md、原 Java/前端单测|P/requirements.txt、backend/.env.example、P/Dockerfile、frontend/tests/ocr-browser.mjs、后端 OCR 测试|没有移入团队 .git、缓存或第二套 Java 服务；接口别名共用控制器|O-01、O-09；MySQL 及容器仍阻塞|

源 `app.py` SHA256 `D121C8DD34F7F191298D6870F3259F8A0D94327EB9CDF07269A2DC023A3B104C`，`handwriting.py` `95DEA8144A3FA3561EFC84BAD448CDFE7907FD7437C5B671800AAD9F6EB973DA`，与先前审计源一致；不表示目标代码逐字相同。双方 `P/requirements.txt` 均为 `C6C95F0F63D8F102390DB71CCCBDED834B93F269A92508A9D400DBE99CD4C478`，`frontend/package-lock.json` 均为 `4C53BA9C0C3C2207F7106601E5D693D50087A294874CB6E0F2B03521AA9CB016`。本轮未新增运行依赖。团队贡献包括本机服务、分栏、手写后处理与交互。第三方框架、权重及 NOTICE 的归属见集成说明第 10 节；未获得对外发布授权凭据。

## 实测分层

`frontend/tests/ocr-browser.mjs` 指定本机 Java、`OCR_PYTHON` 指向 `ocr-service/.venv/Scripts/python.exe`。脚本自启隔离 Chrome、Vite、可执行 JAR、内存 H2、回环模型替身、真实 Python/ONNX。运行 `/health` 自检后执行 `/recognize`。位图由 Canvas 真实编码，不是用户手稿或摄像头实拍。`test_handwriting` 的候选投票为受控单测，不作为识别准确率。

|输入和动作|实际输出或断言|判定|
|---|---|---|
|双栏 PNG 1100×350，51% 分栏，裁剪后恢复|左栏裁剪 528×297 不含右栏，恢复后中英文、右栏框、置信度通过|PASS，LOCAL GENERAL|
|中文 JPEG，英文 WebP|`学习笔记`、`StudyFlow English`|PASS，LOCAL GENERAL|
|印刷双栏走手写路径|结果含 English，切回通用能恢复方向分类和 0.5 阈值|PASS 管线；BLOCKED 真笔迹|
|公式 PNG|`x + 1 = 42`，普通字符，无 LaTeX|PASS 通用；BLOCKED 真实 FORMULA|
|表格 PNG|`Unit\nLabel\n42\nValue`，不表示恢复了行列|PASS 通用；BLOCKED 真实 TABLE|
|试题 PNG|`1. What is 4 + 6?\nA.10\nB.12`|PASS 通用；BLOCKED 真实 QUESTION|
|文档 PNG|`Course Notes\nStudyFlow 2026`|PASS 通用；BLOCKED 真实 DOCUMENT|
|空白、损坏、20 MiB + 1 字节|OCR_NO_TEXT、400、413，均无成功记录|PASS|
|远端替身|图像 Base64、模式提示、Markdown 标题、MathML、表格单元格、题干、空结构拒绝|PASS 仅传输与处理；不代表 New API|

模型列表不是 OCR 证明。按用户、配置版本、策略、模式和语言隔离未验证、检测中、已验证、不支持、检测失败；错答不授予通过，明确拒图不同于普通 400，另测 401、额度、超时、取消、手动重试。手写不自动签发验证。十种 AI 整理操作逐项验证请求带原文、指令不同及 SSE 展示，包含纠错、排版、去换行、知识点、课堂笔记、摘要、复习提纲、公式解释、练习和 Markdown；不是答案效果测试。

浏览器实际保存后回读来源与笔记，导入个人库后检查分块，跳转对话为草稿而非已发送；这些联动的正文来自协议夹具。真实本地识别另测个人中心去重和删除归零、选区生成任务草稿。未测试物理摄像头、系统剪贴板权限、EXIF 实拍、真机自测、真实向量索引或高并发。未做运行时全仓死代码覆盖率分析。**不批准以六模式全功能宣传或上线。**
