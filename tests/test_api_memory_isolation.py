"""Regression tests for per-session API memory isolation."""

import unittest
from unittest.mock import MagicMock

from brain.ai_brain import AIBrain


class TestAPIMemoryIsolation(unittest.TestCase):

    def test_request_brains_have_isolated_result_state(self):
        from backend import api_server

        first = api_server._new_request_brain()
        second = api_server._new_request_brain()

        self.assertIs(first.router, second.router)
        self.assertIsNot(first.last_result, second.last_result)
        first.last_result["answer"] = "user A private response"
        self.assertNotIn("answer", second.last_result)

    def test_blocking_api_routes_use_fastapi_threadpool(self):
        import inspect
        from backend import api_server

        self.assertFalse(inspect.iscoroutinefunction(api_server.chat))
        self.assertFalse(inspect.iscoroutinefunction(api_server.get_memory))
        self.assertFalse(inspect.iscoroutinefunction(api_server.update_memory))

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

    def test_api_models_accept_full_memory_snapshot(self):
        from backend.api_server import ChatRequest, MemoryUpdateRequest

        long_content = "m" * 12000
        chat = ChatRequest(
            message="What do you remember?",
            session_id="s" * 40,
            memory_context=long_content,
        )
        update = MemoryUpdateRequest(
            session_id="s" * 40,
            content=long_content,
        )

        self.assertEqual(len(chat.memory_context), 12000)
        self.assertEqual(len(update.content), 12000)

    def test_prompt_keeps_full_memory_context_above_legacy_limit(self):
        memory = MagicMock()
        offline = MagicMock()
        long_note = "x" * 12000

        brain = AIBrain(
            memory=memory,
            offline_brain=offline,
            ai_mode="offline",
        )

        prompt = brain._build_prompt(
            "What do you remember?",
            memory_context=long_note,
            include_global_memory=False,
        )

        self.assertIn(long_note, prompt)
        memory.get_history.assert_not_called()

    def test_profile_memory_merge_supports_full_snapshot_size(self):
        from backend.api_server import _merge_memory

        existing = "local:" + ("x" * 7600)
        incoming = "cloud:" + ("y" * 7600)
        merged = _merge_memory(existing, incoming)

        self.assertLessEqual(len(merged), 19200)
        self.assertIn("local:", merged)
        self.assertIn("cloud:", merged)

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
