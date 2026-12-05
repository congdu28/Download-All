import base64
import hashlib
import hmac
import ipaddress
import json
import os
import re
import socket
import time
from pathlib import Path
from typing import Optional
from urllib.parse import urlparse

APP_VERSION = "2.6.0-web"

BASE_DIR = Path(__file__).resolve().parent.parent
FRONTEND_DIR = BASE_DIR / "frontend"
IS_VERCEL = os.getenv("VERCEL") == "1"

_default_data = "/tmp/download_all/data" if IS_VERCEL else str(BASE_DIR / "data")
_default_downloads = "/tmp/download_all/downloads" if IS_VERCEL else str(BASE_DIR / "downloads")

DATA_DIR = Path(os.getenv("DOWNLOAD_ALL_DATA_DIR", _default_data)).resolve()
DOWNLOADS_DIR = Path(os.getenv("DOWNLOAD_ALL_DOWNLOADS_DIR", _default_downloads)).resolve()

VIDEO_DIR = DOWNLOADS_DIR / "Video"
MUSIC_DIR = DOWNLOADS_DIR / "Music"
IMAGE_DIR = DOWNLOADS_DIR / "Images"

COOKIES_FILE = DATA_DIR / "cookies.txt"
SETTINGS_FILE = DATA_DIR / "settings.json"

MAX_CONCURRENT_DOWNLOADS = max(1, min(8, int(os.getenv("DOWNLOAD_ALL_MAX_CONCURRENT", "3"))))
ACCESS_PASSWORD = os.getenv("DOWNLOAD_ALL_PASSWORD", "").strip()
ALLOW_PRIVATE_URLS = os.getenv("DOWNLOAD_ALL_ALLOW_PRIVATE_URLS", "false").lower() == "true"

# Deterministic signing key so stateless download tokens verify across all Vercel lambda instances
_RAW_SIGNING_SEED = (
    os.getenv("DOWNLOAD_ALL_SECRET")
    or os.getenv("VERCEL_PROJECT_ID")
    or ACCESS_PASSWORD
    or "download-all-web-signing-key-v26"
)
TOKEN_SIGNING_KEY = hashlib.sha256(_RAW_SIGNING_SEED.encode("utf-8")).digest()


def sanitize_filename(name: str, ext: str = "", fallback: str = "download") -> str:
    cleaned = re.sub(r'[<>:"/\\|?*\x00-\x1f\r\n]+', " ", name or "").strip(" .")
    cleaned = re.sub(r"\s+", " ", cleaned)[:110] or fallback
    clean_ext = re.sub(r"[^a-zA-Z0-9]", "", ext or "").lower()
    if clean_ext and not cleaned.lower().endswith(f".{clean_ext}"):
        return f"{cleaned}.{clean_ext}"
    return cleaned


def sign_download_token(payload: dict, ttl_seconds: int = 3600) -> str:
    data = dict(payload)
    data["exp"] = int(time.time()) + ttl_seconds
    raw = json.dumps(data, separators=(",", ":"), ensure_ascii=False).encode("utf-8")
    b64 = base64.urlsafe_b64encode(raw).decode("ascii").rstrip("=")
    sig = hmac.new(TOKEN_SIGNING_KEY, b64.encode("ascii"), hashlib.sha256).hexdigest()[:32]
    return f"{b64}.{sig}"


def verify_download_token(token: str) -> Optional[dict]:
    try:
        b64, sig = token.rsplit(".", 1)
        expected = hmac.new(TOKEN_SIGNING_KEY, b64.encode("ascii"), hashlib.sha256).hexdigest()[:32]
        if not hmac.compare_digest(sig, expected):
            return None
        padding = "=" * (-len(b64) % 4)
        data = json.loads(base64.urlsafe_b64decode(b64 + padding).decode("utf-8"))
        if int(data.get("exp", 0)) < int(time.time()):
            return None
        return data
    except Exception:
        return None

DESKTOP_UA = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
    "AppleWebKit/537.36 (KHTML, like Gecko) "
    "Chrome/131.0.0.0 Safari/537.36"
)


def ensure_directories() -> None:
    for d in (DATA_DIR, DOWNLOADS_DIR, VIDEO_DIR, MUSIC_DIR, IMAGE_DIR):
        d.mkdir(parents=True, exist_ok=True)


def is_safe_web_url(raw_url: str) -> bool:
    """Validate that a URL is public HTTP(S) and does not point to private/loopback networks."""
    if not raw_url:
        return False
    url = raw_url.strip()
    if len(url) > 4096:
        return False
    try:
        parsed = urlparse(url)
    except Exception:
        return False

    if parsed.scheme.lower() not in ("http", "https"):
        return False
    host = (parsed.hostname or "").strip().lower()
    if not host:
        return False

    if ALLOW_PRIVATE_URLS:
        return True

    if host in ("localhost", "localhost.localdomain") or host.endswith(".local") or host.endswith(".internal"):
        return False

    # Check if host is an IP literal
    try:
        ip = ipaddress.ip_address(host)
        if ip.is_private or ip.is_loopback or ip.is_link_local or ip.is_reserved or ip.is_multicast:
            return False
        return True
    except ValueError:
        pass

    # Resolve hostname to guard against DNS pointing to private IPs
    try:
        infos = socket.getaddrinfo(host, None)
        for info in infos:
            addr = info[4][0]
            ip = ipaddress.ip_address(addr)
            if ip.is_private or ip.is_loopback or ip.is_link_local or ip.is_reserved or ip.is_multicast:
                return False
    except Exception:
        # If DNS temporarily fails here, let yt-dlp/httpx handle it cleanly unless clearly invalid
        if "." not in host:
            return False

    return True


def detect_platform(url: str) -> str:
    lower = url.lower()
    if "youtube.com" in lower or "youtu.be" in lower:
        return "YouTube"
    if "tiktok.com" in lower:
        return "TikTok"
    if "facebook.com" in lower or "fb.watch" in lower or "fb.com" in lower:
        return "Facebook"
    if "instagram.com" in lower:
        return "Instagram"
    if "threads.net" in lower or "threads.com" in lower:
        return "Threads"
    if "twitter.com" in lower or "x.com" in lower:
        return "X"
    if "soundcloud.com" in lower:
        return "SoundCloud"
    if "bilibili.com" in lower:
        return "Bilibili"
    if "reddit.com" in lower:
        return "Reddit"
    if "pinterest.com" in lower or "pin.it" in lower:
        return "Pinterest"
    return "Web"
