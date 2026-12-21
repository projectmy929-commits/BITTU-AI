"""Authentication boundary tests for BITTU Supabase Auth."""

import unittest
from unittest.mock import MagicMock, patch

import requests
from fastapi import HTTPException

from backend.api_server import authenticate_supabase_user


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
