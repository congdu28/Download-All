import asyncio
import os
import re
import shutil
import subprocess
import sys
import threading
import time
import uuid
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from typing import Dict, List, Optional, Set

import httpx
import yt_dlp

from .config import (
    COOKIES_FILE,
    DESKTOP_UA,
    IMAGE_DIR,
    MAX_CONCURRENT_DOWNLOADS,
    MUSIC_DIR,
    VIDEO_DIR,
    detect_platform,
    ensure_directories,
    is_safe_web_url,
)
from .library import file_to_info
from .models import (
    AudioFormat,
    DownloadRequest,
    DownloadTaskInfo,
    DownloadedFileInfo,
    MediaType,
    TaskStatus,
    VideoQuality,
)
from .preview import _fetch_tiktok_fast_meta


class DownloadCancelled(Exception):
    pass


VIDEO_FORMAT_MAP: Dict[VideoQuality, str] = {
    VideoQuality.BEST: "bestvideo[ext=mp4]+bestaudio[ext=m4a]/bestvideo+bestaudio/best[ext=mp4]/best",
    VideoQuality.Q4K: "bestvideo[height<=2160][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=2160]+bestaudio/best[height<=2160]",
    VideoQuality.Q2K: "bestvideo[height<=1440][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=1440]+bestaudio/best[height<=1440]",
    VideoQuality.Q1080: "bestvideo[height<=1080][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=1080]+bestaudio/best[height<=1080]",
    VideoQuality.Q720: "bestvideo[height<=720][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=720]+bestaudio/best[height<=720]",
    VideoQuality.Q480: "bestvideo[height<=480][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=480]+bestaudio/best[height<=480]",
}

QUALITY_LABELS: Dict[VideoQuality, str] = {
    VideoQuality.BEST: "Tốt nhất",
    VideoQuality.Q4K: "4K (2160p)",
    VideoQuality.Q2K: "2K (1440p)",
    VideoQuality.Q1080: "1080p",
    VideoQuality.Q720: "720p",
    VideoQuality.Q480: "480p",
}

AUDIO_LABELS: Dict[AudioFormat, str] = {
    AudioFormat.ORIGINAL: "Gốc (Opus/Best)",
    AudioFormat.MP3: "MP3 320k",
    AudioFormat.M4A: "M4A 192k",
    AudioFormat.FLAC: "FLAC Lossless",
}


def has_ffmpeg() -> bool:
    return shutil.which("ffmpeg") is not None


def has_aria2c() -> bool:
    return shutil.which("aria2c") is not None


def _sanitize_filename(name: str, fallback: str = "media") -> str:
    cleaned = re.sub(r'[<>:"/\\|?*\x00-\x1f]', "_", name).strip(". ")
    return cleaned[:120] if cleaned else fallback


def _fmt_speed(bps: Optional[float]) -> str:
    if not bps or bps <= 0:
        return ""
    if bps >= 1024 * 1024:
        return f"{bps / (1024 * 1024):.1f} MB/s"
    if bps >= 1024:
        return f"{bps / 1024:.0f} KB/s"
    return f"{int(bps)} B/s"


def _fmt_eta(seconds: Optional[float]) -> str:
    if seconds is None or seconds < 0:
        return ""
    s = int(seconds)
    m, sec = divmod(s, 60)
    h, m = divmod(m, 60)
    if h > 0:
        return f"{h}h{m:02d}m"
    if m > 0:
        return f"{m}m{sec:02d}s"
    return f"{sec}s"


