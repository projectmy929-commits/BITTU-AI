"""Local multilingual embeddings for BITTU memory and Knowledge Vault.

The MIT-licensed multilingual E5-small ONNX model runs locally on the API host.
Its normalized 384-d vectors are zero-padded to the existing Supabase vector(1536)
columns. No external embedding API or paid embedding key is used.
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
    MODEL = "intfloat/multilingual-e5-small"
    MODEL_FILE = "onnx/model_O4.onnx"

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
        # Model download/initialization is opt-in and lazy.
        return bool(self.enabled)

    def _get_model(self):
        if self._model is not None:
            return self._model
        with self._model_lock:
            if self._model is None:
                try:
                    from fastembed import TextEmbedding
                    from fastembed.common.model_description import ModelSource, PoolingType

                    # FastEmbed exposes this ONNX model as a custom model. Pin the
                    # optimized O4 graph to keep its download around 235 MB rather
                    # than using the 470 MB full-precision graph on Render Free.
                    try:
                        TextEmbedding.add_custom_model(
                            model=self.MODEL,
                            pooling=PoolingType.MEAN,
                            normalization=True,
                            sources=ModelSource(hf=self.MODEL),
                            dim=self.MODEL_DIMENSIONS,
                            model_file=self.MODEL_FILE,
                            description="Multilingual E5 small, 512-token retrieval embeddings",
                            license="mit",
                            size_in_gb=0.24,
                        )
                    except ValueError as exc:
                        # Repeated warmup/model construction in the same process
                        # must not fail when FastEmbed already registered the model.
                        if "already registered" not in str(exc).lower():
                            raise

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
        # Zero padding preserves cosine similarity and avoids a schema migration.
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
            prefix = (
                "query: "
                if str(task_type).upper() == "RETRIEVAL_QUERY"
                else "passage: "
            )
            model_inputs = [prefix + text for text in clean]
            # E5 requires role prefixes for retrieval. Keep CPU use bounded on Render.
            with self._model_lock:
                raw_vectors = list(model.embed(
                    model_inputs,
                    batch_size=min(2, len(model_inputs)),
                ))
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
            "max_tokens": 512,
            "loaded": self._model_loaded,
            "last_error": self.last_error,
        }
