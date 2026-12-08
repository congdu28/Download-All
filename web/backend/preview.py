import html as html_lib
import re
import secrets
import threading
import time
from dataclasses import dataclass
from typing import Dict, List, Optional
from urllib.parse import quote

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
DIRECT_IMAGE_EXTS = (".jpg", ".jpeg", ".png", ".webp", ".gif", ".avif", ".bmp")

CRAWLER_UA = "facebookexternalhit/1.1 (+http://www.facebook.com/externalhit_uatext.php)"
MOBILE_UA = (
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) "
    "AppleWebKit/537.36 (KHTML, like Gecko) "
    "Chrome/131.0.0.0 Mobile Safari/537.36"
)

# Snaptube/Mobile-inspired multi-client rotation for YouTube.
# Ordered from fastest & most reliable (no PO-Token) to broadest compatibility fallbacks.
YOUTUBE_CLIENT_STRATEGIES: List[Optional[List[str]]] = [
    ["tv_simply", "android_vr"],
    None,  # yt-dlp's own latest default client
    ["ios", "mweb"],
    ["web_embedded", "tv"],
]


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


def is_youtube_url(url: str) -> bool:
    lower = url.lower()
    return "youtube.com" in lower or "youtu.be" in lower


def extract_youtube_id(url: str) -> Optional[str]:
    m = re.search(r"(?:v=|/shorts/|/live/|/v/|youtu\.be/|/embed/)([a-zA-Z0-9_-]{11})", url)
    return m.group(1) if m else None


def format_duration(seconds: Optional[float]) -> str:
    if not seconds or seconds <= 0:
        return ""
    total = int(seconds)
    h, rem = divmod(total, 3600)
    m, s = divmod(rem, 60)
    if h > 0:
        return f"{h}:{m:02d}:{s:02d}"
    return f"{m}:{s:02d}"


def format_friendly_error(raw_msg: str, platform: str = "") -> str:
    """Translate raw yt-dlp/HTTP errors into clear, actionable Vietnamese messages (matching Mobile)."""
    cleaned = re.sub(r"\x1b\[[0-9;]*m", "", str(raw_msg or "")).strip()
    lower = cleaned.lower()

    if "http error 403" in lower or "403: forbidden" in lower:
        if platform == "YouTube" or "youtube" in lower or "googlevideo" in lower:
            return (
                "YouTube từ chối luồng tải (HTTP 403). Hãy vào Cài đặt → Cập nhật lõi yt-dlp "
                "hoặc thêm Cookie YouTube rồi thử lại."
            )
        return "Máy chủ nguồn từ chối truy cập (HTTP 403). Hãy thử lại hoặc thêm Cookie trong mục Cài đặt."

    if "ip address is blocked" in lower or "429" in lower or "too many requests" in lower:
        return "Nền tảng đang giới hạn/chặn IP máy chủ hiện tại. Hãy thêm Cookie đăng nhập trong mục Cài đặt hoặc thử lại sau."

    if "sign in to confirm" in lower or "not a bot" in lower:
        return "YouTube yêu cầu xác minh tài khoản trên IP máy chủ này. Hãy vào Cài đặt → thêm Cookie YouTube rồi thử lại."

    if platform == "Facebook" and (
        "no video found" in lower
        or "logged-in" in lower
        or "login" in lower
        or "private" in lower
        or "cannot parse data" in lower
    ):
        return (
            "Video Facebook này yêu cầu đăng nhập hoặc ở chế độ riêng tư. "
            "Để bảo vệ tài khoản (không cần gửi cookie lên server), hãy mở video trên Chrome/Edge và dùng "
            "Bookmarklet / Tiện ích Download All ở mục Cài đặt."
        )

    if "login required" in lower or "authentication" in lower or "cookies" in lower:
        return "Nội dung này yêu cầu đăng nhập. Hãy vào Cài đặt → Quản lý Cookie để thêm Cookie rồi thử lại."

    if "video unavailable" in lower or "this video is private" in lower:
        return "Video không khả dụng hoặc đang ở chế độ riêng tư."

    if "requested format is not available" in lower:
        return "Định dạng chất lượng bạn chọn không khả dụng cho liên kết này. Hãy chọn chất lượng 'Tốt nhất' rồi thử lại."

    for line in reversed(cleaned.splitlines()):
        if "error:" in line.lower():
            return line.strip()[:320]
    return cleaned[:320] or "Lỗi không xác định khi tải xuống."


