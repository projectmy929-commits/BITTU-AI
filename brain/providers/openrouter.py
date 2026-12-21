"""
BITTU AI - OpenRouter Free Provider
Hy4 Flash is primary; OpenRouter's free-model router is the free backup.
"""
import os
from typing import Optional


class OpenRouterProvider:
    """OpenRouter provider with a strictly free model fallback chain."""

    BASE_URL = "https://openrouter.ai/api/v1"
    DEFAULT_MODEL = "tencent/hy4-flash:free"
    DEFAULT_BACKUP_MODEL = "openrouter/free"

    def __init__(
        self,
        api_key: Optional[str] = None,
        model: Optional[str] = None,
        backup_model: Optional[str] = None,
    ):
        self.api_key = api_key or os.getenv("OPENROUTER_API_KEY")
        self.model = (
            model or os.getenv("OPENROUTER_MODEL") or self.DEFAULT_MODEL
        ).strip()
        backup_value = (
            backup_model
            if backup_model is not None
            else os.getenv("OPENROUTER_BACKUP_MODEL", self.DEFAULT_BACKUP_MODEL)
        )
        self.backup_model = (backup_value or "").strip() or None
        self.client = None
        self.available = False
        self.last_error = None
        self.last_model = None

        self._validate_free_model(self.model, "primary")
        if self.backup_model:
            self._validate_free_model(self.backup_model, "backup")
            if self.backup_model == self.model:
                raise ValueError("OpenRouter primary and backup models must differ.")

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

    def generate(self, prompt: str) -> str:
        """Generate using Hy4 Flash, falling back only to another free model."""
        if not self.available or self.client is None:
            raise RuntimeError(self.last_error or "OpenRouter is unavailable.")

        if not isinstance(prompt, str) or not prompt.strip():
            raise ValueError("Prompt cannot be empty.")

        request_options = {}
        if self.backup_model:
            # OpenRouter's models array is its native ordered model-fallback API.
            request_options["extra_body"] = {"models": [self.backup_model]}

        try:
            response = self.client.chat.completions.create(
                model=self.model,
                messages=[{"role": "user", "content": prompt}],
                stream=False,
                **request_options,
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
            "backup_model": self.backup_model,
            "last_model": self.last_model,
            "free_only": True,
            "available": self.available,
            "error": self.last_error,
        }
