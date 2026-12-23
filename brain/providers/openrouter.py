"""
BITTU AI - OpenRouter Free Provider
Hy4 Flash is the single online AI model.
"""
import os
from typing import Optional


class OpenRouterProvider:
    """Single-model OpenRouter provider for BITTU online AI brain."""

    BASE_URL = "https://openrouter.ai/api/v1"
    DEFAULT_MODEL = "tencent/hy4-flash:free"

    def __init__(
        self,
        api_key: Optional[str] = None,
        model: Optional[str] = None,
    ):
        self.api_key = api_key or os.getenv("OPENROUTER_API_KEY")
        self.model = (
            model or os.getenv("OPENROUTER_MODEL") or self.DEFAULT_MODEL
        ).strip()
        self.client = None
        self.available = False
        self.last_error = None
        self.last_model = None

        self._validate_free_model(self.model, "primary")

        self._initialize()

    @staticmethod
    def _validate_free_model(model: str, role: str) -> None:
        """Prevent a configuration mistake from silently routing to a paid model."""
        if model != "openrouter/free" and not model.endswith(":free"):
            raise ValueError(
                f"OpenRouter {role} model must be a verified free model "
                "(:free suffix or openrouter/free)."
            )

    def _initialize(self):
        if not self.api_key:
            self.last_error = "OPENROUTER_API_KEY is not configured."
            return

        try:
            from openai import OpenAI

            self.client = OpenAI(
                api_key=self.api_key,
                base_url=self.BASE_URL,
                timeout=60.0,
                max_retries=0,
            )
            self.available = True
            self.last_error = None
        except ImportError:
            self.last_error = "OpenAI SDK is missing. Install the openai package."
        except Exception as exc:
            self.last_error = type(exc).__name__

    def generate(
        self,
        prompt: str,
        system_prompt: Optional[str] = None,
    ) -> str:
        """Generate using the one configured Hy4 Flash online model."""
        if not self.available or self.client is None:
            raise RuntimeError(self.last_error or "OpenRouter is unavailable.")

        if not isinstance(prompt, str) or not prompt.strip():
            raise ValueError("Prompt cannot be empty.")

        try:
            messages = []
            if system_prompt and system_prompt.strip():
                messages.append({
                    "role": "system",
                    "content": system_prompt.strip(),
                })
            messages.append({"role": "user", "content": prompt})

            response = self.client.chat.completions.create(
                model=self.model,
                messages=messages,
                max_tokens=384,
                stream=False,
            )

            choices = getattr(response, "choices", None) or []
            if not choices:
                raise RuntimeError("OpenRouter returned no completion choices.")

            answer = getattr(choices[0].message, "content", None)
            if not isinstance(answer, str) or not answer.strip():
                raise RuntimeError("OpenRouter returned an empty text response.")

            served_model = getattr(response, "model", None)
            self.last_model = (
                served_model.strip()
                if isinstance(served_model, str) and served_model.strip()
                else self.model
            )
            self.last_error = None
            return answer.strip()

        except Exception as exc:
            # Do not leak response bodies, credentials, or request headers to logs/status.
            self.last_error = type(exc).__name__
            raise RuntimeError(f"OpenRouter request failed ({type(exc).__name__}).") from exc

    def get_status(self) -> dict:
        return {
            "provider": "OpenRouter",
            "model": self.model,
            "last_model": self.last_model,
            "free_only": True,
            "available": self.available,
            "error": self.last_error,
        }
