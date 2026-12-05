import base64
import mimetypes
from pathlib import Path
from typing import Dict, List, Optional

from .config import DOWNLOADS_DIR, IMAGE_DIR, MUSIC_DIR, VIDEO_DIR, ensure_directories
from .models import DownloadedFileInfo

VIDEO_EXTS = {".mp4", ".mkv", ".webm", ".mov", ".m4v", ".avi", ".3gp"}
AUDIO_EXTS = {".mp3", ".m4a", ".opus", ".ogg", ".wav", ".flac", ".aac", ".weba"}
IMAGE_EXTS = {".jpg", ".jpeg", ".png", ".webp", ".gif", ".bmp", ".avif"}

mimetypes.add_type("audio/opus", ".opus")
mimetypes.add_type("video/mp4", ".mp4")
mimetypes.add_type("audio/mp4", ".m4a")
mimetypes.add_type("image/webp", ".webp")
mimetypes.add_type("image/avif", ".avif")


def encode_file_id(rel_path: str) -> str:
    return base64.urlsafe_b64encode(rel_path.encode("utf-8")).decode("ascii").rstrip("=")


def decode_file_id(file_id: str) -> Optional[Path]:
    try:
        padding = "=" * (-len(file_id) % 4)
        rel_path = base64.urlsafe_b64decode(file_id + padding).decode("utf-8")
        candidate = (DOWNLOADS_DIR / rel_path).resolve()
        if not candidate.is_relative_to(DOWNLOADS_DIR.resolve()):
            return None
        if not candidate.exists() or not candidate.is_file():
            return None
        return candidate
    except Exception:
        return None


def classify_file(path: Path) -> Optional[str]:
    ext = path.suffix.lower()
    if ext in VIDEO_EXTS:
        return "VIDEO"
    if ext in AUDIO_EXTS:
        return "AUDIO"
    if ext in IMAGE_EXTS:
        return "IMAGE"
    # Fallback by parent folder
    resolved = path.resolve()
    if resolved.is_relative_to(VIDEO_DIR.resolve()):
        return "VIDEO"
    if resolved.is_relative_to(MUSIC_DIR.resolve()):
        return "AUDIO"
    if resolved.is_relative_to(IMAGE_DIR.resolve()):
        return "IMAGE"
    return None


def file_to_info(path: Path) -> Optional[DownloadedFileInfo]:
    if not path.exists() or not path.is_file():
        return None
    if path.name.endswith((".part", ".ytdl", ".temp", ".tmp")):
        return None
    kind = classify_file(path)
    if not kind:
        return None
    stat = path.stat()
    rel = path.resolve().relative_to(DOWNLOADS_DIR.resolve()).as_posix()
    mime, _ = mimetypes.guess_type(path.name)
    if not mime:
        mime = (
            "video/mp4"
            if kind == "VIDEO"
            else "audio/mpeg"
            if kind == "AUDIO"
            else "image/jpeg"
        )
    return DownloadedFileInfo(
        id=encode_file_id(rel),
        name=path.name,
        relative_path=rel,
        kind=kind,
        size_bytes=stat.st_size,
        modified_ts=stat.st_mtime,
        mime_type=mime,
    )


def list_library(kind: Optional[str] = None, query: str = "") -> List[DownloadedFileInfo]:
    ensure_directories()
    items: List[DownloadedFileInfo] = []
    q = query.strip().lower()
    kind_upper = kind.upper() if kind else None

    for path in DOWNLOADS_DIR.rglob("*"):
        if not path.is_file():
            continue
        info = file_to_info(path)
        if not info:
            continue
        if kind_upper and kind_upper != "ALL" and info.kind != kind_upper:
            continue
        if q and q not in info.name.lower():
            continue
        items.append(info)

    items.sort(key=lambda x: x.modified_ts, reverse=True)
    return items


def delete_library_file(file_id: str) -> bool:
    path = decode_file_id(file_id)
    if not path:
        return False
    try:
        path.unlink()
        return True
    except OSError:
        return False


def get_storage_stats() -> Dict[str, int]:
    ensure_directories()
    stats = {"video_count": 0, "audio_count": 0, "image_count": 0, "total_bytes": 0}
    for item in list_library():
        stats["total_bytes"] += item.size_bytes
        if item.kind == "VIDEO":
            stats["video_count"] += 1
        elif item.kind == "AUDIO":
            stats["audio_count"] += 1
        elif item.kind == "IMAGE":
            stats["image_count"] += 1
    return stats
