
"""
BITTU AI - Provider Test Suite
Tests all supported AI provider interfaces.
No real API calls are performed.
"""

import unittest
import inspect
import importlib
from unittest.mock import MagicMock, patch

from brain.providers import (
    PROVIDER_CLASSES,
    SUPPORTED_PROVIDERS,
    create_provider,
    get_provider_names,
)


class TestBITTUProviders(unittest.TestCase):

    EXPECTED_PROVIDERS = [
        "hapi",
        "custom",
        "gemini",
        "openai",
        "claude",
        "deepseek",
        "grok",
        "groq",
        "openrouter",
    ]

    def test_provider_registry_exists(self):
        self.assertIsInstance(PROVIDER_CLASSES, dict)
        self.assertGreater(len(PROVIDER_CLASSES), 0)

    def test_all_expected_providers_registered(self):
        for name in self.EXPECTED_PROVIDERS:
            with self.subTest(provider=name):
                self.assertIn(name, PROVIDER_CLASSES)

    def test_supported_providers_list(self):
        self.assertIsInstance(SUPPORTED_PROVIDERS, list)

        for name in self.EXPECTED_PROVIDERS:
            self.assertIn(name, SUPPORTED_PROVIDERS)

    def test_get_provider_names(self):
        names = get_provider_names()

        self.assertIsInstance(names, list)

        for name in self.EXPECTED_PROVIDERS:
            self.assertIn(name, names)

    def test_provider_classes_are_valid(self):
        for name, provider_class in PROVIDER_CLASSES.items():
            with self.subTest(provider=name):
                self.assertTrue(inspect.isclass(provider_class))

    def test_provider_generate_method_exists(self):
        for name, provider_class in PROVIDER_CLASSES.items():
            with self.subTest(provider=name):
                self.assertTrue(
                    callable(
                        getattr(provider_class, "generate", None)
                    ),
                    f"{name} has no generate method."
                )

    def test_provider_status_method_exists(self):
        for name, provider_class in PROVIDER_CLASSES.items():
            with self.subTest(provider=name):
                self.assertTrue(
                    callable(
                        getattr(provider_class, "get_status", None)
                    ),
                    f"{name} has no get_status method."
                )

    def test_provider_module_imports(self):
        for name in self.EXPECTED_PROVIDERS:
            with self.subTest(provider=name):
                module = importlib.import_module(
                    f"brain.providers.{name}"
                )
                self.assertIsNotNone(module)

    def test_create_provider_rejects_unknown_provider(self):
        with self.assertRaises(ValueError):
            create_provider("unknown_provider")

    def test_create_provider_rejects_empty_name(self):
        with self.assertRaises((ValueError, AttributeError)):
            create_provider("")

    def test_create_provider_case_insensitive(self):
        """Provider names should be normalized."""

        for name in self.EXPECTED_PROVIDERS:
            with self.subTest(provider=name):
                provider = create_provider(name.upper())
                self.assertIsNotNone(provider)

    def test_provider_status_returns_dictionary(self):
        for name, provider_class in PROVIDER_CLASSES.items():
            with self.subTest(provider=name):
                provider = provider_class()
                status = provider.get_status()

                self.assertIsInstance(status, dict)

    def test_openai_default_model_uses_supported_replacement(self):
        from brain.providers.openai import OpenAIProvider

        self.assertEqual(OpenAIProvider().model, "gpt-6-luna")

    def test_openrouter_default_model_uses_supported_replacement(self):
        from brain.providers.openrouter import OpenRouterProvider

        self.assertEqual(
            OpenRouterProvider().model,
            "tencent/hy4-flash:free",
        )

    def test_openrouter_uses_only_hy4_flash_free_model(self):
        from brain.providers.openrouter import OpenRouterProvider

        provider = OpenRouterProvider(api_key="test-key")
        provider.available = True
        provider.client = MagicMock()
        response = MagicMock()
        response.choices = [MagicMock()]
        response.choices[0].message.content = "  Free model response  "
        response.model = "google/gemma-4-31b-it:free"
        provider.client.chat.completions.create.return_value = response

        answer = provider.generate("hello")

        self.assertEqual(answer, "Free model response")
        call = provider.client.chat.completions.create.call_args
        self.assertEqual(call.kwargs["model"], "tencent/hy4-flash:free")
        self.assertEqual(call.kwargs["max_tokens"], 384)
        self.assertEqual(
            call.kwargs["extra_body"],
            {"reasoning": {"effort": "none", "exclude": True}},
        )
        self.assertEqual(provider.client.chat.completions.create.call_count, 1)
        self.assertEqual(provider.get_status()["fallback_model"], "openrouter/free")
        self.assertEqual(provider.get_status()["last_model"], response.model)
        self.assertTrue(provider.get_status()["free_only"])

    def test_openrouter_extracts_structured_text_content(self):
        from brain.providers.openrouter import OpenRouterProvider

        provider = OpenRouterProvider(api_key="test-key")
        provider.available = True
        provider.client = MagicMock()
        response = MagicMock()
        response.choices = [MagicMock()]
        response.choices[0].message.content = [
            {"type": "text", "text": "  Namaste "},
            {"type": "text", "text": "BITTU  "},
        ]
        response.choices[0].finish_reason = "stop"
        response.model = "tencent/hy4-flash:free"
        provider.client.chat.completions.create.return_value = response

        self.assertEqual(provider.generate("hello"), "Namaste\nBITTU")

    def test_openrouter_vision_uses_free_router_with_image_input(self):
        from brain.providers.openrouter import OpenRouterProvider

        provider = OpenRouterProvider(api_key="test-key")
        provider.available = True
        provider.client = MagicMock()
        response = MagicMock()
        response.choices = [MagicMock()]
        response.choices[0].message.content = "यह एक किताब की तस्वीर है।"
        response.choices[0].finish_reason = "stop"
        response.model = "nvidia/nemotron-3.5-super-vl:free"
        provider.client.chat.completions.create.return_value = response

        image_data_url = "data:image/jpeg;base64,/9j/4AAQSkZJRgABAQAAAQABAAD/"
        answer = provider.generate_image(
            "इस तस्वीर में क्या है?",
            image_data_url,
            system_prompt="Analyze the image safely.",
        )

        self.assertEqual(answer, "यह एक किताब की तस्वीर है।")
        call = provider.client.chat.completions.create.call_args.kwargs
        self.assertEqual(call["model"], "openrouter/free")
        self.assertEqual(call["max_tokens"], 512)
        user_content = call["messages"][-1]["content"]
        self.assertEqual(user_content[0]["type"], "text")
        self.assertEqual(user_content[1]["type"], "image_url")
        self.assertEqual(user_content[1]["image_url"]["url"], image_data_url)
        self.assertTrue(provider.get_status()["vision_available"])

    def test_openrouter_vision_rejects_non_jpeg_data_url(self):
        from brain.providers.openrouter import OpenRouterProvider

        provider = OpenRouterProvider(api_key="test-key")
        with self.assertRaises(ValueError):
            provider.generate_image("Describe it", "https://example.com/photo.jpg")


    def test_openrouter_retries_empty_primary_on_free_router(self):
        from brain.providers.openrouter import OpenRouterProvider

        provider = OpenRouterProvider(api_key="test-key")
        provider.available = True
        provider.client = MagicMock()

        empty = MagicMock()
        empty.choices = [MagicMock()]
        empty.choices[0].message.content = None
        empty.choices[0].message.refusal = None
        empty.choices[0].finish_reason = "length"
        empty.usage = None
        empty.model = "tencent/hy4-flash:free"

        recovered = MagicMock()
        recovered.choices = [MagicMock()]
        recovered.choices[0].message.content = "भारत विविधताओं वाला देश है।"
        recovered.choices[0].message.refusal = None
        recovered.choices[0].finish_reason = "stop"
        recovered.usage = None
        recovered.model = "google/gemma-4-31b-it:free"

        provider.client.chat.completions.create.side_effect = [empty, recovered]

        answer = provider.generate("Mujhe Bharat ke baare mein batao")

        self.assertIn("भारत", answer)
        calls = provider.client.chat.completions.create.call_args_list
        self.assertEqual(len(calls), 2)
        self.assertEqual(calls[0].kwargs["model"], "tencent/hy4-flash:free")
        self.assertEqual(calls[1].kwargs["model"], "openrouter/free")
        self.assertEqual(
            calls[0].kwargs["extra_body"],
            {"reasoning": {"effort": "none", "exclude": True}},
        )
        self.assertTrue(provider.get_status()["last_response"]["fallback_used"])
        self.assertEqual(provider.get_status()["last_model"], "google/gemma-4-31b-it:free")

    def test_openrouter_reports_finish_reason_when_both_free_routes_return_empty(self):
        from brain.providers.openrouter import OpenRouterProvider

        provider = OpenRouterProvider(api_key="test-key")
        provider.available = True
        provider.client = MagicMock()

        def empty_response(model):
            response = MagicMock()
            response.choices = [MagicMock()]
            response.choices[0].message.content = None
            response.choices[0].message.refusal = None
            response.choices[0].finish_reason = "length"
            response.usage = None
            response.model = model
            return response

        provider.client.chat.completions.create.side_effect = [
            empty_response("tencent/hy4-flash:free"),
            empty_response("google/gemma-4-31b-it:free"),
        ]

        with self.assertRaisesRegex(RuntimeError, "finish_reason=length"):
            provider.generate("hello")
        self.assertIn("finish_reason=length", provider.last_error)
        self.assertEqual(provider.client.chat.completions.create.call_count, 2)

    def test_openrouter_rejects_paid_primary_model(self):
        from brain.providers.openrouter import OpenRouterProvider

        with self.assertRaisesRegex(ValueError, "must be a verified free model"):
            OpenRouterProvider(api_key="test-key", model="vendor/paid-model")

    def test_openrouter_accepts_hy4_flash_free_model(self):
        from brain.providers.openrouter import OpenRouterProvider

        provider = OpenRouterProvider(api_key="test-key", model="tencent/hy4-flash:free")
        self.assertEqual(provider.model, "tencent/hy4-flash:free")
        self.assertNotIn("backup_model", provider.get_status())

    def test_provider_status_has_availability(self):
        for name, provider_class in PROVIDER_CLASSES.items():
            with self.subTest(provider=name):
                provider = provider_class()
                status = provider.get_status()

                self.assertIn("available", status)

    def test_provider_does_not_require_real_api_call_for_status(self):
        for name, provider_class in PROVIDER_CLASSES.items():
            with self.subTest(provider=name):
                provider = provider_class()

                status = provider.get_status()

                self.assertIsNotNone(status)

    def test_provider_registry_returns_copy(self):
        names = get_provider_names()
        names.append("fake_provider")

        self.assertNotIn("fake_provider", get_provider_names())

    def test_gemini_retries_temporary_503_then_succeeds(self):
        from brain.providers.gemini import GeminiProvider

        provider = GeminiProvider(api_key="test-key")
        provider.available = True
        provider.client = MagicMock()
        provider.client.models.generate_content.side_effect = [
            RuntimeError("503 Service Unavailable"),
            MagicMock(text="  Gemini answer  "),
        ]

        with patch("brain.providers.gemini.time.sleep") as sleep:
            answer = provider.generate("hello")

        self.assertEqual(answer, "Gemini answer")
        self.assertEqual(
            provider.client.models.generate_content.call_count, 2
        )
        sleep.assert_called_once_with(1)
        self.assertIsNone(provider.last_error)

    def test_gemini_does_not_retry_non_transient_error(self):
        from brain.providers.gemini import GeminiProvider

        provider = GeminiProvider(api_key="test-key")
        provider.available = True
        provider.client = MagicMock()
        provider.client.models.generate_content.side_effect = (
            RuntimeError("400 invalid argument")
        )

        with patch("brain.providers.gemini.time.sleep") as sleep:
            with self.assertRaisesRegex(RuntimeError, "400 invalid argument"):
                provider.generate("hello")

        self.assertEqual(
            provider.client.models.generate_content.call_count, 1
        )
        sleep.assert_not_called()



    def test_hapi_provider_requires_server_side_key_without_network(self):
        from brain.providers.hapi import HAPIProvider

        with patch("brain.providers.hapi.requests.get") as health:
            provider = HAPIProvider(
                base_url="https://hapi-ai-api.onrender.com",
                api_key="",
            )
            status = provider.get_status()

        health.assert_not_called()
        self.assertFalse(status["available"])
        self.assertFalse(status["api_key_configured"])
        self.assertNotIn("api_key", status)

    def test_hapi_provider_uses_hapi_auth_and_openai_chat_shape(self):
        from brain.providers.hapi import HAPIProvider

        ready = MagicMock(status_code=200)
        ready.headers = {"content-type": "application/json"}
        ready.json.return_value = {"ready": True}
        completion = MagicMock(status_code=200)
        completion.json.return_value = {
            "choices": [{"message": {"content": "  Namaste BITTU  "}}]
        }

        with patch("brain.providers.hapi.requests.get", return_value=ready), patch(
            "brain.providers.hapi.requests.post", return_value=completion
        ) as post:
            provider = HAPIProvider(
                base_url="https://hapi-ai-api.onrender.com",
                api_key="hapi_live_test",
                model="hapi-scratch-v0",
            )
            self.assertTrue(provider.get_status()["available"])
            answer = provider.generate("hello", system_prompt="Reply in Hindi.")

        self.assertEqual(answer, "Namaste BITTU")
        args, kwargs = post.call_args
        self.assertEqual(args[0], "https://hapi-ai-api.onrender.com/v1/chat/completions")
        self.assertEqual(kwargs["headers"]["X-HAPI-Key"], "hapi_live_test")
        self.assertEqual(kwargs["json"]["model"], "hapi-scratch-v0")
        self.assertFalse(kwargs["json"]["stream"])
        self.assertEqual(kwargs["json"]["messages"][0]["role"], "system")

    def test_hapi_provider_stays_unavailable_until_checkpoint_ready(self):
        from brain.providers.hapi import HAPIProvider

        not_ready = MagicMock(status_code=503)
        not_ready.headers = {"content-type": "application/json"}
        not_ready.json.return_value = {"ready": False}

        with patch("brain.providers.hapi.requests.get", return_value=not_ready):
            provider = HAPIProvider(
                base_url="https://hapi-ai-api.onrender.com",
                api_key="hapi_live_test",
            )
            status = provider.get_status()

        self.assertFalse(status["available"])
        self.assertIn("not ready", status["error"].lower())

if __name__ == "__main__":
    unittest.main(verbosity=2)
