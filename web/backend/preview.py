import html as html_lib
import re
import secrets
import threading
import time
from dataclasses import dataclass
from typing import Dict, List, Optional

import httpx
import yt_dlp

from .config import (
    COOKIES_FILE,
    DESKTOP_UA,
    IS_VERCEL,
    detect_platform,
    is_safe_web_url,
    sanitize_filename,
    sign_download_token,
)
from .models import (
    AudioFormat,
    DirectDownloadItem,
    DirectDownloadResponse,
    DownloadRequest,
    LinkMetadata,
    MediaType,
    StreamPreviewResponse,
    VideoQuality,
)

DIRECT_AUDIO_EXTS = (".mp3", ".m4a", ".wav", ".ogg", ".aac", ".flac", ".opus")
DIRECT_VIDEO_EXTS = (".mp4", ".webm", ".mkv", ".mov", ".3gp", ".m3u8")
DIRECT_IMAGE_EXTS = (".jpg", ".jpeg", ".png", ".webp", ".gif", ".avif")


@dataclass
class EphemeralStream:
    url: str
    headers: Dict[str, str]
    expires_at: float
    is_audio_only: bool


class StreamProxyStore:
    """Short-lived token map so /api/proxy-stream never acts as an open SSRF proxy."""

    def __init__(self, ttl_seconds: int = 1800) -> None:
        self._ttl = ttl_seconds
        self._lock = threading.Lock()
        self._items: Dict[str, EphemeralStream] = {}

    def register(self, url: str, headers: Dict[str, str], is_audio_only: bool) -> str:
        token = secrets.token_urlsafe(24)
        now = time.time()
        with self._lock:
            self._cleanup_locked(now)
            self._items[token] = EphemeralStream(
                url=url,
                headers=headers,
                expires_at=now + self._ttl,
                is_audio_only=is_audio_only,
            )
        return token

    def get(self, token: str) -> Optional[EphemeralStream]:
        now = time.time()
        with self._lock:
            item = self._items.get(token)
            if not item:
                return None
            if item.expires_at < now:
                self._items.pop(token, None)
                return None
            return item

    def _cleanup_locked(self, now: float) -> None:
        expired = [k for k, v in self._items.items() if v.expires_at < now]
        for k in expired:
            self._items.pop(k, None)


stream_store = StreamProxyStore()


def format_duration(seconds: Optional[float]) -> str:
    if not seconds or seconds <= 0:
        return ""
    total = int(seconds)
    h, rem = divmod(total, 3600)
    m, s = divmod(rem, 60)
    if h > 0:
        return f"{h}:{m:02d}:{s:02d}"
    return f"{m}:{s:02d}"


def _fetch_tiktok_fast_meta(url: str) -> Optional[dict]:
    """Fast TikTok metadata via tikwm.com API (supports slideshows & avoids datacenter IP blocks)."""
    try:
        with httpx.Client(timeout=8.0, follow_redirects=True) as client:
            resp = client.post(
                "https://www.tikwm.com/api/",
                data={"url": url, "hd": "1"},
                headers={"User-Agent": DESKTOP_UA},
            )
            data = resp.json()
            if data.get("code") == 0 and isinstance(data.get("data"), dict):
                return data["data"]
    except Exception:
        return None
    return None


def _facebook_url_candidates(url: str) -> List[str]:
    """Generate normalized Facebook URL variants (e.g. /reel/<id> -> /watch/?v=<id>) for public reels."""
    candidates = [url]
    m = re.search(r"facebook\.com/(?:reel|reels|videos|watch)/(\d+)", url, re.IGNORECASE)
    if not m:
        m = re.search(r"[?&]v=(\d+)", url, re.IGNORECASE)
    if m:
        vid_id = m.group(1)
        for alt in (
            f"https://www.facebook.com/watch/?v={vid_id}",
            f"https://m.facebook.com/watch/?v={vid_id}",
        ):
            if alt not in candidates:
                candidates.append(alt)
    return candidates


