import re
from typing import List
from urllib.parse import quote_plus

import httpx
import yt_dlp

from .config import DESKTOP_UA
from .models import SearchResponse, SearchResultItem, SearchSource
from .preview import format_duration


def search_media(query: str, source: SearchSource, page: int = 1, limit: int = 15) -> SearchResponse:
    q = query.strip()
    if not q:
        return SearchResponse(items=[], page=page, has_more=False)

    if source == SearchSource.YOUTUBE:
        return _search_youtube(q, page=page, limit=limit)
    return _search_tiktok(q, page=page, limit=limit)


def _search_youtube(query: str, page: int, limit: int) -> SearchResponse:
    total_needed = page * limit
    start_idx = (page - 1) * limit

    opts = {
        "quiet": True,
        "no_warnings": True,
        "extract_flat": True,
        "skip_download": True,
        "socket_timeout": 15,
        "http_headers": {"User-Agent": DESKTOP_UA},
    }

    with yt_dlp.YoutubeDL(opts) as ydl:
        info = ydl.extract_info(f"ytsearch{total_needed}:{query}", download=False)

    entries = list((info or {}).get("entries") or [])
    page_entries = entries[start_idx:total_needed]

    items: List[SearchResultItem] = []
    for entry in page_entries:
        if not isinstance(entry, dict):
            continue
        vid_id = entry.get("id") or ""
        if not vid_id:
            continue
        video_url = entry.get("url") or f"https://www.youtube.com/watch?v={vid_id}"
        if not video_url.startswith("http"):
            video_url = f"https://www.youtube.com/watch?v={vid_id}"
        thumbs = entry.get("thumbnails") or []
        thumb_url = (
            entry.get("thumbnail")
            or (thumbs[-1].get("url") if thumbs else None)
            or f"https://i.ytimg.com/vi/{vid_id}/hqdefault.jpg"
        )
        items.append(
            SearchResultItem(
                id=vid_id,
                title=entry.get("title") or "YouTube Video",
                author=entry.get("channel") or entry.get("uploader") or "YouTube",
                duration_text=format_duration(entry.get("duration")),
                thumbnail_url=thumb_url,
                video_url=video_url,
                source=SearchSource.YOUTUBE,
                view_count=entry.get("view_count"),
            )
        )

    has_more = len(entries) >= total_needed and page < 10
    return SearchResponse(items=items, page=page, has_more=has_more)


def _search_tiktok(query: str, page: int, limit: int) -> SearchResponse:
    """Fast TikTok search via tikwm feed/search API with graceful fallback."""
    cursor = (page - 1) * limit
    items: List[SearchResultItem] = []
    has_more = False

    try:
        with httpx.Client(timeout=10.0, follow_redirects=True) as client:
            resp = client.post(
                "https://www.tikwm.com/api/feed/search",
                data={"keywords": query, "count": str(limit), "cursor": str(cursor)},
                headers={"User-Agent": DESKTOP_UA},
            )
            data = resp.json()
            if data.get("code") == 0 and isinstance(data.get("data"), dict):
                payload = data["data"]
                videos = payload.get("videos") or []
                has_more = bool(payload.get("hasMore"))
                for v in videos:
                    vid_id = str(v.get("video_id") or v.get("aweme_id") or "")
                    author_obj = v.get("author") or {}
                    unique_id = author_obj.get("unique_id") or "tiktok"
                    nickname = author_obj.get("nickname") or unique_id
                    video_url = f"https://www.tiktok.com/@{unique_id}/video/{vid_id}" if vid_id else ""
                    if not video_url:
                        continue
                    items.append(
                        SearchResultItem(
                            id=vid_id,
                            title=v.get("title") or f"TikTok của {nickname}",
                            author=f"@{unique_id}",
                            duration_text=format_duration(v.get("duration")),
                            thumbnail_url=v.get("cover") or v.get("origin_cover"),
                            video_url=video_url,
                            source=SearchSource.TIKTOK,
                            view_count=v.get("play_count"),
                        )
                    )
    except Exception:
        pass

    # Fallback: lightweight web search for TikTok links if API is rate-limited
    if not items and page == 1:
        try:
            q_enc = quote_plus(f"site:tiktok.com {query}")
            with httpx.Client(timeout=8.0, follow_redirects=True) as client:
                html = client.get(
                    f"https://www.bing.com/search?q={q_enc}",
                    headers={"User-Agent": DESKTOP_UA},
                ).text
            found = re.findall(r"https://www\.tiktok\.com/@[\w.\-]+/video/\d+", html)
            seen = set()
            for u in found:
                if u in seen:
                    continue
                seen.add(u)
                vid_id = u.rsplit("/", 1)[-1]
                author = u.split("@", 1)[-1].split("/", 1)[0]
                items.append(
                    SearchResultItem(
                        id=vid_id,
                        title=f"TikTok Video #{vid_id[-6:]}",
                        author=f"@{author}",
                        duration_text="",
                        thumbnail_url=None,
                        video_url=u,
                        source=SearchSource.TIKTOK,
                    )
                )
                if len(items) >= limit:
                    break
        except Exception:
            pass

    return SearchResponse(items=items, page=page, has_more=has_more)
