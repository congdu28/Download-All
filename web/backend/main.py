import asyncio
import hashlib
import hmac
import json
import secrets
from contextlib import asynccontextmanager
from typing import Optional

import httpx
import yt_dlp
from fastapi import Depends, FastAPI, File, HTTPException, Query, Request, Response, UploadFile
from fastapi.responses import FileResponse, JSONResponse, StreamingResponse
from fastapi.staticfiles import StaticFiles

from .config import (
    ACCESS_PASSWORD,
    APP_VERSION,
    COOKIES_FILE,
    DESKTOP_UA,
    FRONTEND_DIR,
    IS_VERCEL,
    MAX_CONCURRENT_DOWNLOADS,
    ensure_directories,
    is_safe_web_url,
    verify_download_token,
)
from .engine import download_manager, has_aria2c, has_ffmpeg, update_yt_dlp_core
from .library import decode_file_id, delete_library_file, get_storage_stats, list_library
from .models import (
    AuthLoginRequest,
    CookieTextRequest,
    DownloadRequest,
    EngineInfoResponse,
    PreviewRequest,
    SearchRequest,
    StreamPreviewRequest,
)
from .preview import (
    fetch_link_metadata,
    resolve_direct_download,
    resolve_preview_stream,
    stream_store,
)
from .search import search_media

SESSION_COOKIE_NAME = "da_session"
_SESSION_SECRET = secrets.token_hex(32)


def _make_session_token() -> str:
    return hmac.new(_SESSION_SECRET.encode(), ACCESS_PASSWORD.encode(), hashlib.sha256).hexdigest()


def _is_authenticated(request: Request) -> bool:
    if not ACCESS_PASSWORD:
        return True
    cookie_val = request.cookies.get(SESSION_COOKIE_NAME, "")
    header_val = request.headers.get("X-Access-Token", "")
    expected = _make_session_token()
    if cookie_val and hmac.compare_digest(cookie_val, expected):
        return True
    if header_val and hmac.compare_digest(header_val, ACCESS_PASSWORD):
        return True
    return False


def require_auth(request: Request) -> None:
    if not _is_authenticated(request):
        raise HTTPException(status_code=401, detail="Yêu cầu đăng nhập mật khẩu truy cập.")


@asynccontextmanager
async def lifespan(_app: FastAPI):
    ensure_directories()
    download_manager.bind_loop(asyncio.get_running_loop())
    yield


app = FastAPI(title="Download All Web", version=APP_VERSION, lifespan=lifespan)


# ─── Health & Auth ───────────────────────────────────────────────────────────

@app.get("/api/health")
async def health():
    return {"status": "ok", "version": APP_VERSION}


@app.get("/api/auth/status")
async def auth_status(request: Request):
    return {
        "auth_required": bool(ACCESS_PASSWORD),
        "authenticated": _is_authenticated(request),
    }


@app.post("/api/auth/login")
async def auth_login(body: AuthLoginRequest, response: Response):
    if not ACCESS_PASSWORD:
        return {"authenticated": True}
    if not hmac.compare_digest(body.password.strip(), ACCESS_PASSWORD):
        raise HTTPException(status_code=401, detail="Mật khẩu không chính xác.")
    response.set_cookie(
        key=SESSION_COOKIE_NAME,
        value=_make_session_token(),
        httponly=True,
        samesite="lax",
        max_age=60 * 60 * 24 * 30,
    )
    return {"authenticated": True}


@app.post("/api/auth/logout")
async def auth_logout(response: Response):
    response.delete_cookie(SESSION_COOKIE_NAME)
    return {"authenticated": False}


# ─── System / Settings / Cookies ─────────────────────────────────────────────