def _unescape_fb_url(raw: str) -> str:
    s = raw.replace("\\/", "/").replace("\\u0026", "&").replace("\\u0025", "%")
    s = html_lib.unescape(s)
    return s.strip()


def _extract_facebook_public_html(url: str) -> Optional[dict]:
    """Zero-cookie public Facebook Reel/Video HTML fallback when yt-dlp hits login wall."""
    headers = {
        "User-Agent": DESKTOP_UA,
        "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Accept-Language": "vi-VN,vi;q=0.9,en-US;q=0.8,en;q=0.7",
        "Sec-Fetch-Dest": "document",
        "Sec-Fetch-Mode": "navigate",
        "Sec-Fetch-Site": "none",
        "Upgrade-Insecure-Requests": "1",
    }
    patterns = (
        ("HD", r'"progressive_url"\s*:\s*"(https?:[^"]+)"[^}]{0,200}"quality"\s*:\s*"HD"'),
        ("HD", r'"quality"\s*:\s*"HD"[^}]{0,200}"progressive_url"\s*:\s*"(https?:[^"]+)"'),
        ("HD", r'"browser_native_hd_url"\s*:\s*"(https?:[^"]+)"'),
        ("HD", r'"playable_url_quality_hd"\s*:\s*"(https?:[^"]+)"'),
        ("HD", r'"hd_src"\s*:\s*"(https?:[^"]+)"'),
        ("MP4", r'"progressive_url"\s*:\s*"(https?:[^"]+)"'),
        ("SD", r'"browser_native_sd_url"\s*:\s*"(https?:[^"]+)"'),
        ("SD", r'"playable_url"\s*:\s*"(https?:[^"]+)"'),
        ("SD", r'"sd_src"\s*:\s*"(https?:[^"]+)"'),
    )
    try:
        with httpx.Client(timeout=10.0, follow_redirects=True, headers=headers) as client:
            for cand in _facebook_url_candidates(url):
                resp = client.get(cand)
                text = resp.text or ""
                if not text:
                    continue
                found_url = None
                quality_tag = "MP4"
                for q_tag, pat in patterns:
                    hit = re.search(pat, text)
                    if hit:
                        u = _unescape_fb_url(hit.group(1))
                        if u.startswith("http"):
                            found_url = u
                            quality_tag = q_tag
                            break
                if found_url:
                    title_m = re.search(r'<meta\s+property="og:title"\s+content="([^"]+)"', text)
                    thumb_m = re.search(r'<meta\s+property="og:image"\s+content="([^"]+)"', text)
                    title = html_lib.unescape(title_m.group(1)).strip() if title_m else "Facebook Video"
                    thumb = html_lib.unescape(thumb_m.group(1)).strip() if thumb_m else None
                    return {
                        "url": found_url,
                        "title": title,
                        "thumbnail": thumb,
                        "ext": "mp4",
                        "height": 1080 if quality_tag == "HD" else 720,
                        "http_headers": {"User-Agent": DESKTOP_UA},
                    }
    except Exception:
        return None
    return None


def _extract_info_smart(url: str, opts: dict, platform: str) -> dict:
    """Run yt-dlp with Facebook public Reel URL-normalization & zero-cookie HTML fallback."""
    candidates = _facebook_url_candidates(url) if platform == "Facebook" else [url]
    last_exc: Optional[Exception] = None

    for cand in candidates:
        try:
            with yt_dlp.YoutubeDL(opts) as ydl:
                info = ydl.extract_info(cand, download=False)
                if info:
                    return info
        except Exception as exc:
            last_exc = exc

    if platform == "Facebook":
        fb_info = _extract_facebook_public_html(url)
        if fb_info:
            return fb_info

    msg = str(last_exc or "")
    lower_msg = msg.lower()
    if platform == "Facebook" and (
        "no video found" in lower_msg
        or "logged-in" in lower_msg
        or "login" in lower_msg
        or "private" in lower_msg
        or "cannot parse data" in lower_msg
    ):
        raise ValueError(
            "Video Facebook này yêu cầu đăng nhập hoặc ở chế độ riêng tư. "
            "Để bảo vệ tài khoản (không cần gửi cookie lên server), hãy mở video trên Chrome/Edge và dùng "
            "Bookmarklet / Tiện ích Download All ở mục Cài đặt."
        )

    if last_exc:
        raise last_exc
    raise ValueError("Không thể trích xuất thông tin từ liên kết này.")