def normalize_tikwm_url(raw: Optional[str]) -> Optional[str]:
    if not isinstance(raw, str):
        return None
    trimmed = raw.strip()
    if not trimmed:
        return None
    if trimmed.startswith("http://") or trimmed.startswith("https://"):
        return trimmed
    if trimmed.startswith("/"):
        return f"https://www.tikwm.com{trimmed}"
    return None


def _fetch_tiktok_fast_meta(url: str) -> Optional[dict]:
    """Fast TikTok metadata via tikwm.com API (normalizes relative URLs & supports GET/POST fallback)."""
    headers = {"User-Agent": MOBILE_UA, "Accept": "application/json"}
    raw_data = None
    try:
        with httpx.Client(timeout=10.0, follow_redirects=True, headers=headers) as client:
            # Primary: GET (same as mobile TikTokDownloader.kt)
            try:
                resp = client.get(
                    "https://www.tikwm.com/api/",
                    params={"url": url.strip(), "hd": "1"},
                )
                if resp.status_code == 200:
                    j = resp.json()
                    if j.get("code") == 0 and isinstance(j.get("data"), dict):
                        raw_data = j["data"]
            except Exception:
                pass

            # Fallback: POST
            if raw_data is None:
                resp = client.post(
                    "https://www.tikwm.com/api/",
                    data={"url": url.strip(), "hd": "1"},
                )
                if resp.status_code == 200:
                    j = resp.json()
                    if j.get("code") == 0 and isinstance(j.get("data"), dict):
                        raw_data = j["data"]
    except Exception:
        return None

    if not isinstance(raw_data, dict):
        return None

    # Normalize all URLs (tikwm sometimes returns relative /video/... paths)
    normalized = dict(raw_data)
    for key in ("cover", "origin_cover", "hdplay", "play", "wmplay", "music"):
        if key in normalized:
            normalized[key] = normalize_tikwm_url(normalized.get(key))

    imgs = normalized.get("images")
    if isinstance(imgs, list):
        normalized["images"] = [
            u for u in (normalize_tikwm_url(x) for x in imgs) if u is not None
        ]
    else:
        normalized["images"] = []

    return normalized


