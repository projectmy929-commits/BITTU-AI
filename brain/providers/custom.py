"""
BITTU AI - Custom OpenAI-compatible model endpoint.

Connects BITTU to a model endpoint controlled by the project owner, such as
an Ollama/vLLM/TGI OpenAI-compatible server. Credentials stay server-side.
"""
import os
from urllib.parse import urlsplit
from typing import Optional


class CustomProvider:
    """Owner-configured OpenAI-compatible endpoint."""

    def __init__(
        self,
        base_url: Optional[str] = None,
        api_key: Optional[str] = None,
        model: Optional[str] = None,
    ):
        self.base_url = (
            base_url or os.getenv("BITTU_MODEL_BASE_URL", "")
        ).strip().rstrip("/")
        self.api_key = api_key or os.getenv("BITTU_MODEL_API_KEY", "")
        self.model = (
            model or os.getenv("BITTU_MODEL_NAME", "")
        ).strip()
        self.client = None
        self.available = False
        self.last_error = None
        self.last_response_metadata = {}
        self.timeout = self._read_timeout()
        self.vision_enabled = os.getenv("BITTU_MODEL_VISION_ENABLED", "false").strip().lower() in {
            "1", "true", "yes", "on"
        }
        self._initialize()

    @staticmethod
    def _read_timeout() -> float:
        try:
            return max(3.0, min(20.0, float(os.getenv("BITTU_MODEL_TIMEOUT", "18"))))
        except (TypeError, ValueError):
            return 18.0

    @staticmethod
    def _is_allowed_url(value: str) -> bool:
        parsed = urlsplit(value)
        if parsed.scheme == "https" and parsed.hostname:
            return True
        # Permit loopback HTTP only for local development; never accept an
        # insecure remote endpoint from Render configuration.
        return (
            parsed.scheme == "http"
            and parsed.hostname in {"localhost", "127.0.0.1", "::1"}
        )

    def _initialize(self) -> None:
        if not self.base_url or not self.model:
            self.last_error = (
                "BITTU_MODEL_BASE_URL and BITTU_MODEL_NAME are not configured."
            )
            return
        if not self._is_allowed_url(self.base_url):
            self.last_error = "Custom model endpoint must use HTTPS (HTTP is allowed only for localhost)."
            return

        try:
            from openai import OpenAI

            self.client = OpenAI(
                api_key=self.api_key or "bittu-local-no-key",
                base_url=self.base_url,
                timeout=self.timeout,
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
        if not self.available or self.client is None:
            raise RuntimeError(self.last_error or "Custom model endpoint is unavailable.")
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
                max_tokens=320,
                stream=False,
            )
            choices = getattr(response, "choices", None) or []
            if not choices:
                raise RuntimeError("Custom model endpoint returned no completion choices.")
            answer = getattr(choices[0].message, "content", None)
            if not isinstance(answer, str) or not answer.strip():
                raise RuntimeError("Custom model endpoint returned an empty response.")
            self.last_error = None
            return answer.strip()
        except Exception as exc:
            # Do not expose provider response bodies, endpoint credentials or headers.
            self.last_error = type(exc).__name__
            raise RuntimeError(
                f"Custom model request failed ({type(exc).__name__})."
            ) from exc


    def generate_image(
        self,
        prompt: str,
        image_data_url: str,
        system_prompt: Optional[str] = None,
    ) -> str:
        """Analyze images only when the owner explicitly enables a vision-capable custom model."""
        if not self.available or self.client is None:
            raise RuntimeError(self.last_error or "Custom model endpoint is unavailable.")
        if not self.vision_enabled:
            raise RuntimeError("Custom model vision is not enabled.")
        if not isinstance(prompt, str) or not prompt.strip():
            raise ValueError("Prompt cannot be empty.")
        if not isinstance(image_data_url, str) or not image_data_url.startswith("data:image/jpeg;base64,"):
            raise ValueError("A validated JPEG data URL is required.")
        if len(image_data_url) > 6_000_000:
            raise ValueError("Image payload is too large.")

        messages = []
        if system_prompt and system_prompt.strip():
            messages.append({"role": "system", "content": system_prompt.strip()})
        messages.append({
            "role": "user",
            "content": [
                {"type": "text", "text": prompt.strip()},
                {"type": "image_url", "image_url": {"url": image_data_url}},
            ],
        })
        try:
            response = self.client.chat.completions.create(
                model=self.model,
                messages=messages,
                max_tokens=512,
                stream=False,
            )
            choices = getattr(response, "choices", None) or []
            if not choices:
                raise RuntimeError("Custom vision endpoint returned no completion choices.")
            message = getattr(choices[0], "message", None)
            content = getattr(message, "content", None) if message is not None else None
            if isinstance(content, str):
                answer = content.strip()
            elif isinstance(content, list):
                answer = "\\n".join(
                    str(part.get("text", "")).strip()
                    for part in content
                    if isinstance(part, dict) and isinstance(part.get("text"), str)
                ).strip()
            else:
                answer = ""
            if not answer:
                raise RuntimeError("Custom vision endpoint returned an empty response.")
            self.last_error = None
            self.last_response_metadata = {
                "requested_model": self.model,
                "served_model": str(getattr(response, "model", "") or self.model),
                "vision": True,
            }
            return answer
        except Exception as exc:
            self.last_error = type(exc).__name__
            raise RuntimeError(
                f"Custom vision request failed ({type(exc).__name__})."
            ) from exc

    def generate_stream(self, prompt: str, system_prompt: Optional[str] = None):
        """Yield deltas from the owner-controlled OpenAI-compatible model endpoint."""
        if not self.available or self.client is None:
            raise RuntimeError(self.last_error or "Custom model endpoint is unavailable.")
        if not isinstance(prompt, str) or not prompt.strip():
            raise ValueError("Prompt cannot be empty.")

        messages = []
        if system_prompt and system_prompt.strip():
            messages.append({"role": "system", "content": system_prompt.strip()})
        messages.append({"role": "user", "content": prompt.strip()})

        try:
            stream = self.client.chat.completions.create(
                model=self.model,
                messages=messages,
                max_tokens=320,
                stream=True,
            )
            yielded = False
            for chunk in stream:
                choices = getattr(chunk, "choices", None) or []
                if not choices:
                    continue
                delta = getattr(choices[0], "delta", None)
                content = getattr(delta, "content", None) if delta is not None else None
                if isinstance(content, str) and content:
                    yielded = True
                    yield content
            if not yielded:
                raise RuntimeError("Custom model endpoint returned an empty stream.")
            self.last_error = None
        except Exception as exc:
            self.last_error = type(exc).__name__
            raise RuntimeError(
                f"Custom model stream failed ({type(exc).__name__})."
            ) from exc

    def get_status(self) -> dict:
        return {
            "provider": "BITTU Custom Model",
            "model": self.model or None,
            "endpoint_configured": bool(self.base_url),
            "available": self.available,
            "vision_available": bool(self.available and self.vision_enabled),
            "error": self.last_error,
        }
