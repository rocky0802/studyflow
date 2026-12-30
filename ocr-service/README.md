# StudyFlow OCR

浏览器 → Spring Boot（登录、文件及结果归属）→ 127.0.0.1:8765（RapidOCR + ONNX Runtime CPU）。
检测和识别都指定 PP-OCRv6 Small。支持通用文字、手写笔记和中英文混排。
运行时图片留在部署机器上。首次加载缺失的权重时需要联网，模型放在 Python 环境中。

## Windows 本地运行

在仓库根目录打开 PowerShell，使用 Python 3.11。首次安装执行前两行，以后只需执行第三行。

```powershell
python -m venv .\ocr-service\.venv
.\ocr-service\.venv\Scripts\python.exe -m pip install -r .\ocr-service\requirements.txt
.\ocr-service\.venv\Scripts\python.exe -m uvicorn app:app --app-dir .\ocr-service --host 127.0.0.1 --port 8765
```

在另两个终端按根目录 README 启动后端和前端。更换端口时同步设置后端 OCR_PORT 和 uvicorn 的 --port。
服务只监听本机，保持单进程。可访问 http://127.0.0.1:8765/health 检查模型是否加载。
登录 /ocr，根据图片选择「通用文字」或「手写笔记」，使用 PP-OCRv6 Small 上传并识别。
用教材照片、课件截图和中英文混排样本检查漏行、错字、数字及文字框位置。
不要把个人图片、模型、虚拟环境或 .env 提交到 Git。

## 接口与限制

- GET /api/ocr/capabilities 根据本机服务的健康状态返回可用引擎。
- POST /api/ocr/files 接收 multipart 字段 file，返回一次性文件 ID。上传有效期 2 分钟。
- POST /api/ocr/tasks 使用 fileId、engineId、language 和 mode 同步执行识别。失败时重新提交图片。
- GET /api/ocr/tasks/{id} 和 GET /api/ocr/tasks/{id}/result 分别读取任务和结果。均使用当前用户身份。
- JPEG、PNG、WebP，每张最多 5 MiB、1600 万像素。前端按顺序处理批量图片；引擎忙时稍后重试。
- 单实例内存缓存，最多 12 份待处理图片和 100 份临时结果，结果有效期 10 分钟，每分钟清理。页面关闭前请复制或导出。
- 暂不支持持久化历史、服务端编辑、公式或表格结构。

## 跨页与双栏

在图片预览工具栏开启「分栏」，把竖线拖到书脊或栏间空白处。聚焦滑块后可用左右键每次移动 1%。
每张图单独设置，范围为 5% 到 95%。旋转、应用新裁剪或恢复原图会清除分隔线。
发起识别时按编辑后图片的宽度计算切点。单栏、横跨两栏的表格和笔记建议关闭分栏。
前端将可选的 splitRatio 传给 POST /api/ocr/tasks，后端转为本机 /recognize 的 split_ratio 参数。
识别顺序先左后右，返回的文字框坐标相对于完整的编辑后图片。仍按整图检查像素和大小。

## 手写笔记

请先把页面旋转到正向，再选择「手写笔记」。这一模式用原图和较小尺度各识别一次，
按文字框重叠情况补行或去重，对可疑数字局部重读。修正过的数字和尚难区分的符号会在
「识别分块与置信度」里标成「待核对」，点对应条目可回看原图。它沿用同一个 CPU 模型，
通常比通用文字模式慢一些。书写潦草、贴在横线上的字符和手写表格仍需校对。
