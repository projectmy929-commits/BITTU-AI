"""Local multilingual embeddings for BITTU memory and Knowledge Vault.

The ONNX model runs on the API host; no external embedding API or paid key is used.
The current database columns are vector(1536), so the normalized 384-d model
output is zero-padded to 1536. Appending zeros preserves cosine similarity.
"""
from __future__ import annotations

import logging
import math
import os
from threading import Lock
from typing import Optional, Sequence

logger = logging.getLogger("BITTU.EMBEDDINGS")


class EmbeddingService:
    # Keep in sync with the existing Supabase vector(1536) columns and RPCs.
    DIMENSIONS = 1536
    MODEL_DIMENSIONS = 384
    MODEL = "sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2"

    def __init__(self) -> None:
        self.enabled = os.getenv("BITTU_EMBEDDINGS_ENABLED", "false").strip().lower() in {
            "1", "true", "yes", "on"
        }
        self.model_name = self.MODEL
        self.cache_dir = os.getenv("FASTEMBED_CACHE_PATH", "").strip() or None
        self._model = None
        self._model_loaded = False
        self._model_lock = Lock()
        self.last_error: Optional[str] = None

    @property
    def available(self) -> bool:
        # Model download/initialization is lazy; this reports configured capability.
        return bool(self.enabled)

    def _get_model(self):
        if self._model is not None:
            return self._model
        with self._model_lock:
            if self._model is None:
                try:
                    from fastembed import TextEmbedding

                    self._model = TextEmbedding(
                        model_name=self.model_name,
                        cache_dir=self.cache_dir,
                        threads=1,
                        cuda=False,
                        lazy_load=True,
                        enable_cpu_mem_arena=False,
                        max_batch_tokens=512,
                    )
                except Exception as exc:
                    self.last_error = type(exc).__name__
                    logger.warning(
                        "local_embedding_model_initialization_failed type=%s",
                        self.last_error,
                    )
                    raise RuntimeError(
                        "BITTU local semantic model could not be initialized."
                    ) from exc
        return self._model

    @classmethod
    def _normalize(cls, values: Sequence[float]) -> list[float]:
        if len(values) != cls.MODEL_DIMENSIONS:
            raise ValueError("Local embedding model returned an unexpected vector size.")
        vector = [float(value) for value in values]
        if not all(math.isfinite(value) for value in vector):
            raise ValueError("Local embedding model returned a non-finite vector.")
        norm = math.sqrt(sum(value * value for value in vector))
        if norm <= 0:
            raise ValueError("Local embedding model returned an empty vector.")
        normalized = [value / norm for value in vector]
        # Existing Supabase columns are vector(1536). Zero padding keeps cosine
        # distances unchanged, while avoiding a destructive schema migration.
        return normalized + ([0.0] * (cls.DIMENSIONS - cls.MODEL_DIMENSIONS))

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
            model = self._get_model()
            # This multilingual sentence-transformer does not require E5 query/
            # passage prefixes. Keep batches small for the Render free instance.
            with self._model_lock:
                raw_vectors = list(model.embed(clean, batch_size=min(2, len(clean))))
                self._model_loaded = True
            if len(raw_vectors) != len(clean):
                raise ValueError("Local embedding model returned an incomplete batch.")
            vectors = [self._normalize(values) for values in raw_vectors]
            self.last_error = None
            return vectors
        except Exception as exc:
            self.last_error = type(exc).__name__
            logger.warning("local_embedding_request_failed type=%s", self.last_error)
            raise RuntimeError(
                "BITTU local semantic embeddings are temporarily unavailable."
            ) from exc

    def embed_one(
        self, text: str, task_type: str = "RETRIEVAL_QUERY"
    ) -> Optional[list[float]]:
        result = self.embed_many([text], task_type=task_type)
        return result[0] if result else None

    def warmup(self) -> bool:
        """Load the local model without requiring an authenticated customer request."""
        if not self.available:
            return False
        try:
            return self.embed_one("BITTU semantic model warmup") is not None
        except Exception:
            return False

    def status(self) -> dict:
        return {
            "enabled": self.enabled,
            "available": self.available,
            "backend": "local_fastembed",
            "model": self.model_name,
            "dimensions": self.DIMENSIONS,
            "model_dimensions": self.MODEL_DIMENSIONS,
            "loaded": self._model_loaded,
            "last_error": self.last_error,
        }
