"""Regression tests for per-session API memory isolation."""

import unittest
from unittest.mock import MagicMock

from brain.ai_brain import AIBrain


class TestAPIMemoryIsolation(unittest.TestCase):
    def test_prompt_does_not_read_shared_memory_when_disabled(self):
        memory = MagicMock()
        offline = MagicMock()
        offline.respond.return_value = "offline answer"

        brain = AIBrain(
            memory=memory,
            offline_brain=offline,
            ai_mode="offline",
        )

        prompt = brain._build_prompt(
            "hello",
            memory_context="local profile note",
            conversation_history=[{"role": "user", "content": "previous turn"}],
            include_global_memory=False,
        )

        self.assertIn("local profile note", prompt)
        self.assertIn("previous turn", prompt)
        memory.get_history.assert_not_called()
        memory.get_facts.assert_not_called()
        memory.get_summary.assert_not_called()

    def test_api_style_ask_does_not_write_shared_memory(self):
        memory = MagicMock()
        offline = MagicMock()
        offline.respond.return_value = "offline answer"

        brain = AIBrain(
            memory=memory,
            offline_brain=offline,
            ai_mode="offline",
        )

        answer = brain.ask("hello", persist_memory=False)

        self.assertEqual(answer, "offline answer")
        memory.save.assert_not_called()
        memory.get_history.assert_not_called()
        memory.get_facts.assert_not_called()
        memory.get_summary.assert_not_called()


if __name__ == "__main__":
    unittest.main()
