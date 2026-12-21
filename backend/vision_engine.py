"""Cloudflare-hosted vision analysis for BITTU; never provisions GPU compute."""

from __future__ import annotations

import base64
import binascii
import os
from typing import Optional

import requests


class VisionEngine:
    """Analyze a single image with the optional Cloudflare Workers AI vision model."""

    DEFAULT_MODEL = "@cf/meta/llama-3.2-11b-vision-instruct"
    MAX_IMAGE_BYTES = 4 * 1024 * 1024
    ALLOWED_MIME = {"image/jpeg", "image/png", "image/webp"}

    def __init__(
        self,
        account_id: Optional[str] = None,
        api_token: Optional[str] = None,
        model: Optional[str] = None,
        timeout: float = 45.0,
    ) -> None:
        self.account_id = (account_id or os.getenv("CLOUDFLARE_ACCOUNT_ID", "")).strip()
        self.api_token = (api_token or os.getenv("CLOUDFLARE_API_TOKEN", "")).strip()
        self.model = (
            model or os.getenv("CLOUDFLARE_VISION_MODEL") or self.DEFAULT_MODEL
        ).strip()
        self.timeout = max(5.0, min(float(timeout), 60.0))

    @classmethod
    def decode_image(cls, image_data: str) -> tuple[str, str]:
        if not isinstance(image_data, str) or not image_data.strip():
            raise ValueError("Image data is required.")
        raw = image_data.strip()
        mime = "image/jpeg"
        if raw.startswith("data:"):
            header, separator, encoded = raw.partition(",")
            if not separator:
                raise ValueError("Image data URI is malformed.")
            mime = header[5:].split(";", 1)[0].lower()
            raw = encoded
        if mime not in cls.ALLOWED_MIME:
            raise ValueError("Only JPEG, PNG, or WEBP images are supported.")
        try:
            image_bytes = base64.b64decode(raw, validate=True)
        except (binascii.Error, ValueError) as exc:
            raise ValueError("Image must be valid base64 data.") from exc
        if not image_bytes or len(image_bytes) > cls.MAX_IMAGE_BYTES:
            raise ValueError("Image must be between 1 byte and 4 MB.")
        signatures = {
            "image/jpeg": image_bytes.startswith(b"\xff\xd8\xff"),
            "image/png": image_bytes.startswith(b"\x89PNG\r\n\x1a\n"),
            "image/webp": len(image_bytes) >= 12 and image_bytes[:4] == b"RIFF" and image_bytes[8:12] == b"WEBP",
        }
        if not signatures.get(mime, False):
            raise ValueError("Image bytes do not match the declared image type.")
        return mime, base64.b64encode(image_bytes).decode("ascii")

    def analyze(self, image_data: str, prompt: str = "Describe this image in clear, useful detail.") -> dict:
        if not self.account_id or not self.api_token:
            raise RuntimeError("Cloudflare Workers AI is not configured.")
        if not isinstance(prompt, str) or not prompt.strip() or len(prompt) > 2000:
            raise ValueError("Prompt must contain 1 to 2000 characters.")

        mime, encoded = self.decode_image(image_data)
        data_uri = f"data:{mime};base64,{encoded}"
        url = (
            "https://api.cloudflare.com/client/v4/accounts/"
            + self.account_id
            + "/ai/run/"
            + self.model
        )
        try:
            response = requests.post(
                url,
                headers={
                    "Authorization": "Bearer " + self.api_token,
                    "Content-Type": "application/json",
                },
                json={
                    "messages": [{"role": "user", "content": prompt.strip()}],
                    "image": data_uri,
                    "max_tokens": 512,
                    "stream": False,
                },
                timeout=self.timeout,
            )
            response.raise_for_status()
            payload = response.json()
            result = payload.get("result") or {}
            answer = result.get("response") or result.get("description")
            if not isinstance(answer, str) or not answer.strip():
                raise RuntimeError("Vision model returned no text answer.")
            return {
                "success": True,
                "provider": "cloudflare_workers_ai",
                "model": self.model,
                "answer": answer.strip(),
            }
        except requests.RequestException as exc:
            raise RuntimeError(
                "Vision service is unavailable or its free daily quota is exhausted."
            ) from exc