def _base_ydl_opts(use_cookies: bool, is_youtube: bool = False) -> dict:
    opts: dict = {
        "quiet": True,
        "no_warnings": True,
        "socket_timeout": 15,
        "http_headers": {"User-Agent": DESKTOP_UA},
        "source_address": "0.0.0.0",
    }
    if use_cookies and COOKIES_FILE.exists() and COOKIES_FILE.stat().st_size > 0:
        opts["cookiefile"] = str(COOKIES_FILE)
    if is_youtube:
        opts["extractor_args"] = {"youtube": {"player_client": ["tv_simply", "android_vr", "web"]}}
    return opts


def fetch_link_metadata(url: str, use_cookies: bool = True) -> LinkMetadata:
    url = url.strip()
    if not is_safe_web_url(url):
        raise ValueError("Liên kết không hợp lệ hoặc không được phép truy cập.")

    platform = detect_platform(url)
    path_lower = url.lower().split("?", 1)[0]

    # Direct image link
    if path_lower.endswith(DIRECT_IMAGE_EXTS):
        name = path_lower.rsplit("/", 1)[-1] or "Ảnh trực tiếp"
        return LinkMetadata(
            url=url,
            platform=platform,
            title=name,
            thumbnail=url,
            images=[url],
        )

    # TikTok fast path (also extracts image carousels)
    if platform == "TikTok":
        tt = _fetch_tiktok_fast_meta(url)
        if tt:
            images = tt.get("images") or []
            author = tt.get("author") or {}
            return LinkMetadata(
                url=url,
                platform="TikTok",
                title=tt.get("title") or "TikTok Video",
                uploader=author.get("nickname") or author.get("unique_id") or "",
                duration=tt.get("duration"),
                duration_text=format_duration(tt.get("duration")),
                thumbnail=tt.get("cover") or tt.get("origin_cover"),
                images=[img for img in images if isinstance(img, str) and img.startswith("http")],
                available_heights=[1080, 720],
            )

    is_youtube = platform == "YouTube"
    opts = _base_ydl_opts(use_cookies=use_cookies, is_youtube=is_youtube)
    opts["extract_flat"] = "in_playlist"
    opts["skip_download"] = True

    info = _extract_info_smart(url, opts, platform)

    if not info:
        raise ValueError("Không thể trích xuất thông tin từ liên kết này.")

    is_playlist = info.get("_type") == "playlist" or bool(info.get("entries"))
    entries = list(info.get("entries") or []) if is_playlist else []

    first_entry = entries[0] if entries and isinstance(entries[0], dict) else {}
    title = info.get("title") or first_entry.get("title") or "Không rõ tiêu đề"
    uploader = (
        info.get("uploader")
        or info.get("channel")
        or first_entry.get("uploader")
        or ""
    )
    thumbnail = info.get("thumbnail") or first_entry.get("thumbnail")
    if not thumbnail and info.get("thumbnails"):
        thumbnail = info["thumbnails"][-1].get("url")

    duration = info.get("duration")
    heights: set[int] = set()
    for fmt in info.get("formats") or []:
        h = fmt.get("height")
        if isinstance(h, int) and h >= 240:
            heights.add(h)

    images: List[str] = []
    if is_playlist:
        for e in entries:
            if isinstance(e, dict):
                u = e.get("url") or ""
                if any(u.lower().split("?", 1)[0].endswith(ext) for ext in DIRECT_IMAGE_EXTS):
                    images.append(u)

    return LinkMetadata(
        url=url,
        platform=platform,
        title=title,
        uploader=uploader,
        duration=int(duration) if isinstance(duration, (int, float)) else None,
        duration_text=format_duration(duration),
        thumbnail=thumbnail,
        is_playlist=is_playlist,
        playlist_count=len(entries) if is_playlist else 0,
        images=images,
        available_heights=sorted(heights, reverse=True),
    )


