"""Safe URL validation for public YouTube video analysis.

The service passes the normalized public URL to Gemini. It never downloads,
stores, or proxies the video bytes itself.
"""
import re
from urllib.parse import parse_qs, urlparse

_VIDEO_ID = re.compile(r"^[A-Za-z0-9_-]{11}$")
_ALLOWED_HOSTS = {
    "youtube.com", "www.youtube.com", "m.youtube.com",
    "music.youtube.com", "youtu.be",
}


def normalize_youtube_url(value: str) -> str:
    """Return a canonical HTTPS watch URL for a public YouTube video."""
    if not isinstance(value, str) or len(value) > 2048:
        raise ValueError("A valid YouTube video URL is required.")
    parsed = urlparse(value.strip())
    try:
        port = parsed.port
    except ValueError as exc:
        raise ValueError("YouTube link has an invalid port.") from exc
    if (
        parsed.scheme != "https"
        or parsed.hostname not in _ALLOWED_HOSTS
        or parsed.username
        or parsed.password
        or port not in (None, 443)
    ):
        raise ValueError("Only public YouTube video links are supported.")
    video_id = ""
    if parsed.hostname == "youtu.be":
        video_id = parsed.path.strip("/").split("/")[0]
    elif parsed.path == "/watch":
        video_id = parse_qs(parsed.query).get("v", [""])[0]
    else:
        parts = [part for part in parsed.path.split("/") if part]
        if len(parts) >= 2 and parts[0] in {"shorts", "live", "embed", "v"}:
            video_id = parts[1]
    if not _VIDEO_ID.fullmatch(video_id or ""):
        raise ValueError("YouTube link mein valid video ID nahi mila.")
    return f"https://www.youtube.com/watch?v={video_id}"
