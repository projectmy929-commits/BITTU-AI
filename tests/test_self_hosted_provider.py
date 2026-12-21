import unittest
from unittest.mock import MagicMock, patch

from brain.providers.self_hosted import SelfHostedProvider


class TestSelfHostedProvider(unittest.TestCase):
    def test_missing_endpoint_is_not_available(self):
        provider = SelfHostedProvider(base_url="")
        self.assertFalse(provider.available)
        self.assertIn("SELF_HOSTED_AI_BASE_URL", provider.get_status()["error"])

    def test_rejects_remote_plain_http(self):
        with self.assertRaisesRegex(ValueError, "HTTPS"):
            SelfHostedProvider._validate_endpoint("http://example.com/v1", "secret")

    def test_remote_endpoint_requires_api_key(self):
        with self.assertRaisesRegex(ValueError, "API key"):
            SelfHostedProvider._validate_endpoint("https://example.com/v1", "")

    def test_local_ollama_http_is_allowed_without_key(self):
        SelfHostedProvider._validate_endpoint("http://127.0.0.1:11434/v1", "")

    def test_remote_https_with_key_is_allowed(self):
        SelfHostedProvider._validate_endpoint("https://ai.example.com/v1", "secret")

    def test_generate_uses_selected_model(self):
        provider = SelfHostedProvider.__new__(SelfHostedProvider)
        provider.base_url = "https://ai.example.com/v1"
        provider.api_key = "test-key"
        provider.model = "qwen2.5:1.5b"
        provider.client = MagicMock()
        provider.available = True
        provider.last_error = None

        response = MagicMock()
        response.choices = [MagicMock()]
        response.choices[0].message.content = "  Namaste from BITTU  "
        provider.client.chat.completions.create.return_value = response

        self.assertEqual(provider.generate("hello"), "Namaste from BITTU")
        call = provider.client.chat.completions.create.call_args
        self.assertEqual(call.kwargs["model"], "qwen2.5:1.5b")

    def test_status_never_exposes_endpoint_or_secret(self):
        provider = SelfHostedProvider(
            base_url="https://ai.example.com/v1",
            api_key="top-secret",
            model="qwen2.5:1.5b",
        )
        status = provider.get_status()
        self.assertNotIn("base_url", status)
        self.assertNotIn("top-secret", str(status))
        self.assertNotIn("endpoint", status.get("error") or "")


if __name__ == "__main__":
    unittest.main()
