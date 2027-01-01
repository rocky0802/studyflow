FROM python:3.13-slim
WORKDIR /app
RUN apt-get update && apt-get install -y --no-install-recommends libgomp1 \
    && rm -rf /var/lib/apt/lists/*
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY app.py handwriting.py ./
RUN python -c "import app"
USER 65534:65534
RUN python -c "import app"
HEALTHCHECK --interval=30s --timeout=3s --start-period=45s CMD python -c "from urllib.request import urlopen; urlopen('http://127.0.0.1:8765/health',timeout=2)"
CMD ["python","-m","uvicorn","app:app","--host","127.0.0.1","--port","8765","--no-access-log"]
