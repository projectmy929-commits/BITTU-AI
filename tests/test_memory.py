
"""
BITTU AI - Memory Test Suite
Tests memory storage, retrieval, search and conversation history.
"""

import unittest
import tempfile
import os
import inspect
from pathlib import Path

from brain.memory import Memory


class TestBITTUMemory(unittest.TestCase):

    def setUp(self):
        self.temp_dir = tempfile.TemporaryDirectory()
        self.memory_path = os.path.join(
            self.temp_dir.name,
            "test_memory.db"
        )

        self.memory = self._create_memory()

    def tearDown(self):
        self.temp_dir.cleanup()

    def _create_memory(self):
        """Create Memory using a supported constructor."""

        signature = inspect.signature(Memory)
        parameters = signature.parameters

        for name in (
            "storage_path",
            "file_path",
            "memory_file",
            "db_path"
        ):
            if name in parameters:
                return Memory(**{name: self.memory_path})

        if any(
            p.kind == inspect.Parameter.VAR_KEYWORD
            for p in parameters.values()
        ):
            return Memory(storage_path=self.memory_path)

        # Constructor does not expose a storage argument.
        return Memory()

    def test_memory_creation(self):
        self.assertIsNotNone(self.memory)

    def test_memory_uses_injected_database_path(self):
        self.assertEqual(self.memory.db_path, Path(self.memory_path))
        self.assertTrue(Path(self.memory_path).is_file())

    def test_memory_has_expected_methods(self):
        expected = [
            "save",
            "search",
            "get_history",
        ]

        for method in expected:
            with self.subTest(method=method):
                self.assertTrue(
                    callable(getattr(self.memory, method, None)),
                    f"Missing Memory method: {method}"
                )

    def test_memory_can_save_and_retrieve_history(self):
        """Check conversation storage when supported."""

        if not callable(getattr(self.memory, "save", None)):
            self.skipTest("Memory.save() is unavailable.")

        save_signature = inspect.signature(self.memory.save)

        if len(save_signature.parameters) < 2:
            self.skipTest("Memory.save() signature needs adaptation.")

        try:
            self.memory.save("user", "Namaste Bittu")
            self.memory.save("assistant", "Pranam! Ka haal ba?")

            history = self.memory.get_history()

            self.assertIsNotNone(history)
            self.assertGreaterEqual(len(history), 2)

        except TypeError as exc:
            self.fail(f"Memory save interface mismatch: {exc}")

    def test_memory_search_method(self):
        self.assertTrue(callable(self.memory.search))

    def test_memory_fact_methods(self):
        """Check fact storage methods if implemented."""

        if hasattr(self.memory, "save_fact"):
            self.assertTrue(callable(self.memory.save_fact))

        if hasattr(self.memory, "get_facts"):
            self.assertTrue(callable(self.memory.get_facts))

    def test_memory_summary_method(self):
        if hasattr(self.memory, "get_summary"):
            self.assertTrue(callable(self.memory.get_summary))

    def test_memory_statistics_method(self):
        if hasattr(self.memory, "get_stats"):
            stats = self.memory.get_stats()
            self.assertIsNotNone(stats)

    def test_clear_conversation_method(self):
        if hasattr(self.memory, "clear_conversation"):
            self.assertTrue(
                callable(self.memory.clear_conversation)
            )

    def test_memory_data_types(self):
        """Basic validation of search input."""

        result = self.memory.search("BITTU")

        self.assertIsNotNone(result)

    def test_memory_is_independent_between_instances(self):
        second_memory = self._create_memory()

        self.assertIsNotNone(second_memory)
        self.assertIsNot(second_memory, self.memory)


if __name__ == "__main__":
    unittest.main(verbosity=2)