def resolve_preview_stream(
    url: str, prefer_audio: bool = False, use_cookies: bool = True
) -> StreamPreviewResponse:
    url = url.strip()
    if not is_safe_web_url(url):
        raise ValueError("Liên kết không hợp lệ.")

    platform = detect_platform(url)
    path_lower = url.lower().split("?", 1)[0]

    # 1. Direct media link
    if path_lower.endswith(DIRECT_AUDIO_EXTS):
        token = stream_store.register(url, {"User-Agent": DESKTOP_UA}, True)
        return StreamPreviewResponse(
            stream_id=token,
            proxy_url=f"/api/proxy-stream/{token}",
            is_audio_only=True,
            title=path_lower.rsplit("/", 1)[-1],
            platform=platform,
        )
    if path_lower.endswith(DIRECT_VIDEO_EXTS):
        token = stream_store.register(url, {"User-Agent": DESKTOP_UA}, prefer_audio)
        return StreamPreviewResponse(
            stream_id=token,
            proxy_url=f"/api/proxy-stream/{token}",
            is_audio_only=prefer_audio,
            title=path_lower.rsplit("/", 1)[-1],
            platform=platform,
        )

    # 2. TikTok fast preview
    if platform == "TikTok":
        tt = _fetch_tiktok_fast_meta(url)
        if tt:
            chosen = (
                (tt.get("music") or tt.get("play") or tt.get("hdplay"))
                if prefer_audio
                else (tt.get("play") or tt.get("hdplay") or tt.get("music"))
            )
            if isinstance(chosen, str) and chosen.startswith("http"):
                is_audio = prefer_audio and chosen == tt.get("music")
                token = stream_store.register(chosen, {"User-Agent": DESKTOP_UA}, is_audio)
                return StreamPreviewResponse(
                    stream_id=token,
                    proxy_url=f"/api/proxy-stream/{token}",
                    is_audio_only=is_audio,
                    title=tt.get("title") or "TikTok Preview",
                    thumbnail=tt.get("cover"),
                    platform="TikTok",
                )

    # 3. Universal yt-dlp progressive stream resolver
    is_youtube = platform == "YouTube"
    fmt_selector = (
        "bestaudio[ext=m4a]/bestaudio[ext=mp3]/bestaudio[acodec!=none]/best[ext=mp4]/best"
        if prefer_audio
        else "best[ext=mp4][vcodec!=none][acodec!=none][height<=720]/best[vcodec!=none][acodec!=none][height<=720]/best[ext=mp4][vcodec!=none][acodec!=none]/best[vcodec!=none][acodec!=none]/best"
    )

    opts = _base_ydl_opts(use_cookies=use_cookies, is_youtube=is_youtube)
    opts["noplaylist"] = True
    opts["skip_download"] = True
    opts["format"] = fmt_selector

    info = _extract_info_smart(url, opts, platform)

    if not info:
        raise ValueError("Không lấy được luồng phát trực tuyến.")

    if "entries" in info and info["entries"]:
        info = info["entries"][0]

    stream_url = info.get("url")
    headers = dict(info.get("http_headers") or {})
    if not stream_url:
        req_fmts = info.get("requested_formats") or []
        if req_fmts:
            stream_url = req_fmts[0].get("url")
            headers.update(req_fmts[0].get("http_headers") or {})

    if not stream_url or not stream_url.startswith("http"):
        raise ValueError("Liên kết này không hỗ trợ xem trước trực tuyến.")

    headers.setdefault("User-Agent", DESKTOP_UA)
    is_audio_only = prefer_audio or (info.get("vcodec") == "none")

    if IS_VERCEL:
        return StreamPreviewResponse(
            stream_id="direct",
            proxy_url=stream_url,
            is_audio_only=is_audio_only,
            title=info.get("title") or "Xem trước",
            thumbnail=info.get("thumbnail"),
            platform=platform,
        )

    token = stream_store.register(stream_url, headers, is_audio_only)
    return StreamPreviewResponse(
        stream_id=token,
        proxy_url=f"/api/proxy-stream/{token}",
        is_audio_only=is_audio_only,
        title=info.get("title") or "Xem trước",
        thumbnail=info.get("thumbnail"),
        platform=platform,
    )


