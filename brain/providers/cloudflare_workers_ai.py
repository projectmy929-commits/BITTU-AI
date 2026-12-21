"""Cloudflare Workers AI adapter for BITTU's zero-budget online mode.

This is hosted inference, not self-hosting: Cloudflare runs the open model.
The Workers Free daily quota is a hard service limit; this adapter never
switches to a paid provider when the quota or service is unavailable.
"""

import os
from typing import Optional


class CloudflareWorkersAIProvider:
    """Single Cloudflare Workers AI model using OpenAI-compatible chat API."""

    DEFAULT_MODEL = "@cf/meta/llama-3.2-3b-instruct"
    API_ROOT = "https://api.cloudflare.com/client/v4/accounts"

    def __init__(
        self,
        account_id: Optional[str] = None,
        api_token: Optional[str] = None,
        model: Optional[str] = None,
    ) -> None:
        self.account_id = (account_id or os.getenv("CLOUDFLARE_ACCOUNT_ID", "")).strip()
        self.api_token = (api_token or os.getenv("CLOUDFLARE_API_TOKEN", "")).strip()
        self.model = (
            model or os.getenv("CLOUDFLARE_AI_MODEL") or self.DEFAULT_MODEL
        ).strip()
        self.client = None
        self.available = False
        self.last_error = None

        if not self.account_id or not self.api_token:
            self.last_error = "CLOUDFLARE_ACCOUNT_ID and CLOUDFLARE_API_TOKEN are required."
            return

        try:
            from openai import OpenAI

            self.client = OpenAI(
                api_key=self.api_token,
                base_url=f"{self.API_ROOT}/{self.account_id}/ai/v1",
                timeout=60.0,
                max_retries=0,
            )
            self.available = True
        except ImportError:
            self.last_error = "OpenAI SDK is missing. Install the openai package."
        except Exception as exc:
            self.last_error = type(exc).__name__

    def generate(self, prompt: str) -> str:
        if not self.available or self.client is None:
            raise RuntimeError(self.last_error or "Cloudflare Workers AI is unavailable.")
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
                raise RuntimeError("Cloudflare Workers AI returned no completion choices.")
            answer = getattr(choices[0].message, "content", None)
            if not isinstance(answer, str) or not answer.strip():
                raise RuntimeError("Cloudflare Workers AI returned an empty response.")
            self.last_error = None
            return answer.strip()
        except Exception as exc:
            # Keep quota, authentication, and provider errors secret-safe.
            self.last_error = type(exc).__name__
            raise RuntimeError(
                f"Cloudflare Workers AI request failed ({type(exc).__name__}). "
                "Free quota or model availability may be exhausted."
            ) from exc

    def get_status(self) -> dict:
        return {
            "provider": "cloudflare_workers_ai",
            "model": self.model,
            "available": self.available,
            "free_tier_mode": True,
            "error": self.last_error,
            # Do not expose account IDs or API tokens in diagnostics.
        }
