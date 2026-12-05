# Download All — Web Desktop (Self-Hosted / Docker)

Phiên bản Web dành cho máy tính (Desktop) & triển khai Self-Hosted trên Docker / VPS / mạng LAN, đồng bộ tính năng và giao diện với **Download All Android**.

## Tính năng chính
- **Tải Video, Nhạc & Ảnh đa nền tảng:** Hỗ trợ YouTube, TikTok, Facebook, Instagram, Threads, X và hơn 1.000 trang web khác qua `yt-dlp` + `FFmpeg` + `aria2c`.
- **Tìm kiếm trực tiếp YouTube & TikTok:** Tìm kiếm, phân trang (*Tải thêm*), xem trước hoặc tải ngay không cần chuyển tab.
- **Xem trước trực tuyến (Online Preview):** Phát thử Video/Nhạc ngay trên web qua proxy an toàn, hỗ trợ chỉnh tốc độ phát (`0.5x – 2.0x`).
- **Tùy chọn chất lượng & Hi-Fi Boost:** Chọn độ phân giải (4K / 2K / 1080p / 720p / 480p), bật **Hi-Fi Boost** (chuẩn hóa âm lượng & nâng AAC 256kbps), tải nhạc Opus / MP3 320k / M4A / FLAC, tải Playlist.
- **Tiến trình tải Real-time (SSE):** Theo dõi phần trăm, tốc độ, thời gian còn lại, hỗ trợ tải song song nhiều luồng và hủy tác vụ.
- **Thư viện & Trình phát tích hợp:** Quản lý Video / Nhạc / Ảnh đã tải, phát Video/Ảnh trong modal, nghe nhạc liên tục với thanh Mini Player phía dưới, tải tệp về máy tính 1 chạm (hoặc bật tự động tải về trình duyệt).
- **Quản lý Cookie & Cập nhật `yt-dlp` 1 chạm:** Tải lên hoặc dán nội dung `cookies.txt` trực tiếp trên web, cập nhật `yt-dlp` trong mục Cài đặt.
- **Bảo vệ bằng mật khẩu (tùy chọn):** Bật `DOWNLOAD_ALL_PASSWORD` khi triển khai lên VPS public.

---

## Cách 1: Deploy lên Vercel (1 click từ GitHub)

1. Vào **Vercel Dashboard** → **Add New Project** → chọn repo `Download-All`.
2. Ở mục **Root Directory**, chọn **`web`**.
3. (Tùy chọn) Thêm biến môi trường `DOWNLOAD_ALL_PASSWORD` nếu muốn đặt mật khẩu truy cập.
4. Bấm **Deploy**.

> **Lưu ý trên Vercel Serverless:** Vercel tự động chạy ở chế độ **Tải trực tiếp** (phân tích link, tìm kiếm YouTube/TikTok, xem trước online, tải TikTok HD không logo / video MP4 / nhạc / ảnh thẳng về trình duyệt). Vì Vercel không có `FFmpeg` và ổ đĩa cố định, nếu sau này bạn muốn ghép video 4K DASH hoặc lưu thư viện trên server, có thể dùng Docker ở mục bên dưới (Render / Railway / VPS).

---

## Cách 2: Chạy bằng Docker Compose (Full FFmpeg + 4K + Thư viện server)

```bash
cd web
cp .env.example .env
# (Tùy chọn) Mở .env để đặt DOWNLOAD_ALL_PASSWORD nếu chạy trên VPS public
docker compose up -d --build
```

Sau đó mở trình duyệt tại:
- Máy cục bộ: `http://localhost:8080`
- Thiết bị khác trong mạng LAN: `http://<IP-máy-chủ>:8080`

Tệp tải về được lưu bền vững tại:
- `web/downloads/Video`
- `web/downloads/Music`
- `web/downloads/Images`

Cookie và cấu hình được lưu tại `web/data/`.

---

## Cách 2: Chạy trực tiếp bằng Python (không dùng Docker)

Yêu cầu: Python 3.10+, `ffmpeg` (và tùy chọn `aria2c`) đã có trong `PATH`.

```bash
cd web
python -m venv .venv
# Windows: .venv\Scripts\activate
# Linux/macOS: source .venv/bin/activate
pip install -r requirements.txt
uvicorn backend.main:app --host 0.0.0.0 --port 8080
```

---

## Lưu ý khi triển khai lên VPS / Reverse Proxy (Nginx / Caddy)
Nếu đặt sau Nginx, hãy tắt buffering cho đường dẫn SSE `/api/downloads/events` để thanh tiến trình cập nhật mượt theo thời gian thực:

```nginx
location /api/downloads/events {
    proxy_pass http://127.0.0.1:8080;
    proxy_buffering off;
    proxy_cache off;
    proxy_read_timeout 3600s;
}
```