class DownloadManager:
    def __init__(self) -> None:
        ensure_directories()
        self._lock = threading.Lock()
        self._tasks: Dict[str, DownloadTaskInfo] = {}
        self._cancel_events: Dict[str, threading.Event] = {}
        self._executor = ThreadPoolExecutor(
            max_workers=MAX_CONCURRENT_DOWNLOADS, thread_name_prefix="dl-worker"
        )
        self._loop: Optional[asyncio.AbstractEventLoop] = None
        self._subscribers: Set[asyncio.Queue] = set()

    def bind_loop(self, loop: asyncio.AbstractEventLoop) -> None:
        self._loop = loop

    def subscribe(self) -> asyncio.Queue:
        q: asyncio.Queue = asyncio.Queue(maxsize=100)
        self._subscribers.add(q)
        return q

    def unsubscribe(self, q: asyncio.Queue) -> None:
        self._subscribers.discard(q)

    def _broadcast(self, task: DownloadTaskInfo) -> None:
        if not self._loop or not self._subscribers:
            return
        payload = task.model_dump()
        for q in list(self._subscribers):
            def _put(queue: asyncio.Queue = q, data: dict = payload) -> None:
                try:
                    if queue.full():
                        queue.get_nowait()
                    queue.put_nowait(data)
                except Exception:
                    pass

            self._loop.call_soon_threadsafe(_put)

    def list_tasks(self) -> List[DownloadTaskInfo]:
        with self._lock:
            tasks = list(self._tasks.values())
        tasks.sort(key=lambda t: t.created_at, reverse=True)
        return tasks

    def get_task(self, task_id: str) -> Optional[DownloadTaskInfo]:
        with self._lock:
            return self._tasks.get(task_id)

    def clear_finished_tasks(self) -> int:
        removed = 0
        with self._lock:
            for tid in list(self._tasks.keys()):
                if self._tasks[tid].status in (
                    TaskStatus.COMPLETED,
                    TaskStatus.FAILED,
                    TaskStatus.CANCELLED,
                ):
                    self._tasks.pop(tid, None)
                    self._cancel_events.pop(tid, None)
                    removed += 1
        return removed

    def enqueue(self, req: DownloadRequest) -> DownloadTaskInfo:
        url = req.url.strip()
        if not is_safe_web_url(url):
            raise ValueError("Liên kết không hợp lệ hoặc không được phép truy cập.")

        now = time.time()
        task_id = uuid.uuid4().hex[:12]
        platform = detect_platform(url)

        if req.media_type == MediaType.VIDEO:
            q_label = QUALITY_LABELS[req.video_quality]
            if req.hifi_audio:
                q_label += " • Hi-Fi"
        elif req.media_type == MediaType.AUDIO:
            q_label = AUDIO_LABELS[req.audio_format]
        else:
            q_label = "Ảnh gốc"

        task = DownloadTaskInfo(
            task_id=task_id,
            url=url,
            platform=platform,
            title=url,
            media_type=req.media_type,
            quality_label=q_label,
            status=TaskStatus.QUEUED,
            progress=0.0,
            status_line="Đang xếp hàng tải...",
            created_at=now,
            updated_at=now,
        )
        cancel_ev = threading.Event()
        with self._lock:
            self._tasks[task_id] = task
            self._cancel_events[task_id] = cancel_ev

        self._broadcast(task)
        self._executor.submit(self._run_task, task_id, req, cancel_ev)
        return task

    def cancel(self, task_id: str) -> bool:
        with self._lock:
            ev = self._cancel_events.get(task_id)
            task = self._tasks.get(task_id)
            if not ev or not task:
                return False
            ev.set()
            if task.status == TaskStatus.QUEUED:
                task.status = TaskStatus.CANCELLED
                task.status_line = "Đã hủy"
                task.updated_at = time.time()
                self._broadcast(task)
            return True

    def _update(self, task_id: str, **fields) -> Optional[DownloadTaskInfo]:
        with self._lock:
            task = self._tasks.get(task_id)
            if not task:
                return None
            for k, v in fields.items():
                setattr(task, k, v)
            task.updated_at = time.time()
            snapshot = task.model_copy(deep=True)
        self._broadcast(snapshot)
        return snapshot

    def _run_task(self, task_id: str, req: DownloadRequest, cancel_ev: threading.Event) -> None:
        if cancel_ev.is_set():
            self._update(task_id, status=TaskStatus.CANCELLED, status_line="Đã hủy")
            return

        ensure_directories()
        self._update(task_id, status=TaskStatus.RUNNING, status_line="Đang kết nối...")

        try:
            if req.media_type == MediaType.IMAGE:
                files = self._download_images(task_id, req, cancel_ev)
            else:
                files = self._download_with_ytdlp(task_id, req, cancel_ev)

            if cancel_ev.is_set():
                self._update(task_id, status=TaskStatus.CANCELLED, status_line="Đã hủy")
                return

            self._update(
                task_id,
                status=TaskStatus.COMPLETED,
                progress=100.0,
                speed="",
                eta="",
                status_line=f"Hoàn tất ({len(files)} tệp)",
                files=files,
            )
        except DownloadCancelled:
            self._update(task_id, status=TaskStatus.CANCELLED, speed="", eta="", status_line="Đã hủy")
        except Exception as exc:
            msg = str(exc).strip() or "Lỗi không xác định khi tải xuống"
            # Strip ANSI escape codes from yt-dlp error strings
            msg = re.sub(r"\x1b\[[0-9;]*m", "", msg)
            self._update(
                task_id,
                status=TaskStatus.FAILED,
                speed="",
                eta="",
                error=msg[:400],
                status_line="Tải thất bại",
            )

    def _download_images(
        self, task_id: str, req: DownloadRequest, cancel_ev: threading.Event
    ) -> List[DownloadedFileInfo]:
        image_urls = [u for u in req.selected_image_urls if is_safe_web_url(u)]
        title_base = "image"

        if not image_urls:
            platform = detect_platform(req.url)
            if platform == "TikTok":
                tt = _fetch_tiktok_fast_meta(req.url)
                if tt and tt.get("images"):
                    image_urls = [u for u in tt["images"] if isinstance(u, str) and is_safe_web_url(u)]
                    title_base = _sanitize_filename(tt.get("title") or "tiktok_photo", "tiktok_photo")
            if not image_urls:
                image_urls = [req.url]

        self._update(task_id, title=title_base, status_line=f"Đang tải {len(image_urls)} ảnh...")
        saved_files: List[DownloadedFileInfo] = []
        stamp = int(time.time())

        with httpx.Client(timeout=20.0, follow_redirects=True, headers={"User-Agent": DESKTOP_UA}) as client:
            for idx, img_url in enumerate(image_urls, start=1):
                if cancel_ev.is_set():
                    raise DownloadCancelled()
                resp = client.get(img_url)
                resp.raise_for_status()
                ctype = (resp.headers.get("content-type") or "").lower()
                ext = ".jpg"
                if "png" in ctype:
                    ext = ".png"
                elif "webp" in ctype:
                    ext = ".webp"
                elif "gif" in ctype:
                    ext = ".gif"
                elif "avif" in ctype:
                    ext = ".avif"

                suffix = f"_{idx:02d}" if len(image_urls) > 1 else ""
                dest = IMAGE_DIR / f"{title_base}_{stamp}{suffix}{ext}"
                dest.write_bytes(resp.content)
                info = file_to_info(dest)
                if info:
                    saved_files.append(info)
                pct = (idx / len(image_urls)) * 100.0
                self._update(
                    task_id,
                    progress=round(pct, 1),
                    status_line=f"Đã tải {idx}/{len(image_urls)} ảnh",
                )

        if not saved_files:
            raise ValueError("Không tải được ảnh nào từ liên kết này.")
        return saved_files

    def _download_with_ytdlp(
        self, task_id: str, req: DownloadRequest, cancel_ev: threading.Event
    ) -> List[DownloadedFileInfo]:
        out_dir = MUSIC_DIR if req.media_type == MediaType.AUDIO else VIDEO_DIR
        ffmpeg_ok = has_ffmpeg()
        recorded_paths: List[Path] = []
        last_broadcast = [0.0]

        def progress_hook(d: dict) -> None:
            if cancel_ev.is_set():
                raise DownloadCancelled()
            status = d.get("status")
            now = time.time()
            if status == "downloading":
                if now - last_broadcast[0] < 0.25:
                    return
                last_broadcast[0] = now
                total = d.get("total_bytes") or d.get("total_bytes_estimate") or 0
                downloaded = d.get("downloaded_bytes") or 0
                pct = (downloaded / total * 100.0) if total > 0 else 0.0
                spd = _fmt_speed(d.get("speed"))
                eta = _fmt_eta(d.get("eta"))
                self._update(
                    task_id,
                    status=TaskStatus.RUNNING,
                    progress=round(min(pct, 99.5), 1),
                    speed=spd,
                    eta=eta,
                    status_line=f"Đang tải {pct:.1f}%",
                )
            elif status == "finished":
                fn = d.get("filename")
                if fn:
                    p = Path(fn)
                    if p.exists():
                        recorded_paths.append(p)
                self._update(
                    task_id,
                    status=TaskStatus.PROCESSING,
                    progress=99.0,
                    speed="",
                    eta="",
                    status_line="Đang ghép & xử lý FFmpeg...",
                )

        def postprocessor_hook(d: dict) -> None:
            if cancel_ev.is_set():
                raise DownloadCancelled()
            if d.get("status") == "finished":
                info_dict = d.get("info_dict") or {}
                fp = info_dict.get("filepath") or info_dict.get("_filename")
                if fp:
                    p = Path(fp)
                    if p.exists():
                        recorded_paths.append(p)

        opts: dict = {
            "outtmpl": str(out_dir / "%(title).110B [%(id)s].%(ext)s"),
            "noplaylist": not req.download_playlist,
            "quiet": True,
            "no_warnings": True,
            "restrictfilenames": False,
            "windowsfilenames": True,
            "socket_timeout": 20,
            "retries": 5,
            "fragment_retries": 5,
            "http_headers": {"User-Agent": DESKTOP_UA},
            "progress_hooks": [progress_hook],
            "postprocessor_hooks": [postprocessor_hook],
            "nocolor": True,
        }

        if req.use_cookies and COOKIES_FILE.exists() and COOKIES_FILE.stat().st_size > 0:
            opts["cookiefile"] = str(COOKIES_FILE)

        if req.use_aria2c and has_aria2c():
            opts["external_downloader"] = "aria2c"
            opts["external_downloader_args"] = {
                "aria2c": ["-x", "8", "-s", "8", "-k", "1M", "--summary-interval=1"]
            }

        postprocessors: List[dict] = []

        if req.media_type == MediaType.VIDEO:
            opts["format"] = VIDEO_FORMAT_MAP.get(req.video_quality, VIDEO_FORMAT_MAP[VideoQuality.BEST])
            if ffmpeg_ok:
                opts["merge_output_format"] = "mp4"
                if req.hifi_audio:
                    # Video Hi-Fi Boost: copy video stream, re-encode audio to high-bitrate AAC 256k with loudnorm
                    opts["postprocessor_args"] = {
                        "Merger+ffmpeg": [
                            "-c:v", "copy",
                            "-c:a", "aac",
                            "-b:a", "256k",
                            "-ar", "48000",
                            "-af", "loudnorm=I=-14:TP=-1.5:LRA=11",
                        ]
                    }
        else:
            # AUDIO mode
            if req.audio_format == AudioFormat.ORIGINAL:
                opts["format"] = "bestaudio/best"
                if ffmpeg_ok:
                    postprocessors.append({"key": "FFmpegMetadata"})
            elif req.audio_format == AudioFormat.MP3:
                opts["format"] = "bestaudio/best"
                if ffmpeg_ok:
                    postprocessors.append(
                        {
                            "key": "FFmpegExtractAudio",
                            "preferredcodec": "mp3",
                            "preferredquality": "320",
                        }
                    )
                    postprocessors.append({"key": "FFmpegMetadata"})
            elif req.audio_format == AudioFormat.M4A:
                opts["format"] = "bestaudio[ext=m4a]/bestaudio/best"
                if ffmpeg_ok:
                    postprocessors.append(
                        {
                            "key": "FFmpegExtractAudio",
                            "preferredcodec": "m4a",
                            "preferredquality": "192",
                        }
                    )
                    postprocessors.append({"key": "FFmpegMetadata"})
            elif req.audio_format == AudioFormat.FLAC:
                opts["format"] = "bestaudio/best"
                if ffmpeg_ok:
                    postprocessors.append(
                        {
                            "key": "FFmpegExtractAudio",
                            "preferredcodec": "flac",
                        }
                    )
                    postprocessors.append({"key": "FFmpegMetadata"})

        if postprocessors:
            opts["postprocessors"] = postprocessors

        before_snapshot = {p.resolve() for p in out_dir.glob("*") if p.is_file()}

        with yt_dlp.YoutubeDL(opts) as ydl:
            info = ydl.extract_info(req.url, download=False)
            if cancel_ev.is_set():
                raise DownloadCancelled()
            if isinstance(info, dict):
                title = info.get("title") or req.url
                thumb = info.get("thumbnail")
                self._update(task_id, title=title, thumbnail=thumb, status_line="Đang bắt đầu tải...")

            result_info = ydl.extract_info(req.url, download=True)

            # Collect final file paths
            if isinstance(result_info, dict):
                entries = result_info.get("entries") or [result_info]
                for entry in entries:
                    if not isinstance(entry, dict):
                        continue
                    for key in ("requested_downloads",):
                        for rd in entry.get(key) or []:
                            fp = rd.get("filepath")
                            if fp and Path(fp).exists():
                                recorded_paths.append(Path(fp))
                    fp2 = entry.get("_filename") or entry.get("filepath")
                    if fp2 and Path(fp2).exists():
                        recorded_paths.append(Path(fp2))

        after_snapshot = {p.resolve() for p in out_dir.glob("*") if p.is_file()}
        new_files = list(after_snapshot - before_snapshot)

        # Deduplicate existing files, preferring postprocessed/new files
        seen: Set[Path] = set()
        final_infos: List[DownloadedFileInfo] = []
        for p in list(reversed(recorded_paths)) + new_files:
            rp = p.resolve()
            if rp in seen or not rp.exists():
                continue
            seen.add(rp)
            fi = file_to_info(rp)
            if fi:
                final_infos.append(fi)

        return final_infos


