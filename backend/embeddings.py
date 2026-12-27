"""Optional, bounded Gemini text embeddings for BITTU RAG.

Embedding generation is disabled by default. Enable only after confirming the
configured Gemini key is covered by an acceptable free quota/billing setup.
"""
from __future__ import annotations

import math
import os
import logging
from typing import Optional, Sequence

logger = logging.getLogger("BITTU.EMBEDDINGS")


class EmbeddingService:
    DIMENSIONS = 1536
    MODEL = "gemini-embedding-001"

    def __init__(self) -> None:
        self.enabled = os.getenv("BITTU_EMBEDDINGS_ENABLED", "false").strip().lower() in {
            "1", "true", "yes", "on"
        }
        self.model = (os.getenv("BITTU_EMBEDDING_MODEL") or self.MODEL).strip()
        self.client = None
        self.last_error: Optional[str] = None
        if not self.enabled:
            self.last_error = "Embeddings are disabled by configuration."
            return
        api_key = os.getenv("GEMINI_API_KEY", "").strip()
        if not api_key:
            self.last_error = "GEMINI_API_KEY is not configured."
            return
        try:
            from google import genai
            self.client = genai.Client(api_key=api_key)
        except Exception as exc:
            self.last_error = type(exc).__name__
            logger.warning("embedding_client_unavailable type=%s", self.last_error)

    @property
    def available(self) -> bool:
        return bool(self.enabled and self.client is not None)

    @classmethod
    def _normalize(cls, values: Sequence[float]) -> list[float]:
        if len(values) != cls.DIMENSIONS:
            raise ValueError("Embedding model returned an unexpected vector size.")
        vector = [float(value) for value in values]
        if not all(math.isfinite(value) for value in vector):
            raise ValueError("Embedding model returned a non-finite vector.")
        norm = math.sqrt(sum(value * value for value in vector))
        if norm <= 0:
            raise ValueError("Embedding model returned an empty vector.")
        return [value / norm for value in vector]

    def embed_many(
        self,
        texts: Sequence[str],
        task_type: str = "RETRIEVAL_DOCUMENT",
    ) -> Optional[list[list[float]]]:
        if not self.available:
            return None
        clean = [str(text).strip() for text in texts]
        if not clean:
            return []
        if len(clean) > 100:
            raise ValueError("Too many embedding inputs in one batch.")
        if any(not text or len(text) > 12000 for text in clean):
            raise ValueError("Embedding input is empty or too long.")
        try:
            from google.genai import types
            response = self.client.models.embed_content(
                model=self.model,
                contents=clean,
                config=types.EmbedContentConfig(
                    task_type=task_type,
                    output_dimensionality=self.DIMENSIONS,
                ),
            )
            embeddings = getattr(response, "embeddings", None) or []
            if len(embeddings) != len(clean):
                raise ValueError("Embedding model returned an incomplete batch.")
            vectors = [
                self._normalize(getattr(item, "values", None) or [])
                for item in embeddings
            ]
            self.last_error = None
            return vectors
        except Exception as exc:
            self.last_error = type(exc).__name__
            logger.warning("embedding_request_failed type=%s", self.last_error)
            raise RuntimeError("BITTU semantic embeddings are temporarily unavailable.") from exc

    def embed_one(self, text: str, task_type: str = "RETRIEVAL_QUERY") -> Optional[list[float]]:
        result = self.embed_many([text], task_type=task_type)
        return result[0] if result else None

    def status(self) -> dict:
        return {
            "enabled": self.enabled,
            "available": self.available,
            "model": self.model,
            "dimensions": self.DIMENSIONS,
        }