def _extract_twitter_meta(url: str) -> Optional[dict]:
    """Extract X/Twitter tweet metadata, photos & direct MP4 video via fxtwitter -> vxtwitter."""
    m = re.search(r"(?:x\.com|twitter\.com)/([^/\s]+)/status/(\d+)", url, re.IGNORECASE)
    if not m:
        return None
    user, status_id = m.group(1), m.group(2)

    headers = {"User-Agent": DESKTOP_UA, "Accept": "application/json"}
    try:
        with httpx.Client(timeout=10.0, follow_redirects=True, headers=headers) as client:
            # 1. Primary: api.fxtwitter.com
            try:
                r = client.get(f"https://api.fxtwitter.com/{user}/status/{status_id}")
                if r.status_code == 200:
                    tweet = (r.json() or {}).get("tweet")
                    if isinstance(tweet, dict):
                        title = (tweet.get("text") or "").strip() or f"X Post #{status_id}"
                        author_obj = tweet.get("author") or {}
                        author = author_obj.get("name") or f"@{user}"
                        media = tweet.get("media") or {}
                        images: List[str] = []
                        videos: List[dict] = []
                        thumb = None

                        all_media = media.get("all")
                        if isinstance(all_media, list) and all_media:
                            for item in all_media:
                                if not isinstance(item, dict):
                                    continue
                                mtype = (item.get("type") or "").lower()
                                murl = item.get("url") or ""
                                mthumb = item.get("thumbnail_url") or ""
                                if mtype in ("photo", "image") and murl.startswith("http"):
                                    images.append(murl)
                                    if not thumb:
                                        thumb = murl
                                elif mtype in ("video", "gif") and murl.startswith("http"):
                                    videos.append({
                                        "url": murl,
                                        "thumbnail": mthumb if mthumb.startswith("http") else None,
                                        "width": item.get("width"),
                                        "height": item.get("height"),
                                        "duration": item.get("duration"),
                                    })
                                    if not thumb and mthumb.startswith("http"):
                                        thumb = mthumb
                        else:
                            for p in media.get("photos") or []:
                                pu = p.get("url") if isinstance(p, dict) else None
                                if isinstance(pu, str) and pu.startswith("http"):
                                    images.append(pu)
                                    if not thumb:
                                        thumb = pu
                            for v in media.get("videos") or []:
                                if not isinstance(v, dict):
                                    continue
                                vu = v.get("url") or ""
                                vt = v.get("thumbnail_url") or ""
                                if vu.startswith("http"):
                                    videos.append({
                                        "url": vu,
                                        "thumbnail": vt if vt.startswith("http") else None,
                                        "width": v.get("width"),
                                        "height": v.get("height"),
                                        "duration": v.get("duration"),
                                    })
                                    if not thumb and vt.startswith("http"):
                                        thumb = vt

                        if not thumb:
                            av = author_obj.get("avatar_url") or ""
                            if av.startswith("http"):
                                thumb = av
                        return {
                            "title": title,
                            "author": author,
                            "thumbnail": thumb,
                            "images": images,
                            "videos": videos,
                        }
            except Exception:
                pass

            # 2. Fallback: api.vxtwitter.com
            try:
                r = client.get(f"https://api.vxtwitter.com/{user}/status/{status_id}")
                if r.status_code == 200:
                    data = r.json() or {}
                    title = (data.get("text") or "").strip() or f"X Post #{status_id}"
                    author = data.get("user_name") or f"@{user}"
                    images = []
                    videos = []
                    thumb = None
                    for item in data.get("media_extended") or []:
                        if not isinstance(item, dict):
                            continue
                        mtype = (item.get("type") or "").lower()
                        murl = item.get("url") or ""
                        mthumb = item.get("thumbnail_url") or ""
                        if mtype == "image" and murl.startswith("http"):
                            images.append(murl)
                            if not thumb:
                                thumb = murl
                        elif mtype in ("video", "gif") and murl.startswith("http"):
                            videos.append({
                                "url": murl,
                                "thumbnail": mthumb if mthumb.startswith("http") else None,
                                "duration": item.get("duration_millis", 0) / 1000.0
                                if item.get("duration_millis")
                                else None,
                            })
                            if not thumb and mthumb.startswith("http"):
                                thumb = mthumb
                    if images or videos or data.get("text"):
                        return {
                            "title": title,
                            "author": author,
                            "thumbnail": thumb,
                            "images": images,
                            "videos": videos,
                        }
            except Exception:
                pass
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
    s = (
        raw.replace("\\/", "/")
        .replace("\\u0026", "&")
        .replace("\\u0025", "%")
        .replace("\\u002F", "/")
        .replace("\\u003d", "=")
        .replace("\\u003D", "=")
    )
    s = html_lib.unescape(s)
    return s.strip()


def _is_generic_brand_icon(image_url: str) -> bool:
    lower = image_url.lower()
    return (
        "static.xx.fbcdn.net" in lower
        or "facebook.com/images/fb_icon" in lower
        or "/rsrc.php/" in lower
        or "static.cdninstagram.com/rsrc.php" in lower
        or lower.endswith(".ico")
        or lower.endswith(".svg")
    )


def _extract_meta_tag(html_text: str, key: str) -> Optional[str]:
    escaped = re.escape(key)
    for pat in (
        rf'<meta[^>]+(?:property|name)=["\']{escaped}["\'][^>]+content=["\']([^"\']+)["\']',
        rf'<meta[^>]+content=["\']([^"\']+)["\'][^>]+(?:property|name)=["\']{escaped}["\']',
    ):
        hit = re.search(pat, html_text, re.IGNORECASE)
        if hit:
            val = html_lib.unescape(hit.group(1)).strip()
            if val:
                return val
    return None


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
                    title = _extract_meta_tag(text, "og:title") or "Facebook Video"
                    thumb = _extract_meta_tag(text, "og:image")
                    if thumb and _is_generic_brand_icon(thumb):
                        thumb = None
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


