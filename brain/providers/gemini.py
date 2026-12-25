"""
BITTU AI - Gemini Provider
Connects BITTU AI with Google's Gemini API.
"""

from typing import Optional
import os
import time


class GeminiProvider:
    """Google Gemini API provider with transient-error retries."""

    RETRYABLE_STATUS_CODES = {408, 429, 500, 502, 503, 504}
    MAX_ATTEMPTS = 3

    def __init__(
        self,
        api_key: Optional[str] = None,
        model: Optional[str] = None,
    ):
        self.api_key = (
            api_key
            or os.getenv("GEMINI_API_KEY")
        )
        # Respect Render's GEMINI_MODEL setting.
        self.model = (
            model
            or os.getenv("GEMINI_MODEL")
            or "gemini-3.8-flash"
        )
        self.client = None
        self.available = False
        self.last_error = None

        self._initialize()

    def _initialize(self):
        if not self.api_key:
            self.last_error = "GEMINI_API_KEY is not configured."
            return

        try:
            from google import genai

            self.client = genai.Client(api_key=self.api_key)
            self.available = True
            self.last_error = None

        except ImportError:
            self.last_error = (
                "Google GenAI SDK is missing. Install google-genai."
            )

        except Exception as exc:
            self.last_error = str(exc)

    @classmethod
    def _is_retryable_error(cls, exc: Exception) -> bool:
        """Recognize temporary rate-limit and server-side failures."""
        status = (
            getattr(exc, "status_code", None)
            or getattr(exc, "code", None)
        )
        try:
            if int(status) in cls.RETRYABLE_STATUS_CODES:
                return True
        except (TypeError, ValueError):
            pass

        message = str(exc).lower()
        return any(
            token in message
            for token in (
                "408", "429", "500", "502", "503", "504",
                "service unavailable", "temporarily unavailable",
                "resource exhausted", "rate limit",
                "internal server error", "deadline exceeded",
            )
        )

    def generate(self, prompt: str) -> str:
        """Generate a response, retrying transient Gemini failures."""
        if not self.available or self.client is None:
            raise RuntimeError(
                self.last_error or "Gemini is unavailable."
            )

        if not isinstance(prompt, str) or not prompt.strip():
            raise ValueError("Prompt cannot be empty.")

        for attempt in range(self.MAX_ATTEMPTS):
            try:
                response = self.client.models.generate_content(
                    model=self.model,
                    contents=prompt,
                )
                answer = getattr(response, "text", None)

                if not answer or not answer.strip():
                    raise RuntimeError("Gemini returned an empty response.")

                self.last_error = None
                return answer.strip()

            except Exception as exc:
                self.last_error = str(exc)
                final_attempt = attempt == self.MAX_ATTEMPTS - 1

                if final_attempt or not self._is_retryable_error(exc):
                    raise RuntimeError(
                        f"Gemini request failed: {exc}"
                    ) from exc

                # Short exponential backoff: 1s, then 2s.
                time.sleep(2 ** attempt)

        raise RuntimeError("Gemini request failed after retries.")

    def generate_youtube_video(self, video_url: str, prompt: str) -> str:
        """Analyze a public YouTube video URL using Gemini's video input."""
        if not self.available or self.client is None:
            raise RuntimeError(self.last_error or "Gemini is unavailable.")
        if not isinstance(video_url, str) or not video_url.startswith("https://"):
            raise ValueError("A valid public HTTPS video URL is required.")
        if not isinstance(prompt, str) or not prompt.strip():
            raise ValueError("Video question cannot be empty.")
        try:
            from google.genai import types

            video_part = types.Part.from_uri(
                file_uri=video_url,
                mime_type="video/*",
            )
            response = self.client.models.generate_content(
                model=self.model,
                contents=[video_part, prompt],
            )
            answer = getattr(response, "text", None)
            if not answer or not answer.strip():
                raise RuntimeError("Gemini returned an empty video analysis.")
            self.last_error = None
            return answer.strip()
        except Exception as exc:
            self.last_error = str(exc)
            raise RuntimeError(f"Gemini video analysis failed: {exc}") from exc

    def get_status(self) -> dict:
        return {
            "provider": "Gemini",
            "model": self.model,
            "available": self.available,
            "error": self.last_error,
        }
