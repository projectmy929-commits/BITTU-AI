"""
BITTU AI - Gemini Provider
Connects BITTU AI with Google's Gemini API.
"""

from typing import Optional
import os


class GeminiProvider:
    """Google Gemini API provider."""

    def __init__(
        self,
        api_key: Optional[str] = None,
        model: Optional[str] = None,
    ):
        self.api_key = (
            api_key
            or os.getenv("GEMINI_API_KEY")
        )
        # Respect Render's GEMINI_MODEL setting. Gemini 2.5 Flash
        # is no longer available to new API users; use a current model
        # when no explicit model has been configured.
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

            self.client = genai.Client(
                api_key=self.api_key
            )
            self.available = True
            self.last_error = None

        except ImportError:
            self.last_error = (
                "Google GenAI SDK is missing. "
                "Install google-genai."
            )

        except Exception as exc:
            self.last_error = str(exc)

    def generate(self, prompt: str) -> str:
        """Generate a response using Gemini."""

        if not self.available or self.client is None:
            raise RuntimeError(
                self.last_error or "Gemini is unavailable."
            )

        if not isinstance(prompt, str) or not prompt.strip():
            raise ValueError("Prompt cannot be empty.")

        try:
            response = self.client.models.generate_content(
                model=self.model,
                contents=prompt
            )

            answer = getattr(response, "text", None)

            if not answer:
                raise RuntimeError(
                    "Gemini returned an empty response."
                )

            return answer.strip()

        except Exception as exc:
            self.last_error = str(exc)
            raise RuntimeError(
                f"Gemini request failed: {exc}"
            ) from exc

    def get_status(self) -> dict:
        return {
            "provider": "Gemini",
            "model": self.model,
            "available": self.available,
            "error": self.last_error
        }