def extract_image_urls_smart(url: str, use_cookies: bool = True) -> tuple[List[str], str, Optional[str]]:
    """
    Multi-platform image extractor matching Mobile's ImageDownloader.kt.
    Returns (image_urls, title, thumbnail).
    """
    url = url.strip()
    platform = detect_platform(url)
    path_lower = url.lower().split("?", 1)[0]

    # 1. Direct image extension
    if path_lower.endswith(DIRECT_IMAGE_EXTS):
        name = path_lower.rsplit("/", 1)[-1] or "image"
        return [url], name, url

    # 2. Probe HEAD for direct image content-type
    try:
        with httpx.Client(timeout=8.0, follow_redirects=True, headers={"User-Agent": DESKTOP_UA}) as client:
            head = client.head(url)
            ctype = (head.headers.get("content-type") or "").lower()
            if ctype.startswith("image/"):
                final_url = str(head.url)
                return [final_url], "image", final_url
    except Exception:
        pass

    # 3. X / Twitter
    if platform == "X":
        tw = _extract_twitter_meta(url)
        if tw and tw.get("images"):
            imgs = [u for u in tw["images"] if is_safe_web_url(u)]
            if imgs:
                return imgs, tw.get("title") or "X Photo", tw.get("thumbnail") or imgs[0]

    # 4. TikTok photo slideshow or cover
    if platform == "TikTok":
        tt = _fetch_tiktok_fast_meta(url)
        if tt:
            imgs = [u for u in (tt.get("images") or []) if is_safe_web_url(u)]
            if not imgs:
                cover = tt.get("origin_cover") or tt.get("cover")
                if cover and is_safe_web_url(cover):
                    imgs = [cover]
            if imgs:
                return imgs, tt.get("title") or "TikTok Photo", tt.get("cover") or imgs[0]

    # 5. YouTube thumbnail (maxresdefault -> hqdefault)
    if platform == "YouTube":
        vid = extract_youtube_id(url)
        if vid:
            maxres = f"https://i.ytimg.com/vi/{vid}/maxresdefault.jpg"
            hq = f"https://i.ytimg.com/vi/{vid}/hqdefault.jpg"
            chosen = hq
            try:
                with httpx.Client(timeout=6.0, follow_redirects=True) as client:
                    r = client.head(maxres)
                    if r.status_code == 200:
                        chosen = maxres
            except Exception:
                pass
            return [chosen], f"YouTube_{vid}", chosen

    # 6. Instagram embed / Threads crawler / Facebook / Generic HTML OpenGraph
    found: List[str] = []
    title = "Ảnh tải xuống"
    seen: set[str] = set()

    def _add_img(raw_u: Optional[str]) -> None:
        if not raw_u:
            return
        u = _unescape_fb_url(raw_u)
        if u.startswith("http") and not _is_generic_brand_icon(u) and is_safe_web_url(u) and u not in seen:
            seen.add(u)
            found.append(u)

    try:
        with httpx.Client(timeout=10.0, follow_redirects=True) as client:
            if platform == "Instagram":
                ig_m = re.search(r"instagram\.com/(p|reel|reels|tv)/([A-Za-z0-9_-]+)", url, re.IGNORECASE)
                if ig_m:
                    embed_url = f"https://www.instagram.com/{ig_m.group(1).lower()}/{ig_m.group(2)}/embed/captioned/"
                    r = client.get(embed_url, headers={"User-Agent": DESKTOP_UA})
                    if r.status_code == 200 and r.text:
                        for pat in (
                            r'class="EmbeddedMediaImage"[^>]+src="([^"]+)"',
                            r'src="(https://[^"]*cdninstagram\.com/[^"]+)"[^>]*class="EmbeddedMediaImage"',
                            r'"display_url"\s*:\s*"(https?:[^"]+)"',
                        ):
                            for hit in re.findall(pat, r.text, re.IGNORECASE):
                                _add_img(hit)

            # Try crawler UA (works great for Threads, Instagram, Facebook share links)
            ua = CRAWLER_UA if platform in ("Threads", "Instagram", "Facebook") else DESKTOP_UA
            r = client.get(url, headers={"User-Agent": ua, "Accept-Language": "vi-VN,vi;q=0.9,en;q=0.8"})
            if r.status_code == 200 and r.text:
                body = r.text
                t = _extract_meta_tag(body, "og:title") or _extract_meta_tag(body, "twitter:title")
                if t and t.lower() not in ("facebook", "instagram", "threads"):
                    title = t
                for hit in re.findall(r'"display_url"\s*:\s*"(https?:[^"]+)"', body):
                    _add_img(hit)
                for key in ("og:image:secure_url", "og:image", "twitter:image:src", "twitter:image"):
                    _add_img(_extract_meta_tag(body, key))
    except Exception:
        pass

    if found:
        return found[:20], title, found[0]

    # 7. yt-dlp fallback (Reddit, Imgur, etc.)
    try:
        opts = build_ydl_base_opts(use_cookies=use_cookies, platform=platform)
        opts["skip_download"] = True
        opts["extract_flat"] = "in_playlist"
        info = _extract_info_smart(url, opts, platform)
        if isinstance(info, dict):
            title = info.get("title") or title
            for e in info.get("entries") or [info]:
                if not isinstance(e, dict):
                    continue
                for candidate in (e.get("url"), e.get("thumbnail")):
                    if isinstance(candidate, str) and candidate.startswith("http"):
                        c_path = candidate.lower().split("?", 1)[0]
                        if c_path.endswith(DIRECT_IMAGE_EXTS) or candidate == e.get("thumbnail"):
                            _add_img(candidate)
    except Exception:
        pass

    return found[:20], title, (found[0] if found else None)