@app.get("/api/info", response_model=EngineInfoResponse, dependencies=[Depends(require_auth)])
async def get_engine_info():
    has_ck = COOKIES_FILE.exists() and COOKIES_FILE.stat().st_size > 0
    ck_size = COOKIES_FILE.stat().st_size if has_ck else 0
    ck_mtime = COOKIES_FILE.stat().st_mtime if has_ck else None
    return EngineInfoResponse(
        app_version=APP_VERSION,
        yt_dlp_version=getattr(yt_dlp.version, "__version__", "unknown"),
        ffmpeg_available=has_ffmpeg(),
        aria2c_available=has_aria2c(),
        has_cookies=has_ck,
        cookies_size_bytes=ck_size,
        cookies_updated_ts=ck_mtime,
        max_concurrent=MAX_CONCURRENT_DOWNLOADS,
        auth_required=bool(ACCESS_PASSWORD),
        serverless_mode=IS_VERCEL,
        storage_stats=get_storage_stats(),
    )


@app.post("/api/engine/update", dependencies=[Depends(require_auth)])
async def update_engine():
    try:
        result = await asyncio.to_thread(update_yt_dlp_core)
        return result
    except Exception as exc:
        raise HTTPException(status_code=500, detail=str(exc))


@app.post("/api/cookies/upload", dependencies=[Depends(require_auth)])
async def upload_cookies(file: UploadFile = File(...)):
    ensure_directories()
    data = await file.read()
    if not data or len(data) > 5_000_000:
        raise HTTPException(status_code=400, detail="Tệp cookies.txt không hợp lệ hoặc quá lớn (>5MB).")
    COOKIES_FILE.write_bytes(data)
    return {"ok": True, "size_bytes": len(data)}


@app.post("/api/cookies/text", dependencies=[Depends(require_auth)])
async def save_cookies_text(body: CookieTextRequest):
    ensure_directories()
    raw = body.content.strip()
    if not raw:
        raise HTTPException(status_code=400, detail="Nội dung cookie trống.")
    data = (raw + "\n").encode("utf-8")
    COOKIES_FILE.write_bytes(data)
    return {"ok": True, "size_bytes": len(data)}


@app.delete("/api/cookies", dependencies=[Depends(require_auth)])
async def clear_cookies():
    if COOKIES_FILE.exists():
        COOKIES_FILE.unlink()
    return {"ok": True}


# ─── Preview & Search ────────────────────────────────────────────────────────

@app.post("/api/preview/meta", dependencies=[Depends(require_auth)])
async def preview_meta(body: PreviewRequest):
    try:
        meta = await asyncio.to_thread(fetch_link_metadata, body.url, body.use_cookies)
        return meta
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc))
    except Exception as exc:
        raise HTTPException(status_code=422, detail=f"Không thể phân tích liên kết: {exc}")


@app.post("/api/preview/stream", dependencies=[Depends(require_auth)])
async def preview_stream(body: StreamPreviewRequest):
    try:
        res = await asyncio.to_thread(
            resolve_preview_stream, body.url, body.prefer_audio, body.use_cookies
        )
        return res
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc))
    except Exception as exc:
        raise HTTPException(status_code=422, detail=f"Không thể phát xem trước: {exc}")


@app.get("/api/proxy-stream/{token}", dependencies=[Depends(require_auth)])
async def proxy_stream(token: str, request: Request):
    item = stream_store.get(token)
    if not item:
        raise HTTPException(status_code=404, detail="Phiên xem trước đã hết hạn.")

    req_headers = dict(item.headers)
    range_header = request.headers.get("range")
    if range_header:
        req_headers["Range"] = range_header

    client = httpx.AsyncClient(timeout=httpx.Timeout(30.0, read=60.0), follow_redirects=True)
    upstream_req = client.build_request("GET", item.url, headers=req_headers)
    try:
        upstream = await client.send(upstream_req, stream=True)
    except Exception as exc:
        await client.aclose()
        raise HTTPException(status_code=502, detail=f"Không kết nối được luồng phát: {exc}")

    passthrough = {}
    for h in ("content-type", "content-length", "content-range", "accept-ranges"):
        if h in upstream.headers:
            passthrough[h] = upstream.headers[h]
    passthrough.setdefault("accept-ranges", "bytes")

    async def body_iter():
        try:
            async for chunk in upstream.aiter_bytes(chunk_size=65536):
                yield chunk
        finally:
            await upstream.aclose()
            await client.aclose()

    return StreamingResponse(
        body_iter(),
        status_code=upstream.status_code,
        headers=passthrough,
    )


