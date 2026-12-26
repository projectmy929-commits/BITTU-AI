"""Unit tests for authenticated BITTU Supabase persistence."""

import unittest
from unittest.mock import MagicMock, patch

from backend.cloud_memory import CloudMemoryStore


class TestCloudMemoryStore(unittest.TestCase):
    def setUp(self):
        self.store = CloudMemoryStore(
            base_url="https://example.supabase.co",
            api_key="sb_publishable_test",
            timeout=3,
        )
        self.user_id = "123e4567-e89b-12d3-a456-426614174000"
        self.session_id = "bittu-v2-owner-123e4567-e89b-12d3-a456-426614174000"
        self.token = "user-access-token"
        self.request_id = "123e4567-e89b-12d3-a456-426614174001"

    @patch("backend.cloud_memory.requests.request")
    def test_save_memory_upserts_authenticated_user_memory(self, request):
        response = MagicMock()
        response.status_code = 204
        response.raise_for_status.return_value = None
        request.return_value = response

        self.store.save_memory(
            self.user_id, self.session_id, self.token, "remembered preference"
        )

        args, kwargs = request.call_args
        self.assertEqual(args[:2], (
            "POST",
            "https://example.supabase.co/rest/v1/bittu_session_memories?on_conflict=session_id",
        ))
        self.assertEqual(kwargs["json"], {
            "user_id": self.user_id,
            "session_id": self.session_id,
            "content": "remembered preference",
        })
        self.assertEqual(kwargs["headers"]["x-bittu-session"], self.session_id)
        self.assertEqual(kwargs["headers"]["Authorization"], "Bearer " + self.token)
        self.assertEqual(kwargs["headers"]["apikey"], "sb_publishable_test")
        self.assertEqual(
            kwargs["headers"]["Prefer"],
            "resolution=merge-duplicates,return=minimal",
        )
        response.raise_for_status.assert_called_once()

    @patch("backend.cloud_memory.requests.request")
    def test_save_memory_truncates_to_database_limit(self, request):
        response = MagicMock()
        response.status_code = 204
        response.raise_for_status.return_value = None
        request.return_value = response

        self.store.save_memory(
            self.user_id, self.session_id, self.token, "x" * 5000
        )

        self.assertEqual(len(request.call_args.kwargs["json"]["content"]), 4000)

    @patch("backend.cloud_memory.requests.request")
    def test_get_memory_scopes_by_user_and_session(self, request):
        response = MagicMock()
        response.raise_for_status.return_value = None
        response.json.return_value = [{"content": "cloud note"}]
        request.return_value = response

        self.assertEqual(
            self.store.get_memory(self.user_id, self.session_id, self.token),
            "cloud note",
        )
        args, kwargs = request.call_args
        self.assertEqual(args[0], "GET")
        self.assertIn("user_id=eq." + self.user_id, args[1])
        self.assertIn("session_id=eq.", args[1])
        self.assertEqual(kwargs["headers"]["x-bittu-session"], self.session_id)

    @patch("backend.cloud_memory.requests.request")
    def test_append_turn_inserts_user_and_assistant_as_one_request(self, request):
        response = MagicMock()
        response.raise_for_status.return_value = None
        request.return_value = response

        self.store.append_turn(
            self.user_id,
            self.session_id,
            self.request_id,
            self.token,
            "Namaste",
            "Namaste! Kaise madad karun?",
        )

        args, kwargs = request.call_args
        self.assertEqual(args[0], "POST")
        self.assertEqual(args[1], "https://example.supabase.co/rest/v1/bittu_messages")
        self.assertEqual([row["role"] for row in kwargs["json"]], ["user", "assistant"])
        self.assertTrue(all(row["user_id"] == self.user_id for row in kwargs["json"]))
        self.assertTrue(all(row["request_id"] == self.request_id for row in kwargs["json"]))
        response.raise_for_status.assert_called_once()

    @patch("backend.cloud_memory.requests.request")
    def test_claim_request_returns_claimed_when_new(self, request):
        response = MagicMock()
        response.status_code = 201
        response.raise_for_status.return_value = None
        request.return_value = response

        result = self.store.claim_request(
            self.user_id, self.session_id, self.request_id, self.token
        )

        self.assertEqual(result, {"status": "claimed"})
        self.assertEqual(request.call_count, 1)

    @patch("backend.cloud_memory.requests.request")
    def test_claim_request_returns_completed_duplicate(self, request):
        conflict = MagicMock()
        conflict.status_code = 409
        completed = MagicMock()
        completed.status_code = 200
        completed.raise_for_status.return_value = None
        completed.json.return_value = [{
            "status": "completed",
            "answer": "saved answer",
            "provider": "Gemini",
            "success": True,
            "updated_at": "2026-12-21T08:00:00Z",
        }]
        request.side_effect = [conflict, completed]

        result = self.store.claim_request(
            self.user_id, self.session_id, self.request_id, self.token
        )

        self.assertEqual(result["status"], "completed")
        self.assertEqual(result["answer"], "saved answer")
        self.assertEqual(request.call_count, 2)

    def test_cloud_memory_requires_config_and_token(self):
        unconfigured = CloudMemoryStore(base_url="", api_key="")
        with self.assertRaises(RuntimeError):
            unconfigured.get_history(self.user_id, self.session_id, self.token)
        with self.assertRaises(PermissionError):
            self.store.get_memory(self.user_id, self.session_id, "")


    @patch("backend.cloud_memory.requests.request")
    def test_failed_completion_is_stored_as_failed_not_completed(self, request):
        response = MagicMock()
        response.status_code = 204
        response.raise_for_status.return_value = None
        request.return_value = response

        self.store.complete_request(
            self.user_id,
            self.session_id,
            self.request_id,
            self.token,
            "Provider unavailable.",
            "unavailable",
            False,
        )

        args, kwargs = request.call_args
        self.assertEqual(args[0], "PATCH")
        self.assertEqual(kwargs["json"]["status"], "failed")
        self.assertFalse(kwargs["json"]["success"])

    @patch("backend.cloud_memory.requests.request")
    def test_failed_idempotency_request_can_be_retried(self, request):
        conflict = MagicMock()
        conflict.status_code = 409
        existing = MagicMock()
        existing.raise_for_status.return_value = None
        existing.json.return_value = [{
            "status": "failed",
            "answer": "old failure",
            "provider": "unavailable",
            "success": False,
        }]
        retried = MagicMock()
        retried.raise_for_status.return_value = None
        retried.json.return_value = [{"status": "processing"}]
        request.side_effect = [conflict, existing, retried]

        result = self.store.claim_request(
            self.user_id, self.session_id, self.request_id, self.token
        )

        self.assertEqual(result, {"status": "claimed"})
        self.assertEqual(request.call_count, 3)
        self.assertIn("status=eq.failed", request.call_args_list[2].args[1])
        self.assertEqual(request.call_args_list[2].kwargs["json"]["status"], "processing")

    @patch("backend.cloud_memory.requests.request")
    def test_delete_chat_session_uses_authenticated_session_scoped_rpc(self, request):
        response = MagicMock()
        response.raise_for_status.return_value = None
        response.json.return_value = {
            "messages_deleted": 2,
            "requests_deleted": 1,
            "memories_deleted": 1,
        }
        request.return_value = response

        result = self.store.delete_chat_session(
            self.user_id, self.session_id, self.token
        )

        args, kwargs = request.call_args
        self.assertEqual(args[0], "POST")
        self.assertEqual(args[1], "https://example.supabase.co/rest/v1/rpc/delete_bittu_chat_session")
        self.assertEqual(kwargs["json"], {"p_session_id": self.session_id})
        self.assertEqual(kwargs["headers"]["x-bittu-session"], self.session_id)
        self.assertEqual(result["requests_deleted"], 1)


    @patch("backend.cloud_memory.requests.request")
    def test_complete_turn_uses_single_atomic_rpc_call(self, request):
        response = MagicMock()
        response.raise_for_status.return_value = None
        response.json.return_value = {
            "messages_inserted": 2,
            "requests_updated": 1,
            "status": "completed",
        }
        request.return_value = response

        result = self.store.complete_turn(
            self.user_id,
            self.session_id,
            self.request_id,
            self.token,
            "Namaste",
            "Namaste! Kaise madad karun?",
            "openrouter",
            True,
        )

        args, kwargs = request.call_args
        self.assertEqual(args[0], "POST")
        self.assertEqual(args[1], "https://example.supabase.co/rest/v1/rpc/complete_bittu_chat_turn")
        self.assertEqual(kwargs["json"], {
            "p_session_id": self.session_id,
            "p_request_id": self.request_id,
            "p_user_message": "Namaste",
            "p_answer": "Namaste! Kaise madad karun?",
            "p_provider": "openrouter",
            "p_success": True,
        })
        self.assertEqual(request.call_count, 1)
        self.assertEqual(result["messages_inserted"], 2)


if __name__ == "__main__":
    unittest.main()