def update_yt_dlp_core() -> dict:
    """Upgrade yt-dlp using pip inside the current Python environment."""
    old_ver = getattr(yt_dlp.version, "__version__", "unknown")
    proc = subprocess.run(
        [sys.executable, "-m", "pip", "install", "--upgrade", "--no-cache-dir", "yt-dlp"],
        capture_output=True,
        text=True,
        timeout=180,
    )
    if proc.returncode != 0:
        err = (proc.stderr or proc.stdout or "Cập nhật thất bại").strip()
        raise RuntimeError(err[-400:])

    # Query new version from a fresh subprocess so we get the newly installed package version
    ver_proc = subprocess.run(
        [sys.executable, "-c", "import yt_dlp; print(yt_dlp.version.__version__)"],
        capture_output=True,
        text=True,
        timeout=15,
    )
    new_ver = ver_proc.stdout.strip() or old_ver
    return {
        "old_version": old_ver,
        "new_version": new_ver,
        "updated": new_ver != old_ver,
        "message": (
            f"Đã nâng cấp yt-dlp từ {old_ver} lên {new_ver}. Khởi động lại container để áp dụng hoàn toàn."
            if new_ver != old_ver
            else f"yt-dlp đã ở phiên bản mới nhất ({new_ver})."
        ),
    }


download_manager = DownloadManager()
