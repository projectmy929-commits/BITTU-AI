"""Authentication boundary tests for BITTU Supabase Auth."""

import unittest
import os
from unittest.mock import MagicMock, patch

import requests
from fastapi import HTTPException

from backend.api_server import (
    authenticate_supabase_user,
    ChatRequest,
    _is_free_openrouter_model,
    _voice_fast_model,
    _configured_admin_user_ids,
    _is_admin_user,
)


class TestMultiAiAndAdminAllowlist(unittest.TestCase):
    def test_voice_mode_is_opt_in_by_default(self):
        request = ChatRequest(
            message="Namaste",
            session_id="bittu-v2-owner-12345678-1234-1234-1234-123456789abc",
        )
        self.assertFalse(request.voice_mode)

    @patch.dict("os.environ", {}, clear=False)
    def test_voice_fast_model_is_disabled_until_owner_configures_one(self):
        os.environ.pop("BITTU_VOICE_FAST_MODEL", None)
        self.assertIsNone(_voice_fast_model())

    @patch.dict("os.environ", {"BITTU_VOICE_FAST_MODEL": "nvidia/test:free"})
    def test_voice_fast_model_accepts_only_free_route_ids(self):
        self.assertEqual(_voice_fast_model(), "nvidia/test:free")

    @patch.dict("os.environ", {"BITTU_VOICE_FAST_MODEL": "openai/gpt-4.1"})
    def test_voice_fast_model_rejects_paid_route_ids(self):
        self.assertIsNone(_voice_fast_model())

    def test_only_free_openrouter_model_ids_are_accepted(self):
        self.assertTrue(_is_free_openrouter_model("openrouter/free"))
        self.assertTrue(_is_free_openrouter_model("tencent/hy4-flash:free"))
        self.assertTrue(_is_free_openrouter_model("deepseek/deepseek-r1:free"))
        self.assertFalse(_is_free_openrouter_model("openai/gpt-4.1"))
        self.assertFalse(_is_free_openrouter_model("anthropic/claude-sonnet"))
        self.assertFalse(_is_free_openrouter_model("openrouter/free:paid"))

    @patch.dict("os.environ", {"BITTU_ADMIN_USER_IDS": "11111111-1111-4111-8111-111111111111"})
    def test_admin_role_is_only_granted_by_server_allowlist(self):
        self.assertTrue(_is_admin_user("11111111-1111-4111-8111-111111111111"))
        self.assertFalse(_is_admin_user("22222222-2222-4222-8222-222222222222"))
        self.assertEqual(
            _configured_admin_user_ids(),
            {"11111111-1111-4111-8111-111111111111"},
        )


class TestSupabaseAuthentication(unittest.TestCase):
    @patch("backend.api_server.requests.get")
    def test_rejects_missing_bearer_token(self, get):
        with self.assertRaises(HTTPException) as raised:
            authenticate_supabase_user(None)
        self.assertEqual(raised.exception.status_code, 401)
        get.assert_not_called()

    @patch("backend.api_server.cloud_memory.enabled", True)
    @patch("backend.api_server.requests.get")
    def test_rejects_invalid_supabase_session(self, get):
        response = MagicMock()
        response.status_code = 401
        get.return_value = response
        with self.assertRaises(HTTPException) as raised:
            authenticate_supabase_user("Bearer invalid-token")
        self.assertEqual(raised.exception.status_code, 401)

    @patch("backend.api_server.cloud_memory.enabled", True)
    @patch("backend.api_server.cloud_memory.base_url", "https://example.supabase.co")
    @patch("backend.api_server.cloud_memory.api_key", "sb_publishable_test")
    @patch("backend.api_server.requests.get")
    def test_resolves_verified_user_from_supabase_auth(self, get):
        response = MagicMock()
        response.status_code = 200
        response.json.return_value = {
            "id": "123e4567-e89b-12d3-a456-426614174000",
            "email": "test@example.com",
        }
        get.return_value = response
        user_id, token = authenticate_supabase_user("Bearer verified-access-token")
        self.assertEqual(user_id, "123e4567-e89b-12d3-a456-426614174000")
        self.assertEqual(token, "verified-access-token")
        self.assertIn("/auth/v1/user", get.call_args.args[0])
        self.assertEqual(get.call_args.kwargs["headers"]["apikey"], "sb_publishable_test")

    @patch("backend.api_server.cloud_memory.enabled", True)
    @patch("backend.api_server.cloud_memory.base_url", "https://example.supabase.co")
    @patch("backend.api_server.cloud_memory.api_key", "sb_publishable_test")
    @patch("backend.api_server.requests.get")
    def test_supabase_outage_is_reported_as_service_unavailable(self, get):
        get.side_effect = requests.ConnectionError("network offline")
        with self.assertRaises(HTTPException) as raised:
            authenticate_supabase_user("Bearer verified-access-token")
        self.assertEqual(raised.exception.status_code, 503)


if __name__ == "__main__":
    unittest.main()
