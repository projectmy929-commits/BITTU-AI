
"""
BITTU AI - OpenAI Provider
Connects BITTU AI with the OpenAI API.
"""

from typing import Optional
import os


class OpenAIProvider:
    """OpenAI API provider."""

    def __init__(
        self,
        api_key: Optional[str] = None,
        model: Optional[str] = None
    ):
        self.api_key = api_key or os.getenv("OPENAI_API_KEY")
        self.model = model or os.getenv("OPENAI_MODEL") or "gpt-6-luna"
        self.client = None
        self.available = False
        self.last_error = None

        self._initialize()

    def _initialize(self):
        if not self.api_key:
            self.last_error = "OPENAI_API_KEY is not configured."
            return

        try:
            from openai import OpenAI

            self.client = OpenAI(api_key=self.api_key)
            self.available = True
            self.last_error = None

        except ImportError:
            self.last_error = (
                "OpenAI SDK is missing. Install the openai package."
            )

        except Exception as exc:
            self.last_error = str(exc)

    def generate(self, prompt: str) -> str:
        """Generate a response using OpenAI."""

        if not self.available or self.client is None:
            raise RuntimeError(
                self.last_error or "OpenAI is unavailable."
            )

        if not isinstance(prompt, str) or not prompt.strip():
            raise ValueError("Prompt cannot be empty.")

        try:
            response = self.client.responses.create(
                model=self.model,
                input=prompt
            )

            answer = getattr(response, "output_text", None)

            if not answer:
                raise RuntimeError(
                    "OpenAI returned an empty response."
                )

            return answer.strip()

        except Exception as exc:
            self.last_error = str(exc)
            raise RuntimeError(
                f"OpenAI request failed: {exc}"
            ) from exc

    def get_status(self) -> dict:
        return {
            "provider": "OpenAI",
            "model": self.model,
            "available": self.available,
            "error": self.last_error
        }
