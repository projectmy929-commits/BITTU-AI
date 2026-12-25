"""Tests for safe, user-facing online-provider failure diagnostics."""

import unittest

import asyncio
from unittest.mock import patch

from backend.api_server import _provider_failure_code, health


class TestProviderHealth(unittest.TestCase):
    def _run_health(self, provider_status):
        routing_status = {
            "default_provider": "hapi",
            "provider_order": ["hapi", "custom", "openrouter"],
        }
        with (
            patch("backend.api_server.security.probe_rate_limiter", return_value="valkey"),
            patch("backend.api_server.security.get_security_status", return_value={
                "rate_limiter_store": "valkey",
            }),
            patch("backend.api_server.ai_brain.router.get_provider_status", return_value=provider_status),
            patch("backend.api_server.ai_brain.router.get_routing_status", return_value=routing_status),
        ):
            return asyncio.run(health())

    def test_health_reports_hapi_primary_and_openrouter_fallback_without_secrets(self):
        result = self._run_health({
            "hapi": {"available": False, "api_key_configured": False},
            "custom": {"available": False, "endpoint_configured": False},
            "openrouter": {"available": True},
        })
        self.assertEqual(result["status"], "healthy")
        self.assertEqual(result["provider"], "hapi")
        self.assertFalse(result["provider_ok"])
        self.assertTrue(result["fallback_ok"])
        self.assertEqual(result["fallback_providers"], ["openrouter"])
        self.assertEqual(result["provider_order"], ["hapi", "custom", "openrouter"])
        self.assertEqual(result["provider_check"], "configuration_and_readiness")
        self.assertEqual(result["rate_limiter"], "valkey")
        self.assertNotIn("api_key", result)
        self.assertNotIn("base_url", result)

    def test_health_reports_degraded_when_no_enabled_provider_is_ready(self):
        result = self._run_health({
            "hapi": {"available": False},
            "custom": {"available": False},
            "openrouter": {"available": False},
        })
        self.assertEqual(result["status"], "degraded")
        self.assertEqual(result["provider"], "hapi")
        self.assertFalse(result["provider_ok"])
        self.assertFalse(result["fallback_ok"])
        self.assertEqual(result["fallback_providers"], [])


class TestProviderFailureCodes(unittest.TestCase):
    def test_empty_openrouter_response_beats_unconfigured_custom_fallback(self):
        errors = {
            "custom": "BITTU_MODEL_BASE_URL and BITTU_MODEL_NAME are not configured.",
            "openrouter": "OpenRouter returned no usable text (finish_reason=length).",
        }
        self.assertEqual(_provider_failure_code(errors), "model_empty_response")

    def test_rate_limit_has_specific_code(self):
        self.assertEqual(
            _provider_failure_code({"openrouter": "HTTP 429 rate limit exceeded"}),
            "provider_rate_limited",
        )

    def test_provider_auth_failure_has_specific_code(self):
        self.assertEqual(
            _provider_failure_code({"openrouter": "HTTP 401 authentication failed"}),
            "provider_auth_failed",
        )

    def test_only_missing_configuration_returns_not_configured(self):
        self.assertEqual(
            _provider_failure_code({"custom": "BITTU_MODEL_BASE_URL is not configured."}),
            "provider_not_configured",
        )

    def test_unknown_provider_failure_is_safe(self):
        self.assertEqual(
            _provider_failure_code({"openrouter": "Unexpected provider failure"}),
            "provider_unavailable",
        )


if __name__ == "__main__":
    unittest.main(verbosity=2)