def build_ydl_base_opts(
    use_cookies: bool,
    platform: str = "Web",
    youtube_clients: Optional[List[str]] = None,
    clear_cache: bool = False,
) -> dict:
    """
    Build yt-dlp options matching Mobile's DownloadService.kt best practices:
    - NEVER sets a custom User-Agent on YouTube (prevents HTTP 403 InnerTube UA mismatch!)
    - Forces IPv4 + geo_bypass + nocolor
    - Sets 10MB http_chunk_size on YouTube
    - Sets TikTok api_hostname fallback on TikTok
    """
    is_yt = platform == "YouTube"
    opts: dict = {
        "quiet": True,
        "no_warnings": True,
        "nocolor": True,
        "socket_timeout": 15,
        "retries": 3,
        "fragment_retries": 3,
        "source_address": "0.0.0.0",
        "geo_bypass": True,
    }
    if clear_cache:
        opts["cachedir"] = False

    if is_yt:
        # CRITICAL: Do NOT override http_headers["User-Agent"] for YouTube!
        opts["http_chunk_size"] = 10 * 1024 * 1024
        if youtube_clients:
            opts["extractor_args"] = {"youtube": {"player_client": youtube_clients}}
    else:
        opts["http_headers"] = {"User-Agent": DESKTOP_UA}
        if platform == "TikTok":
            opts["extractor_args"] = {
                "tiktok": {"api_hostname": ["api22-normal-c-alisg.tiktokv.com"]}
            }

    if use_cookies and COOKIES_FILE.exists() and COOKIES_FILE.stat().st_size > 0:
        opts["cookiefile"] = str(COOKIES_FILE)

    return opts


def _extract_info_smart(url: str, base_opts: dict, platform: str) -> dict:
    """
    Run yt-dlp extract_info(download=False) with:
    - Multi-client rotation for YouTube (4 InnerTube strategies, zero custom UA override)
    - Facebook public Reel URL normalization & zero-cookie HTML fallback
    - Friendly Vietnamese error translation
    """
    last_exc: Optional[Exception] = None

    if platform == "YouTube":
        for idx, clients in enumerate(YOUTUBE_CLIENT_STRATEGIES):
            attempt_opts = dict(base_opts)
            # Ensure no custom User-Agent leaks into YouTube attempts
            attempt_opts.pop("http_headers", None)
            if idx > 0:
                attempt_opts["cachedir"] = False
            if clients:
                attempt_opts["extractor_args"] = {"youtube": {"player_client": clients}}
            else:
                attempt_opts.pop("extractor_args", None)
            try:
                with yt_dlp.YoutubeDL(attempt_opts) as ydl:
                    info = ydl.extract_info(url, download=False)
                    if info:
                        return info
            except Exception as exc:
                last_exc = exc
        raise ValueError(format_friendly_error(str(last_exc or ""), platform="YouTube"))

    candidates = _facebook_url_candidates(url) if platform == "Facebook" else [url]
    for cand in candidates:
        try:
            with yt_dlp.YoutubeDL(base_opts) as ydl:
                info = ydl.extract_info(cand, download=False)
                if info:
                    return info
        except Exception as exc:
            last_exc = exc

    if platform == "Facebook":
        fb_info = _extract_facebook_public_html(url)
        if fb_info:
            return fb_info

    if last_exc:
        raise ValueError(format_friendly_error(str(last_exc), platform=platform))
    raise ValueError("Không thể trích xuất thông tin từ liên kết này.")