def resolve_direct_download(req: DownloadRequest) -> DirectDownloadResponse:
    """Stateless resolver for Vercel Serverless: returns direct downloadable CDN URLs."""
    url = req.url.strip()
    if not is_safe_web_url(url):
        raise ValueError("Liên kết không hợp lệ hoặc không được phép truy cập.")

    platform = detect_platform(url)

    # 0. Direct media URL fast-path (e.g. CDN .mp4/.m4a handed off from Bookmarklet/Extension)
    path_lower = url.lower().split("?", 1)[0]
    if path_lower.endswith(DIRECT_VIDEO_EXTS) or path_lower.endswith(DIRECT_AUDIO_EXTS):
        is_aud = path_lower.endswith(DIRECT_AUDIO_EXTS) or req.media_type == MediaType.AUDIO
        ext = path_lower.rsplit(".", 1)[-1]
        fname = sanitize_filename("Download All Media", ext, "media")
        tok = sign_download_token({"u": url, "f": fname, "h": {"User-Agent": DESKTOP_UA}})
        return DirectDownloadResponse(
            platform=platform,
            title=fname,
            items=[
                DirectDownloadItem(
                    title=fname,
                    filename=fname,
                    url=url,
                    download_token=tok,
                    kind="AUDIO" if is_aud else "VIDEO",
                    quality=ext.upper(),
                    ext=ext,
                )
            ],
        )

    # 1. Image mode
    if req.media_type == MediaType.IMAGE:
        img_urls = [u for u in req.selected_image_urls if is_safe_web_url(u)]
        title = "Ảnh tải xuống"
        thumb = None
        if not img_urls and platform == "TikTok":
            tt = _fetch_tiktok_fast_meta(url)
            if tt and tt.get("images"):
                img_urls = [u for u in tt["images"] if isinstance(u, str) and is_safe_web_url(u)]
                title = tt.get("title") or "TikTok Photo"
                thumb = tt.get("cover")
        if not img_urls:
            img_urls = [url]
        items = []
        for i, u in enumerate(img_urls, start=1):
            fname = sanitize_filename(f"{title}_{i}" if len(img_urls) > 1 else title, "jpg", f"image_{i}")
            tok = sign_download_token({"u": u, "f": fname, "h": {"User-Agent": DESKTOP_UA}})
            items.append(
                DirectDownloadItem(
                    title=f"{title} #{i}" if len(img_urls) > 1 else title,
                    filename=fname,
                    url=u,
                    download_token=tok,
                    kind="IMAGE",
                    quality="Ảnh gốc",
                    ext="jpg",
                )
            )
        return DirectDownloadResponse(platform=platform, title=title, thumbnail=thumb or img_urls[0], items=items)

    # 2. TikTok fast path (HD no-watermark + MP3)
    if platform == "TikTok":
        tt = _fetch_tiktok_fast_meta(url)
        if tt:
            title = tt.get("title") or "TikTok"
            thumb = tt.get("cover") or tt.get("origin_cover")
            if req.media_type == MediaType.AUDIO:
                music = tt.get("music")
                if isinstance(music, str) and music.startswith("http"):
                    fname = sanitize_filename(title, "mp3", "tiktok_audio")
                    tok = sign_download_token({"u": music, "f": fname, "h": {"User-Agent": DESKTOP_UA}})
                    return DirectDownloadResponse(
                        platform="TikTok",
                        title=title,
                        thumbnail=thumb,
                        items=[
                            DirectDownloadItem(
                                title=title,
                                filename=fname,
                                url=music,
                                download_token=tok,
                                kind="AUDIO",
                                quality="MP3 gốc",
                                ext="mp3",
                            )
                        ],
                    )
            else:
                vid = tt.get("hdplay") or tt.get("play")
                if isinstance(vid, str) and vid.startswith("http"):
                    fname = sanitize_filename(title, "mp4", "tiktok_video")
                    tok = sign_download_token({"u": vid, "f": fname, "h": {"User-Agent": DESKTOP_UA}})
                    return DirectDownloadResponse(
                        platform="TikTok",
                        title=title,
                        thumbnail=thumb,
                        items=[
                            DirectDownloadItem(
                                title=title,
                                filename=fname,
                                url=vid,
                                download_token=tok,
                                kind="VIDEO",
                                quality="HD Không logo" if tt.get("hdplay") else "MP4",
                                ext="mp4",
                            )
                        ],
                    )

    # 3. Universal yt-dlp single-file progressive / audio format resolver
    is_youtube = platform == "YouTube"
    if req.media_type == MediaType.AUDIO:
        if req.audio_format == AudioFormat.M4A:
            fmt = "bestaudio[ext=m4a]/bestaudio/best"
        else:
            fmt = "bestaudio[ext=m4a]/bestaudio[ext=webm]/bestaudio/best"
    else:
        max_h = {
            VideoQuality.BEST: "",
            VideoQuality.Q4K: "[height<=2160]",
            VideoQuality.Q2K: "[height<=1440]",
            VideoQuality.Q1080: "[height<=1080]",
            VideoQuality.Q720: "[height<=720]",
            VideoQuality.Q480: "[height<=480]",
        }.get(req.video_quality, "")
        fmt = (
            f"best[ext=mp4][vcodec!=none][acodec!=none]{max_h}/"
            f"best[vcodec!=none][acodec!=none]{max_h}/"
            f"best[ext=mp4]/best"
        )

    opts = _base_ydl_opts(use_cookies=req.use_cookies, is_youtube=is_youtube)
    opts["noplaylist"] = True
    opts["skip_download"] = True
    opts["format"] = fmt

    info = _extract_info_smart(url, opts, platform)

    if not info:
        raise ValueError("Không lấy được liên kết tải trực tiếp.")
    if "entries" in info and info["entries"]:
        info = info["entries"][0]

    direct_url = info.get("url")
    if not direct_url:
        req_fmts = info.get("requested_formats") or []
        if req_fmts:
            direct_url = req_fmts[0].get("url")
    if not direct_url or not direct_url.startswith("http"):
        raise ValueError("Liên kết này cần ghép FFmpeg trên máy chủ Docker/VPS, không hỗ trợ tải trực tiếp trên Serverless.")

    ext = info.get("ext") or ("m4a" if req.media_type == MediaType.AUDIO else "mp4")
    title = info.get("title") or "Download All Media"
    height = info.get("height")
    quality = f"{height}p {ext.upper()}" if height else ext.upper()
    fname = sanitize_filename(title, ext, "download_all")

    raw_headers = dict(info.get("http_headers") or {})
    safe_headers = {"User-Agent": raw_headers.get("User-Agent") or DESKTOP_UA}
    if raw_headers.get("Referer"):
        safe_headers["Referer"] = raw_headers["Referer"]
    tok = sign_download_token({"u": direct_url, "f": fname, "h": safe_headers})

    return DirectDownloadResponse(
        platform=platform,
        title=title,
        thumbnail=info.get("thumbnail"),
        items=[
            DirectDownloadItem(
                title=title,
                filename=fname,
                url=direct_url,
                download_token=tok,
                kind=req.media_type.value,
                quality=quality,
                ext=ext,
            )
        ],
    )
