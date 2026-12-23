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
    def _extract_text_content(message) -> str:
        """Handle both string and structured text-block completion content."""
        content = getattr(message, "content", None)
        if isinstance(content, str):
            return content.strip()
        if isinstance(content, list):
            parts = []
            for item in content:
                if isinstance(item, str):
                    text = item
                elif isinstance(item, dict):
                    text = item.get("text", "")
                else:
                    text = getattr(item, "text", "")
                if isinstance(text, str) and text.strip():
                    parts.append(text.strip())
            return "\n".join(parts).strip()
        return ""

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
                timeout=30.0,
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
                max_tokens=512,
                extra_body={
                    "reasoning": {
                        "effort": "low",
                        "exclude": True,
                    }
                },
                stream=False,
            )

            choices = getattr(response, "choices", None) or []
            if not choices:
                raise RuntimeError("OpenRouter returned no completion choices.")

            choice = choices[0]
            message = getattr(choice, "message", None)
            answer = self._extract_text_content(message) if message is not None else ""
            if not answer:
                finish_reason = str(getattr(choice, "finish_reason", None) or "unknown")
                refusal = getattr(message, "refusal", None) if message is not None else None
                if refusal:
                    raise RuntimeError("OpenRouter refused this request.")
                raise RuntimeError(
                    "OpenRouter returned no usable text "
                    f"(finish_reason={finish_reason})."
                )

            served_model = getattr(response, "model", None)
            self.last_model = (
                served_model.strip()
                if isinstance(served_model, str) and served_model.strip()
                else self.model
            )
            self.last_error = None
            return answer.strip()

        except RuntimeError as exc:
            # These messages are generated locally and contain no response body or secret.
            self.last_error = str(exc)[:120]
            raise
        except Exception as exc:
            # Preserve only safe HTTP status/type metadata, never the response body.
            status_code = getattr(exc, "status_code", None)
            safe_reason = f"HTTP_{status_code}" if isinstance(status_code, int) else type(exc).__name__
            self.last_error = safe_reason
            raise RuntimeError(f"OpenRouter request failed ({safe_reason}).") from exc

    def get_status(self) -> dict:
        return {
            "provider": "OpenRouter",
            "model": self.model,
            "last_model": self.last_model,
            "free_only": True,
            "available": self.available,
            "error": self.last_error,
        }