@app.post("/api/search", dependencies=[Depends(require_auth)])
async def search(body: SearchRequest):
    try:
        return await asyncio.to_thread(search_media, body.query, body.source, body.page, body.limit)
    except Exception as exc:
        raise HTTPException(status_code=500, detail=f"Lỗi tìm kiếm: {exc}")


# ─── Downloads & SSE Live Events ─────────────────────────────────────────────

@app.post("/api/downloads/direct", dependencies=[Depends(require_auth)])
async def start_direct_download(body: DownloadRequest):
    try:
        return await asyncio.to_thread(resolve_direct_download, body)
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc))
    except Exception as exc:
        raise HTTPException(status_code=422, detail=f"Không thể lấy link tải trực tiếp: {exc}")


@app.get("/api/downloads/chunk", dependencies=[Depends(require_auth)])
async def fetch_download_chunk(
    token: str = Query(..., min_length=10),
    start: int = Query(default=0, ge=0),
    size: int = Query(default=3_000_000, ge=65536, le=3_500_000),
):
    """Fetch a <=3.5MB byte-range chunk from upstream CDN (stays under Vercel's 4.5MB limit)."""
    payload = verify_download_token(token)
    if not payload:
        raise HTTPException(status_code=403, detail="Phiên tải đã hết hạn, vui lòng tải lại.")
    url = str(payload.get("u") or "")
    if not is_safe_web_url(url):
        raise HTTPException(status_code=400, detail="Liên kết không hợp lệ.")

    headers = dict(payload.get("h") or {})
    headers.setdefault("User-Agent", DESKTOP_UA)
    end = start + size - 1
    headers["Range"] = f"bytes={start}-{end}"

    try:
        async with httpx.AsyncClient(timeout=httpx.Timeout(25.0, read=45.0), follow_redirects=True) as client:
            resp = await client.get(url, headers=headers)

            # EOF reached on some CDNs that return 416 when offset == total_size
            if resp.status_code == 416 and start > 0:
                return Response(
                    content=b"",
                    media_type="application/octet-stream",
                    headers={
                        "X-Total-Size": str(start),
                        "X-Chunk-Size": "0",
                        "X-Complete": "1",
                        "Cache-Control": "no-store",
                    },
                )

            # Some CDNs/images reject Range header on start=0 -> retry once without Range
            if resp.status_code in (400, 403, 416) and start == 0:
                no_range_headers = {k: v for k, v in headers.items() if k.lower() != "range"}
                resp = await client.get(url, headers=no_range_headers)

            if resp.status_code not in (200, 206):
                raise HTTPException(status_code=502, detail=f"CDN trả về mã lỗi {resp.status_code}")

            content = resp.content
            content_type = resp.headers.get("content-type") or "application/octet-stream"
            content_range = resp.headers.get("content-range") or ""
            total_size = 0
            if "/" in content_range:
                tail = content_range.rsplit("/", 1)[-1].strip()
                if tail.isdigit():
                    total_size = int(tail)
            if total_size == 0 and resp.status_code == 200:
                cl = resp.headers.get("content-length") or ""
                if cl.isdigit():
                    total_size = int(cl)

            # CRITICAL: Do NOT treat `len(content) < size` as complete when total_size is known!
            # Many CDNs (YouTube/Cloudflare) cap a single 206 Range response to 1-2MB even when 3MB was requested.
            if resp.status_code == 200:
                is_complete = True
            elif total_size > 0:
                is_complete = (start + len(content)) >= total_size
            else:
                is_complete = len(content) < size or len(content) == 0

            out_headers = {
                "X-Total-Size": str(total_size),
                "X-Chunk-Size": str(len(content)),
                "X-Complete": "1" if is_complete else "0",
                "Cache-Control": "no-store",
            }
            return Response(content=content, media_type=content_type, headers=out_headers)
    except HTTPException:
        raise
    except Exception as exc:
        raise HTTPException(status_code=502, detail=f"Lỗi tải dữ liệu từ CDN: {exc}")


