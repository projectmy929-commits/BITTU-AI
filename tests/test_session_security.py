"""Security regression tests for public mobile chat sessions."""

import unittest

from backend.security import SecurityManager


class TestSessionIdentifierValidation(unittest.TestCase):
    def setUp(self):
        self.security = SecurityManager(api_key="test-secret")

    def test_accepts_app_generated_profile_session_id(self):
        self.assertTrue(
            self.security.validate_session_id(
                "bittu-v2-owner-123e4567-e89b-12d3-a456-426614174000"
            )
        )

    def test_rejects_default_shared_session_id(self):
        self.assertFalse(self.security.validate_session_id("default"))

    def test_rejects_short_predictable_session_id(self):
        self.assertFalse(self.security.validate_session_id("owner-session"))

    def test_rejects_long_but_predictable_non_uuid_session_id(self):
        self.assertFalse(
            self.security.validate_session_id("a" * 64)
        )

    def test_rejects_uuid_without_app_profile_prefix(self):
        self.assertFalse(
            self.security.validate_session_id(
                "123e4567-e89b-12d3-a456-426614174000"
            )
        )

    def test_rejects_invalid_characters(self):
        self.assertFalse(
            self.security.validate_session_id(
                "bittu-v2-owner-123e4567-e89b-12d3-a456-426614174000!"
            )
        )


if __name__ == "__main__":
    unittest.main()
