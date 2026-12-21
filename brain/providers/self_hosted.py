"""BITTU self-hosted OpenAI-compatible model provider.

Supports Ollama and other OpenAI-compatible inference servers. No hosted
provider is contacted by this adapter; the endpoint is configured by the
repository owner and API credentials remain server-side.
"""

import os
from urllib.parse import urlsplit
from typing import Optional


class SelfHostedProvider:
    """Single configured self-hosted model behind an OpenAI-compatible API."""

    DEFAULT_MODEL = "qwen2.5:1.5b"

    def __init__(
        self,
        base_url: Optional[str] = None,
        api_key: Optional[str] = None,
        model: Optional[str] = None,
    ) -> None:
        self.base_url = (
            base_url or os.getenv("SELF_HOSTED_AI_BASE_URL", "")
        ).strip().rstrip("/")
        self.api_key = api_key or os.getenv("SELF_HOSTED_AI_API_KEY", "")
        self.model = (
            model or os.getenv("SELF_HOSTED_AI_MODEL") or self.DEFAULT_MODEL
        ).strip()
        self.client = None
        self.available = False
        self.last_error = None

        if not self.base_url:
            self.last_error = "SELF_HOSTED_AI_BASE_URL is not configured."
            return

        try:
            self._validate_endpoint(self.base_url, self.api_key)
            from openai import OpenAI

            # Ollama's local OpenAI-compatible endpoint does not require a key;
            # the SDK still requires a non-empty api_key value.
            sdk_key = self.api_key or "ollama-local"
            self.client = OpenAI(
                api_key=sdk_key,
                base_url=self.base_url,
                timeout=90.0,
                max_retries=0,
            )
            self.available = True
        except ImportError:
            self.last_error = "OpenAI SDK is missing. Install the openai package."
        except ValueError as exc:
            self.last_error = str(exc)
        except Exception as exc:
            self.last_error = type(exc).__name__

    @staticmethod
    def _validate_endpoint(base_url: str, api_key: str = "") -> None:
        """Allow local HTTP for Ollama; require HTTPS + auth for remote hosts."""
        parsed = urlsplit(base_url)
        if parsed.scheme not in ("http", "https") or not parsed.hostname:
            raise ValueError("Self-hosted endpoint must be a valid HTTP(S) URL.")
        if parsed.username or parsed.password:
            raise ValueError("Do not place credentials inside the endpoint URL.")
        local_hosts = {"localhost", "127.0.0.1", "::1"}
        is_local = parsed.hostname.lower() in local_hosts
        if parsed.scheme != "https" and not is_local:
            raise ValueError("Remote self-hosted endpoints must use HTTPS.")
        if not is_local and not api_key:
            raise ValueError("Remote self-hosted endpoints require an API key.")

    def generate(self, prompt: str) -> str:
        """Generate through the one configured self-hosted model endpoint."""
        if not self.available or self.client is None:
            raise RuntimeError(self.last_error or "Self-hosted model is unavailable.")
        if not isinstance(prompt, str) or not prompt.strip():
            raise ValueError("Prompt cannot be empty.")

        try:
            response = self.client.chat.completions.create(
                model=self.model,
                messages=[{"role": "user", "content": prompt}],
                stream=False,
            )
            choices = getattr(response, "choices", None) or []
            if not choices:
                raise RuntimeError("Self-hosted endpoint returned no completion choices.")
            answer = getattr(choices[0].message, "content", None)
            if not isinstance(answer, str) or not answer.strip():
                raise RuntimeError("Self-hosted endpoint returned an empty response.")
            self.last_error = None
            return answer.strip()
        except Exception as exc:
            # Do not leak provider response bodies, headers, or credentials.
            self.last_error = type(exc).__name__
            raise RuntimeError(
                f"Self-hosted model request failed ({type(exc).__name__})."
            ) from exc

    def get_status(self) -> dict:
        parsed = urlsplit(self.base_url) if self.base_url else None
        is_local = bool(parsed and parsed.hostname in {"localhost", "127.0.0.1", "::1"})
        return {
            "provider": "self_hosted",
            "model": self.model,
            "endpoint_configured": bool(self.base_url),
            "endpoint_type": "local" if is_local else ("remote" if self.base_url else "unset"),
            "authentication_configured": bool(self.api_key) or is_local,
            "available": self.available,
            "error": self.last_error,
        }
