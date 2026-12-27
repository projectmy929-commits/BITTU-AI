"""Unit tests for BITTU's local multilingual embedding adapter."""
import math
import os
import unittest
from unittest.mock import MagicMock, patch

from backend.embeddings import EmbeddingService


class TestEmbeddingService(unittest.TestCase):
    def test_embeddings_can_be_disabled_by_configuration(self):
        with patch.dict(os.environ, {"BITTU_EMBEDDINGS_ENABLED": "false"}, clear=False):
            service = EmbeddingService()
        self.assertFalse(service.available)
        self.assertIsNone(service.embed_one("query"))

    def test_vectors_are_normalized_and_padded_for_existing_schema(self):
        values = [0.0] * 384
        values[0] = 3.0
        values[1] = 4.0
        normalized = EmbeddingService._normalize(values)
        self.assertEqual(len(normalized), 1536)
        self.assertAlmostEqual(normalized[0], 0.6, places=6)
        self.assertAlmostEqual(normalized[1], 0.8, places=6)
        self.assertEqual(normalized[384:], [0.0] * 1152)
        self.assertAlmostEqual(math.sqrt(sum(x * x for x in normalized)), 1.0, places=6)

    def test_invalid_embedding_dimensions_are_rejected(self):
        with self.assertRaises(ValueError):
            EmbeddingService._normalize([0.1, 0.2])

    def test_non_finite_vectors_are_rejected(self):
        values = [0.0] * 384
        values[4] = float("nan")
        with self.assertRaises(ValueError):
            EmbeddingService._normalize(values)

    def test_local_embedding_batch_uses_the_same_vector_format(self):
        with patch.dict(os.environ, {"BITTU_EMBEDDINGS_ENABLED": "true"}, clear=False):
            service = EmbeddingService()
        fake_model = MagicMock()
        first = [0.0] * 384
        first[0] = 1.0
        second = [0.0] * 384
        second[1] = 1.0
        fake_model.embed.return_value = iter([first, second])
        with patch.object(service, "_get_model", return_value=fake_model):
            vectors = service.embed_many(["Hindi query", "English passage"])
        self.assertEqual(len(vectors), 2)
        self.assertEqual(len(vectors[0]), 1536)
        self.assertEqual(len(vectors[1]), 1536)
        fake_model.embed.assert_called_once()


if __name__ == "__main__":
    unittest.main()