def fetch_link_metadata(url: str, use_cookies: bool = True) -> LinkMetadata:
    url = url.strip()
    if not is_safe_web_url(url):
        raise ValueError("Liên kết không hợp lệ hoặc không được phép truy cập.")

    platform = detect_platform(url)
    path_lower = url.lower().split("?", 1)[0]

    # 1. Direct image link
    if path_lower.endswith(DIRECT_IMAGE_EXTS):
        name = path_lower.rsplit("/", 1)[-1] or "Ảnh trực tiếp"
        return LinkMetadata(
            url=url,
            platform=platform,
            title=name,
            thumbnail=url,
            images=[url],
        )

    # 2. TikTok fast path (also extracts image carousels)
    if platform == "TikTok":
        tt = _fetch_tiktok_fast_meta(url)
        if tt:
            images = [img for img in (tt.get("images") or []) if isinstance(img, str) and img.startswith("http")]
            author = tt.get("author") or {}
            return LinkMetadata(
                url=url,
                platform="TikTok",
                title=tt.get("title") or "TikTok Video",
                uploader=author.get("nickname") or author.get("unique_id") or "",
                duration=tt.get("duration"),
                duration_text=format_duration(tt.get("duration")),
                thumbnail=tt.get("cover") or tt.get("origin_cover") or (images[0] if images else None),
                images=images,
                available_heights=[1080, 720] if not images else [],
            )

    # 3. X / Twitter fast path (fxtwitter -> vxtwitter; supports multi-photo & videos even when yt-dlp is rate-limited)
    if platform == "X":
        tw = _extract_twitter_meta(url)
        if tw:
            videos = tw.get("videos") or []
            images = tw.get("images") or []
            heights = sorted(
                {int(v["height"]) for v in videos if isinstance(v.get("height"), int) and v["height"] >= 240},
                reverse=True,
            )
            dur = videos[0].get("duration") if videos else None
            return LinkMetadata(
                url=url,
                platform="X",
                title=tw.get("title") or "X Post",
                uploader=tw.get("author") or "",
                duration=int(dur) if isinstance(dur, (int, float)) else None,
                duration_text=format_duration(dur),
                thumbnail=tw.get("thumbnail"),
                images=images if (images and not videos) else [],
                available_heights=heights,
            )

    # 4. Universal yt-dlp metadata extraction with multi-client / FB fallback
    opts = build_ydl_base_opts(use_cookies=use_cookies, platform=platform)
    opts["extract_flat"] = "in_playlist"
    opts["skip_download"] = True

    try:
        info = _extract_info_smart(url, opts, platform)
    except Exception as exc:
        # YouTube oEmbed fast fallback if yt-dlp is blocked on datacenter IP
        if platform == "YouTube":
            vid = extract_youtube_id(url)
            try:
                with httpx.Client(timeout=8.0, follow_redirects=True) as client:
                    r = client.get(f"https://www.youtube.com/oembed?url={quote(url, safe='')}&format=json")
                    if r.status_code == 200:
                        oe = r.json()
                        thumb = oe.get("thumbnail_url") or (
                            f"https://i.ytimg.com/vi/{vid}/hqdefault.jpg" if vid else None
                        )
                        return LinkMetadata(
                            url=url,
                            platform="YouTube",
                            title=oe.get("title") or "YouTube Video",
                            uploader=oe.get("author_name") or "",
                            thumbnail=thumb,
                        )
            except Exception:
                pass
        raise exc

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


