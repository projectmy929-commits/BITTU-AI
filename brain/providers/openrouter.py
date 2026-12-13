
"""
BITTU AI - OpenRouter Provider
Connects BITTU AI with OpenRouter API.
"""

from typing import Optional
import os


class OpenRouterProvider:
    """OpenRouter API provider."""

    BASE_URL = "https://openrouter.ai/api/v1"

    def __init__(
        self,
        api_key: Optional[str] = None,
        model: str = "openai/gpt-4.1-mini"
    ):
        self.api_key = (
            api_key or os.getenv("OPENROUTER_API_KEY")
        )
        self.model = model
        self.client = None
        self.available = False
        self.last_error = None

        self._initialize()

    def _initialize(self):
        if not self.api_key:
            self.last_error = (
                "OPENROUTER_API_KEY is not configured."
            )
            return

        try:
            from openai import OpenAI

            self.client = OpenAI(
                api_key=self.api_key,
                base_url=self.BASE_URL
            )
            self.available = True
            self.last_error = None

        except ImportError:
            self.last_error = (
                "OpenAI SDK is missing. Install the openai package."
            )

        except Exception as exc:
            self.last_error = str(exc)

    def generate(self, prompt: str) -> str:
        """Generate a response using OpenRouter."""

        if not self.available or self.client is None:
            raise RuntimeError(
                self.last_error or "OpenRouter is unavailable."
            )

        if not isinstance(prompt, str) or not prompt.strip():
            raise ValueError("Prompt cannot be empty.")

        try:
            response = self.client.chat.completions.create(
                model=self.model,
                messages=[
                    {
                        "role": "user",
                        "content": prompt
                    }
                ],
                stream=False
            )

            answer = response.choices[0].message.content

            if not answer:
                raise RuntimeError(
                    "OpenRouter returned an empty response."
                )

            return answer.strip()

        except Exception as exc:
            self.last_error = str(exc)
            raise RuntimeError(
                f"OpenRouter request failed: {exc}"
            ) from exc

    def get_status(self) -> dict:
        return {
            "provider": "OpenRouter",
            "model": self.model,
            "available": self.available,
            "error": self.last_error
        }
