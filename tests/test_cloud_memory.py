"""Unit tests for BITTU's Supabase cloud-memory adapter."""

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
        self.session_id = "bittu-v2-owner-123e4567-e89b-12d3-a456-426614174000"

    @patch("backend.cloud_memory.requests.request")
    def test_save_memory_upserts_profile_memory(self, request):
        response = MagicMock()
        response.raise_for_status.return_value = None
        request.return_value = response

        self.store.save_memory(self.session_id, "remembered preference")

        args, kwargs = request.call_args
        self.assertEqual(args[:2], ("POST", "https://example.supabase.co/rest/v1/bittu_session_memories?on_conflict=session_id"))
        self.assertEqual(kwargs["json"], {
            "session_id": self.session_id,
            "content": "remembered preference",
        })
        self.assertEqual(kwargs["headers"]["x-bittu-session"], self.session_id)
        self.assertEqual(
            kwargs["headers"]["Prefer"],
            "resolution=merge-duplicates,return=minimal",
        )
        response.raise_for_status.assert_called_once()

    @patch("backend.cloud_memory.requests.request")
    def test_get_memory_reads_only_current_profile(self, request):
        response = MagicMock()
        response.raise_for_status.return_value = None
        response.json.return_value = [{"content": "cloud note"}]
        request.return_value = response

        self.assertEqual(self.store.get_memory(self.session_id), "cloud note")
        args, kwargs = request.call_args
        self.assertEqual(args[0], "GET")
        self.assertIn("session_id=eq.", args[1])
        self.assertEqual(kwargs["headers"]["x-bittu-session"], self.session_id)

    @patch("backend.cloud_memory.requests.request")
    def test_append_message_rejects_invalid_role(self, request):
        with self.assertRaises(ValueError):
            self.store.append_message(self.session_id, "system", "not allowed")
        request.assert_not_called()


if __name__ == "__main__":
    unittest.main()
