"""
BITTU AI - HAPI-1 provider adapter.

Connects BITTU to the owner's HAPI Personal API. HAPI uses its own
X-HAPI-Key authentication and currently supports non-streaming chat only.
"""
import os
from urllib.parse import urlsplit

import requests


class HAPIProvider:
    """HAPI-1 cloud API adapter; readiness is checked at request time."""

    def __init__(
        self,
        base_url=None,
        api_key=None,
        model=None,
        timeout=None,
    ):
        self.base_url = (
            base_url if base_url is not None else os.getenv("HAPI_BASE_URL", "")
        ).strip().rstrip("/")
        self.api_key = (
            api_key if api_key is not None else os.getenv("HAPI_API_KEY", "")
        ).strip()
        self.model = (
            model if model is not None else os.getenv("HAPI_MODEL_NAME", "hapi-scratch-v0")
        ).strip()
        self.timeout = self._read_timeout(timeout)
        self.available = False
        self.last_error = None

        if not self.base_url or not self.api_key:
            self.last_error = "HAPI_BASE_URL and HAPI_API_KEY are not configured."
        elif not self._is_allowed_url(self.base_url):
            self.last_error = "HAPI endpoint must use HTTPS (HTTP is allowed only for localhost)."

    @staticmethod
    def _read_timeout(value):
        raw = value if value is not None else os.getenv("HAPI_TIMEOUT", "45")
        try:
            return max(5.0, min(90.0, float(raw)))
        except (TypeError, ValueError):
            return 45.0

    @staticmethod
    def _is_allowed_url(value):
        parsed = urlsplit(value)
        if parsed.scheme == "https" and parsed.hostname:
            return True
        return (
            parsed.scheme == "http"
            and parsed.hostname in {"localhost", "127.0.0.1", "::1"}
        )

    def _check_readiness(self):
        if not self.base_url or not self.api_key or not self._is_allowed_url(self.base_url):
            self.available = False
            return False
        try:
            response = requests.get(
                f"{self.base_url}/health/ready",
                timeout=min(4.0, self.timeout),
            )
            payload = response.json() if response.headers.get("content-type", "").startswith("application/json") else {}
            self.available = response.status_code == 200 and payload.get("ready") is True
            self.last_error = None if self.available else "HAPI Brain is not ready."
        except requests.Timeout:
            self.available = False
            self.last_error = "HAPI readiness check timed out."
        except requests.RequestException as exc:
            self.available = False
            self.last_error = f"HAPI readiness check failed ({type(exc).__name__})."
        except ValueError:
            self.available = False
            self.last_error = "HAPI readiness endpoint returned invalid JSON."
        return self.available

    def generate(self, prompt, system_prompt=None):
        if not isinstance(prompt, str) or not prompt.strip():
            raise ValueError("Prompt cannot be empty.")
        if not self.available:
            raise RuntimeError(self.last_error or "HAPI Brain is not ready.")

        messages = []
        if system_prompt and system_prompt.strip():
            messages.append({"role": "system", "content": system_prompt.strip()})
        messages.append({"role": "user", "content": prompt.strip()})

        try:
            response = requests.post(
                f"{self.base_url}/v1/chat/completions",
                headers={
                    "X-HAPI-Key": self.api_key,
                    "Content-Type": "application/json",
                },
                json={
                    "model": self.model,
                    "messages": messages,
                    "temperature": 0.7,
                    "max_tokens": 320,
                    "stream": False,
                },
                timeout=self.timeout,
            )
            if response.status_code != 200:
                self.available = response.status_code not in {401, 403, 404}
                self.last_error = f"HAPI chat request failed (HTTP {response.status_code})."
                raise RuntimeError(self.last_error)
            payload = response.json()
            choices = payload.get("choices") or []
            answer = (
                choices[0].get("message", {}).get("content")
                if choices and isinstance(choices[0], dict)
                else None
            )
            if not isinstance(answer, str) or not answer.strip():
                self.last_error = "HAPI returned an empty response."
                raise RuntimeError(self.last_error)
            self.last_error = None
            self.available = True
            return answer.strip()
        except requests.Timeout as exc:
            self.last_error = "HAPI chat request timed out."
            raise RuntimeError(self.last_error) from exc
        except requests.RequestException as exc:
            self.last_error = f"HAPI chat request failed ({type(exc).__name__})."
            raise RuntimeError(self.last_error) from exc
        except ValueError as exc:
            self.last_error = "HAPI returned invalid JSON."
            raise RuntimeError(self.last_error) from exc

    def get_status(self):
        self._check_readiness()
        return {
            "provider": "HAPI-1",
            "model": self.model or None,
            "base_url_configured": bool(self.base_url),
            "api_key_configured": bool(self.api_key),
            "available": self.available,
            "streaming_available": False,
            "error": self.last_error,
        }
