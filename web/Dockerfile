FROM python:3.12-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    DOWNLOAD_ALL_DATA_DIR=/app/data \
    DOWNLOAD_ALL_DOWNLOADS_DIR=/app/downloads

WORKDIR /app

# Install FFmpeg, aria2c (multi-threaded downloader) and curl for healthcheck
RUN apt-get update \
    && apt-get install -y --no-install-recommends ffmpeg aria2 curl ca-certificates \
    && rm -rf /var/lib/apt/lists/*

COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

COPY backend ./backend
COPY frontend ./frontend

RUN mkdir -p /app/data /app/downloads/Video /app/downloads/Music /app/downloads/Images

EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
    CMD curl -fsS http://127.0.0.1:8080/api/health || exit 1

CMD ["uvicorn", "backend.main:app", "--host", "0.0.0.0", "--port", "8080"]
