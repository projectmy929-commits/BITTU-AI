"""Unit tests for the optional vector embedding adapter."""
import os
import unittest
from unittest.mock import patch

from backend.embeddings import EmbeddingService


class TestEmbeddingService(unittest.TestCase):
    def test_embeddings_are_off_when_feature_flag_is_missing(self):
        with patch.dict(os.environ, {"BITTU_EMBEDDINGS_ENABLED": "false"}, clear=False):
            service = EmbeddingService()
        self.assertFalse(service.available)
        self.assertEqual(service.status()["dimensions"], 1536)
        self.assertIsNone(service.embed_one("query"))

    def test_vectors_are_validated_and_normalized(self):
        values = [0.0] * 1536
        values[0] = 3.0
        values[1] = 4.0
        normalized = EmbeddingService._normalize(values)
        self.assertEqual(len(normalized), 1536)
        self.assertAlmostEqual(normalized[0], 0.6, places=6)
        self.assertAlmostEqual(normalized[1], 0.8, places=6)

    def test_invalid_embedding_dimensions_are_rejected(self):
        with self.assertRaises(ValueError):
            EmbeddingService._normalize([0.1, 0.2])


if __name__ == "__main__":
    unittest.main()
