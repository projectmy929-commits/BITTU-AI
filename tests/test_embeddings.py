"""Unit tests for BITTU's local multilingual embedding adapter."""
import math
import os
import unittest
from unittest.mock import MagicMock, patch

from backend.embeddings import EmbeddingService


class TestEmbeddingService(unittest.TestCase):
    def test_embeddings_are_disabled_by_default(self):
        with patch.dict(os.environ, {}, clear=True):
            service = EmbeddingService()
        self.assertFalse(service.available)
        self.assertIsNone(service.embed_one("query"))

    def test_embeddings_can_be_disabled_by_configuration(self):
        with patch.dict(os.environ, {"BITTU_EMBEDDINGS_ENABLED": "false"}, clear=False):
            service = EmbeddingService()
        self.assertFalse(service.available)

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

    def test_document_batch_uses_passage_prefix(self):
        with patch.dict(os.environ, {"BITTU_EMBEDDINGS_ENABLED": "true"}, clear=False):
            service = EmbeddingService()
        fake_model = MagicMock()
        first = [0.0] * 384
        first[0] = 1.0
        second = [0.0] * 384
        second[1] = 1.0
        fake_model.embed.return_value = iter([first, second])
        with patch.object(service, "_get_model", return_value=fake_model):
            vectors = service.embed_many(["Hindi content", "English content"])
        self.assertEqual(len(vectors), 2)
        self.assertEqual([len(vector) for vector in vectors], [1536, 1536])
        self.assertEqual(
            fake_model.embed.call_args.args[0],
            ["passage: Hindi content", "passage: English content"],
        )
        self.assertEqual(fake_model.embed.call_args.kwargs["batch_size"], 2)

    def test_query_uses_query_prefix(self):
        with patch.dict(os.environ, {"BITTU_EMBEDDINGS_ENABLED": "true"}, clear=False):
            service = EmbeddingService()
        fake_model = MagicMock()
        vector = [0.0] * 384
        vector[0] = 1.0
        fake_model.embed.return_value = iter([vector])
        with patch.object(service, "_get_model", return_value=fake_model):
            result = service.embed_one("Hindi question", task_type="RETRIEVAL_QUERY")
        self.assertEqual(len(result), 1536)
        self.assertEqual(fake_model.embed.call_args.args[0], ["query: Hindi question"])


if __name__ == "__main__":
    unittest.main()