def _make_preview_response(
    stream_url: str,
    headers: Dict[str, str],
    is_audio_only: bool,
    title: str,
    platform: str,
    thumbnail: Optional[str] = None,
) -> StreamPreviewResponse:
    if IS_VERCEL:
        # Serverless Lambdas do not share in-memory stream_store across instances
        return StreamPreviewResponse(
            stream_id="direct",
            proxy_url=stream_url,
            is_audio_only=is_audio_only,
            title=title,
            thumbnail=thumbnail,
            platform=platform,
        )
    token = stream_store.register(stream_url, headers, is_audio_only)
    return StreamPreviewResponse(
        stream_id=token,
        proxy_url=f"/api/proxy-stream/{token}",
        is_audio_only=is_audio_only,
        title=title,
        thumbnail=thumbnail,
        platform=platform,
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
        return _make_preview_response(
            url, {"User-Agent": DESKTOP_UA}, True, path_lower.rsplit("/", 1)[-1], platform
        )
    if path_lower.endswith(DIRECT_VIDEO_EXTS):
        return _make_preview_response(
            url, {"User-Agent": DESKTOP_UA}, prefer_audio, path_lower.rsplit("/", 1)[-1], platform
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
                return _make_preview_response(
                    chosen,
                    {"User-Agent": MOBILE_UA, "Referer": "https://www.tikwm.com/"},
                    is_audio,
                    tt.get("title") or "TikTok Preview",
                    "TikTok",
                    tt.get("cover"),
                )

    # 3. X / Twitter fast preview fallback-ready
    if platform == "X":
        tw = _extract_twitter_meta(url)
        if tw and tw.get("videos"):
            v = tw["videos"][0]
            if v.get("url"):
                return _make_preview_response(
                    v["url"],
                    {"User-Agent": DESKTOP_UA},
                    prefer_audio,
                    tw.get("title") or "X Video",
                    "X",
                    tw.get("thumbnail"),
                )

    # 4. Universal yt-dlp progressive stream resolver (matching Mobile's Opus 160k/256k priority)
    fmt_selector = (
        "bestaudio[abr>=140][vcodec=none]/bestaudio[ext=webm][vcodec=none]/"
        "bestaudio[ext=m4a][vcodec=none]/bestaudio[vcodec=none]/bestaudio/best"
        if prefer_audio
        else (
            "best[ext=mp4][vcodec!=none][acodec!=none][height<=720]/"
            "best[vcodec!=none][acodec!=none][height<=720]/"
            "best[ext=mp4][vcodec!=none][acodec!=none]/"
            "best[vcodec!=none][acodec!=none]/best"
        )
    )

    opts = build_ydl_base_opts(use_cookies=use_cookies, platform=platform)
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

    if platform != "YouTube":
        headers.setdefault("User-Agent", DESKTOP_UA)
    is_audio_only = prefer_audio or (info.get("vcodec") == "none")

    return _make_preview_response(
        stream_url=stream_url,
        headers=headers,
        is_audio_only=is_audio_only,
        title=info.get("title") or "Xem trước",
        platform=platform,
        thumbnail=info.get("thumbnail"),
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

    # 1. Image mode (full multi-platform extraction matching Mobile ImageDownloader.kt)
    if req.media_type == MediaType.IMAGE:
        img_urls = [u for u in req.selected_image_urls if is_safe_web_url(u)]
        title = "Ảnh tải xuống"
        thumb = None
        if not img_urls:
            img_urls, title, thumb = extract_image_urls_smart(url, use_cookies=req.use_cookies)
        if not img_urls:
            raise ValueError(
                "Không tìm thấy ảnh nào từ liên kết này. Nếu là bài viết Instagram/Threads/Facebook riêng tư, hãy thêm Cookie trong mục Cài đặt."
            )
        items = []
        for i, u in enumerate(img_urls, start=1):
            u_path = u.lower().split("?", 1)[0]
            ext = "jpg"
            for candidate_ext in ("png", "webp", "gif", "avif", "jpeg", "jpg"):
                if u_path.endswith(f".{candidate_ext}"):
                    ext = "jpg" if candidate_ext == "jpeg" else candidate_ext
                    break
            fname = sanitize_filename(f"{title}_{i}" if len(img_urls) > 1 else title, ext, f"image_{i}")
            tok = sign_download_token({"u": u, "f": fname, "h": {"User-Agent": DESKTOP_UA}})
            items.append(
                DirectDownloadItem(
                    title=f"{title} #{i}" if len(img_urls) > 1 else title,
                    filename=fname,
                    url=u,
                    download_token=tok,
                    kind="IMAGE",
                    quality="Ảnh gốc",
                    ext=ext,
                )
            )
        return DirectDownloadResponse(platform=platform, title=title, thumbnail=thumb or img_urls[0], items=items)

    # 2. TikTok fast path (HD no-watermark + MP3 with required Referer header)
    if platform == "TikTok":
        tt = _fetch_tiktok_fast_meta(url)
        if tt:
            title = tt.get("title") or "TikTok"
            thumb = tt.get("cover") or tt.get("origin_cover")
            tt_headers = {"User-Agent": MOBILE_UA, "Referer": "https://www.tikwm.com/"}
            if req.media_type == MediaType.AUDIO:
                music = tt.get("music")
                if isinstance(music, str) and music.startswith("http"):
                    fname = sanitize_filename(title, "mp3", "tiktok_audio")
                    tok = sign_download_token({"u": music, "f": fname, "h": tt_headers})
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
                    tok = sign_download_token({"u": vid, "f": fname, "h": tt_headers})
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

    # 3. X / Twitter direct MP4 fast path (avoids datacenter yt-dlp blocks)
    if platform == "X" and req.media_type == MediaType.VIDEO:
        tw = _extract_twitter_meta(url)
        if tw and tw.get("videos"):
            v = tw["videos"][0]
            vurl = v.get("url")
            if isinstance(vurl, str) and vurl.startswith("http"):
                title = tw.get("title") or "X Video"
                fname = sanitize_filename(title, "mp4", "x_video")
                tok = sign_download_token({"u": vurl, "f": fname, "h": {"User-Agent": DESKTOP_UA}})
                h = v.get("height")
                return DirectDownloadResponse(
                    platform="X",
                    title=title,
                    thumbnail=tw.get("thumbnail"),
                    items=[
                        DirectDownloadItem(
                            title=title,
                            filename=fname,
                            url=vurl,
                            download_token=tok,
                            kind="VIDEO",
                            quality=f"{h}p MP4" if h else "MP4",
                            ext="mp4",
                        )
                    ],
                )

    # 4. Universal yt-dlp single-file progressive / audio format resolver
    # Prefer direct HTTP streams (exclude HLS/m3u8 manifests which cannot be downloaded as single MP4 via Range)
    if req.media_type == MediaType.AUDIO:
        if req.audio_format == AudioFormat.M4A:
            fmt = (
                "bestaudio[ext=m4a][vcodec=none][protocol^=http][protocol!*=m3u8]/"
                "bestaudio[acodec^=mp4a][vcodec=none][protocol^=http][protocol!*=m3u8]/"
                "bestaudio[ext=m4a]/bestaudio[vcodec=none]/bestaudio/best"
            )
        else:
            fmt = (
                "bestaudio[abr>=140][vcodec=none][protocol^=http][protocol!*=m3u8]/"
                "bestaudio[ext=webm][vcodec=none][protocol^=http][protocol!*=m3u8]/"
                "bestaudio[ext=m4a][vcodec=none][protocol^=http][protocol!*=m3u8]/"
                "bestaudio[vcodec=none][protocol^=http][protocol!*=m3u8]/"
                "bestaudio[ext=m4a]/bestaudio/best"
            )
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
            f"best[ext=mp4][vcodec!=none][acodec!=none][protocol^=http][protocol!*=m3u8]{max_h}/"
            f"best[vcodec!=none][acodec!=none][protocol^=http][protocol!*=m3u8]{max_h}/"
            f"best[ext=mp4][vcodec!=none][acodec!=none]{max_h}/"
            f"best[vcodec!=none][acodec!=none]{max_h}/"
            f"best[ext=mp4][protocol^=http][protocol!*=m3u8]/"
            f"best[ext=mp4]/best"
        )

    opts = build_ydl_base_opts(use_cookies=req.use_cookies, platform=platform)
    opts["noplaylist"] = True
    opts["skip_download"] = True
    opts["format"] = fmt

    info = _extract_info_smart(url, opts, platform)

    if not info:
        raise ValueError("Không lấy được liên kết tải trực tiếp.")
    if "entries" in info and info["entries"]:
        info = info["entries"][0]

    direct_url = info.get("url")
    chosen_fmt = info
    if not direct_url:
        req_fmts = info.get("requested_formats") or []
        if req_fmts:
            chosen_fmt = req_fmts[0]
            direct_url = chosen_fmt.get("url")

    # Reject HLS/m3u8 playlists on stateless direct download
    proto = str(chosen_fmt.get("protocol") or "").lower()
    if (
        not direct_url
        or not direct_url.startswith("http")
        or "m3u8" in proto
        or direct_url.lower().split("?", 1)[0].endswith(".m3u8")
    ):
        raise ValueError(
            "Liên kết này phát dạng luồng phân mảnh (HLS/DASH) cần ghép FFmpeg trên máy chủ Docker/VPS, "
            "không hỗ trợ tải trực tiếp trên Serverless."
        )

    ext = chosen_fmt.get("ext") or info.get("ext") or ("m4a" if req.media_type == MediaType.AUDIO else "mp4")
    title = info.get("title") or "Download All Media"
    height = chosen_fmt.get("height") or info.get("height")
    abr = chosen_fmt.get("abr") or info.get("abr")
    if req.media_type == MediaType.AUDIO and abr:
        quality = f"{int(abr)}k {ext.upper()}"
    else:
        quality = f"{height}p {ext.upper()}" if height else ext.upper()
    fname = sanitize_filename(title, ext, "download_all")

    raw_headers = dict(chosen_fmt.get("http_headers") or info.get("http_headers") or {})
    safe_headers: Dict[str, str] = {}
    if raw_headers.get("User-Agent"):
        safe_headers["User-Agent"] = raw_headers["User-Agent"]
    elif platform != "YouTube":
        safe_headers["User-Agent"] = DESKTOP_UA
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
