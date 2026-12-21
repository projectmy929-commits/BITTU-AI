import unittest
from unittest.mock import MagicMock

from brain.providers.cloudflare_workers_ai import CloudflareWorkersAIProvider


class TestCloudflareWorkersAIProvider(unittest.TestCase):
    def test_missing_credentials_disables_provider(self):
        provider = CloudflareWorkersAIProvider(account_id="", api_token="")
        self.assertFalse(provider.available)
        self.assertIn("CLOUDFLARE_ACCOUNT_ID", provider.get_status()["error"])

    def test_default_model_is_free_tier_candidate(self):
        provider = CloudflareWorkersAIProvider(account_id="account", api_token="token")
        self.assertEqual(provider.model, "@cf/meta/llama-3.2-3b-instruct")
        self.assertTrue(provider.get_status()["free_tier_mode"])

    def test_generate_uses_configured_model(self):
        provider = CloudflareWorkersAIProvider.__new__(CloudflareWorkersAIProvider)
        provider.account_id = "account"
        provider.api_token = "secret"
        provider.model = "@cf/meta/llama-3.2-3b-instruct"
        provider.available = True
        provider.last_error = None
        provider.client = MagicMock()

        response = MagicMock()
        response.choices = [MagicMock()]
        response.choices[0].message.content = "  Namaste BITTU  "
        provider.client.chat.completions.create.return_value = response

        self.assertEqual(provider.generate("hello"), "Namaste BITTU")
        call = provider.client.chat.completions.create.call_args
        self.assertEqual(call.kwargs["model"], provider.model)

    def test_status_does_not_expose_credentials(self):
        provider = CloudflareWorkersAIProvider(
            account_id="account-id-private",
            api_token="token-private",
        )
        status = provider.get_status()
        self.assertNotIn("account-id-private", str(status))
        self.assertNotIn("token-private", str(status))
        self.assertNotIn("api_token", status)

    def test_failed_request_does_not_attempt_any_paid_fallback(self):
        provider = CloudflareWorkersAIProvider.__new__(CloudflareWorkersAIProvider)
        provider.client = MagicMock()
        provider.available = True
        provider.model = provider.DEFAULT_MODEL
        provider.last_error = None
        provider.client.chat.completions.create.side_effect = RuntimeError("quota exceeded")
        with self.assertRaisesRegex(RuntimeError, "Free quota"):
            provider.generate("hello")
        self.assertEqual(provider.client.chat.completions.create.call_count, 1)


if __name__ == "__main__":
    unittest.main()