@app.post("/api/downloads", dependencies=[Depends(require_auth)])
async def start_download(body: DownloadRequest):
    try:
        task = download_manager.enqueue(body)
        return task
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc))


@app.get("/api/downloads", dependencies=[Depends(require_auth)])
async def list_downloads():
    return {"tasks": download_manager.list_tasks()}


@app.post("/api/downloads/{task_id}/cancel", dependencies=[Depends(require_auth)])
async def cancel_download(task_id: str):
    if not download_manager.cancel(task_id):
        raise HTTPException(status_code=404, detail="Không tìm thấy tác vụ.")
    return {"ok": True}


@app.delete("/api/downloads/finished", dependencies=[Depends(require_auth)])
async def clear_finished():
    count = download_manager.clear_finished_tasks()
    return {"removed": count}


@app.get("/api/downloads/events", dependencies=[Depends(require_auth)])
async def download_events(request: Request):
    queue = download_manager.subscribe()

    async def event_generator():
        try:
            # Send initial snapshot
            initial = [t.model_dump() for t in download_manager.list_tasks()]
            yield f"event: snapshot\ndata: {json.dumps(initial, ensure_ascii=False)}\n\n"
            while True:
                if await request.is_disconnected():
                    break
                try:
                    data = await asyncio.wait_for(queue.get(), timeout=20.0)
                    yield f"event: task\ndata: {json.dumps(data, ensure_ascii=False)}\n\n"
                except asyncio.TimeoutError:
                    yield ": keep-alive\n\n"
        finally:
            download_manager.unsubscribe(queue)

    return StreamingResponse(
        event_generator(),
        media_type="text/event-stream",
        headers={
            "Cache-Control": "no-cache",
            "Connection": "keep-alive",
            "X-Accel-Buffering": "no",
        },
    )


# ─── Library (Stream, Download to PC, Delete) ────────────────────────────────

@app.get("/api/library", dependencies=[Depends(require_auth)])
async def get_library(
    kind: Optional[str] = Query(default="ALL"),
    q: str = Query(default=""),
):
    items = await asyncio.to_thread(list_library, kind, q)
    return {"items": items, "stats": get_storage_stats()}


@app.get("/api/library/{file_id}/stream", dependencies=[Depends(require_auth)])
async def stream_library_file(file_id: str):
    path = decode_file_id(file_id)
    if not path:
        raise HTTPException(status_code=404, detail="Tệp không tồn tại.")
    return FileResponse(path=path, filename=path.name)


@app.get("/api/library/{file_id}/download", dependencies=[Depends(require_auth)])
async def download_library_file(file_id: str):
    path = decode_file_id(file_id)
    if not path:
        raise HTTPException(status_code=404, detail="Tệp không tồn tại.")
    return FileResponse(
        path=path,
        filename=path.name,
        content_disposition_type="attachment",
    )


@app.delete("/api/library/{file_id}", dependencies=[Depends(require_auth)])
async def remove_library_file(file_id: str):
    if not delete_library_file(file_id):
        raise HTTPException(status_code=404, detail="Không thể xóa tệp.")
    return {"ok": True}


# ─── Frontend Static Files ───────────────────────────────────────────────────

if FRONTEND_DIR.exists():
    app.mount("/css", StaticFiles(directory=str(FRONTEND_DIR / "css")), name="css")
    app.mount("/js", StaticFiles(directory=str(FRONTEND_DIR / "js")), name="js")


@app.get("/")
async def serve_index():
    index_file = FRONTEND_DIR / "index.html"
    if not index_file.exists():
        return JSONResponse({"error": "Frontend not built"}, status_code=404)
    return FileResponse(index_file)
