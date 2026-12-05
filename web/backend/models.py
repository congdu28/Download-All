from enum import Enum
from typing import Dict, List, Optional
from pydantic import BaseModel, Field


class MediaType(str, Enum):
    VIDEO = "VIDEO"
    AUDIO = "AUDIO"
    IMAGE = "IMAGE"


class VideoQuality(str, Enum):
    BEST = "BEST"
    Q4K = "Q4K"
    Q2K = "Q2K"
    Q1080 = "Q1080"
    Q720 = "Q720"
    Q480 = "Q480"


class AudioFormat(str, Enum):
    ORIGINAL = "ORIGINAL"
    MP3 = "MP3"
    M4A = "M4A"
    FLAC = "FLAC"


class SearchSource(str, Enum):
    YOUTUBE = "YOUTUBE"
    TIKTOK = "TIKTOK"


class TaskStatus(str, Enum):
    QUEUED = "QUEUED"
    RUNNING = "RUNNING"
    PROCESSING = "PROCESSING"
    COMPLETED = "COMPLETED"
    FAILED = "FAILED"
    CANCELLED = "CANCELLED"


class DownloadRequest(BaseModel):
    url: str = Field(..., min_length=4, max_length=4096)
    media_type: MediaType = MediaType.VIDEO
    video_quality: VideoQuality = VideoQuality.BEST
    audio_format: AudioFormat = AudioFormat.ORIGINAL
    hifi_audio: bool = False
    download_playlist: bool = False
    use_aria2c: bool = True
    use_cookies: bool = True
    selected_image_urls: List[str] = Field(default_factory=list)


class DownloadedFileInfo(BaseModel):
    id: str
    name: str
    relative_path: str
    kind: str  # VIDEO | AUDIO | IMAGE
    size_bytes: int
    modified_ts: float
    mime_type: str


class DownloadTaskInfo(BaseModel):
    task_id: str
    url: str
    platform: str
    title: str = ""
    thumbnail: Optional[str] = None
    media_type: MediaType
    quality_label: str = ""
    status: TaskStatus = TaskStatus.QUEUED
    progress: float = 0.0
    speed: str = ""
    eta: str = ""
    status_line: str = "Đang chờ..."
    error: Optional[str] = None
    files: List[DownloadedFileInfo] = Field(default_factory=list)
    created_at: float
    updated_at: float


class PreviewRequest(BaseModel):
    url: str = Field(..., min_length=4, max_length=4096)
    use_cookies: bool = True


class LinkMetadata(BaseModel):
    url: str
    platform: str
    title: str
    uploader: str = ""
    duration: Optional[int] = None
    duration_text: str = ""
    thumbnail: Optional[str] = None
    is_playlist: bool = False
    playlist_count: int = 0
    images: List[str] = Field(default_factory=list)
    available_heights: List[int] = Field(default_factory=list)


class StreamPreviewRequest(BaseModel):
    url: str = Field(..., min_length=4, max_length=4096)
    prefer_audio: bool = False
    use_cookies: bool = True


class StreamPreviewResponse(BaseModel):
    stream_id: str
    proxy_url: str
    is_audio_only: bool = False
    title: str = ""
    thumbnail: Optional[str] = None
    platform: str = "Web"


class SearchRequest(BaseModel):
    query: str = Field(..., min_length=1, max_length=300)
    source: SearchSource = SearchSource.YOUTUBE
    page: int = Field(default=1, ge=1, le=20)
    limit: int = Field(default=15, ge=5, le=30)


class SearchResultItem(BaseModel):
    id: str
    title: str
    author: str
    duration_text: str = ""
    thumbnail_url: Optional[str] = None
    video_url: str
    source: SearchSource
    view_count: Optional[int] = None


class SearchResponse(BaseModel):
    items: List[SearchResultItem]
    page: int
    has_more: bool


class CookieTextRequest(BaseModel):
    content: str = Field(..., min_length=1, max_length=5_000_000)


class AuthLoginRequest(BaseModel):
    password: str


class EngineInfoResponse(BaseModel):
    app_version: str
    yt_dlp_version: str
    ffmpeg_available: bool
    aria2c_available: bool
    has_cookies: bool
    cookies_size_bytes: int
    cookies_updated_ts: Optional[float] = None
    max_concurrent: int
    auth_required: bool
    serverless_mode: bool = False
    storage_stats: Dict[str, int]


class DirectDownloadItem(BaseModel):
    title: str
    filename: str
    url: str
    download_token: str = ""
    kind: str  # VIDEO | AUDIO | IMAGE
    quality: str = ""
    ext: str = ""


class DirectDownloadResponse(BaseModel):
    platform: str
    title: str
    thumbnail: Optional[str] = None
    items: List[DirectDownloadItem] = Field(default_factory=list)
