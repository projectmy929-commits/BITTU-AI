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

    def test_chat_accepts_context_but_profile_memory_respects_database_limit(self):
        from backend.api_server import ChatRequest, MemoryUpdateRequest

        long_content = "m" * 19500
        chat = ChatRequest(
            message="What do you remember?",
            session_id="s" * 40,
            memory_context=long_content,
        )
        update = MemoryUpdateRequest(
            session_id="s" * 40,
            content="m" * 4000,
        )

        self.assertEqual(len(chat.memory_context), 19500)
        self.assertEqual(len(update.content), 4000)

    def test_prompt_bounds_large_memory_context_and_skips_old_error_placeholders(self):
        memory = MagicMock()
        offline = MagicMock()
        long_note = "x" * 19500

        brain = AIBrain(
            memory=memory,
            offline_brain=offline,
            ai_mode="offline",
        )

        prompt = brain._build_prompt(
            "What do you remember?",
            memory_context=long_note,
            conversation_history=[
                {"role": "assistant", "content": "AI model se text jawab nahi mila."},
                {"role": "user", "content": "Mera naam Hariom hai."},
                {"role": "assistant", "content": "Namaste Hariom."},
            ],
            include_global_memory=False,
        )

        self.assertIn("x" * 4000, prompt)
        self.assertNotIn("x" * 4001, prompt)
        self.assertNotIn("AI model se text jawab nahi mila", prompt)
        self.assertIn("Mera naam Hariom hai.", prompt)
        memory.get_history.assert_not_called()

    def test_profile_memory_merge_supports_full_snapshot_size(self):
        from backend.api_server import _merge_memory

        existing = "local:" + ("x" * 9800)
        incoming = "cloud:" + ("y" * 9800)
        merged = _merge_memory(existing, incoming)

        self.assertLessEqual(len(merged), 20000)
        self.assertIn("local:", merged)
        self.assertIn("cloud:", merged)

    def test_chat_context_retrieves_long_term_memory_without_persisting_it(self):
        from backend import api_server
        from unittest.mock import patch

        user_id = "123e4567-e89b-12d3-a456-426614174000"
        session_id = "bittu-v2-owner-12345678-1234-1234-1234-123456789abc"
        access_token = "verified-test-token"
        history = [{"role": "user", "content": "previous question"}]

        with (
            patch.object(api_server.cloud_memory, "get_history", return_value=history),
            patch.object(api_server.cloud_memory, "get_memory", return_value="profile fact"),
            patch.object(api_server.cloud_memory, "save_memory") as save_memory,
            patch.object(
                api_server,
                "_retrieve_long_term_memory_context",
                return_value="retrieved memory fact\\nknowledge vault fact",
            ),
        ):
            loaded_history, prompt_memory = api_server._load_chat_memory_context(
                user_id, session_id, access_token, "client profile note", "current question"
            )

        self.assertEqual(loaded_history, history)
        self.assertEqual(
            prompt_memory,
            "retrieved memory fact\\nknowledge vault fact\\nprofile fact\\nclient profile note",
        )
        save_memory.assert_called_once_with(
            user_id, session_id, access_token, "profile fact\\nclient profile note"
        )
        self.assertNotIn("retrieved memory fact", save_memory.call_args.args[3])
        self.assertNotIn("knowledge vault fact", save_memory.call_args.args[3])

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
