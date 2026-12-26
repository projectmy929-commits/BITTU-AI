"""Tests for BITTU owner-hosted model routing and personal search."""
import os
import unittest
from unittest.mock import MagicMock, patch

from brain.ai_router import AIRouter
from brain.ai_brain import AIBrain, BITTU_SYSTEM_PROMPT
from brain.providers.custom import CustomProvider
from commands.web_search import WebSearch
from backend.security import SecurityManager


class TestCustomProvider(unittest.TestCase):
    def test_missing_endpoint_is_reported_as_unavailable(self):
        provider = CustomProvider(base_url="", model="")
        self.assertFalse(provider.get_status()["available"])
        self.assertFalse(provider.get_status()["endpoint_configured"])

    def test_remote_http_endpoint_is_rejected(self):
        provider = CustomProvider(
            base_url="http://model.example.com/v1",
            model="local-model",
        )
        self.assertFalse(provider.get_status()["available"])
        self.assertIn("HTTPS", provider.get_status()["error"])

    def test_https_endpoint_uses_openai_compatible_client(self):
        fake_response = MagicMock()
        fake_response.choices = [MagicMock()]
        fake_response.choices[0].message.content = " BITTU response "
        with patch("openai.OpenAI") as openai_client:
            client = openai_client.return_value
            client.chat.completions.create.return_value = fake_response
            provider = CustomProvider(
                base_url="https://models.example.com/v1",
                api_key="secret-for-test-only",
                model="my-model",
            )
            self.assertTrue(provider.get_status()["available"])
            self.assertEqual(provider.generate("hello"), "BITTU response")
            client.chat.completions.create.assert_called_once()
            self.assertEqual(
                client.chat.completions.create.call_args.kwargs["model"],
                "my-model",
            )


class TestProviderRouting(unittest.TestCase):
    def test_ai_brain_defaults_to_standalone_bittu_v1(self):
        with (
            patch("brain.ai_brain.Memory"),
            patch("brain.ai_brain.OfflineBrain"),
            patch("brain.ai_brain.WebSearch"),
            patch("brain.ai_brain.AIRouter") as router_factory,
        ):
            AIBrain()
        router_factory.assert_called_once_with(default_provider="custom")
        self.assertIn("HAPI-1 is a separate project", BITTU_SYSTEM_PROMPT)

    def test_default_route_excludes_hapi_and_gemini(self):
        with patch.dict(os.environ, {}, clear=True):
            router = AIRouter()
        self.assertEqual(list(router.provider_order), ["custom", "openrouter"])
        self.assertNotIn("hapi", router.provider_order)
        self.assertNotIn("gemini", router.provider_order)
        self.assertNotIn("hapi", router.providers)
        self.assertFalse(router.get_routing_status()["gemini_enabled"])

    def test_stale_hapi_environment_defaults_are_ignored(self):
        with patch.dict(os.environ, {
            "AI_DEFAULT_PROVIDER": "hapi",
            "AI_PROVIDER_ORDER": "hapi,custom,openrouter",
        }, clear=True):
            router = AIRouter()
        self.assertEqual(router.default_provider, "custom")
        self.assertEqual(list(router.provider_order), ["custom", "openrouter"])
        self.assertNotIn("hapi", router.get_routing_status()["provider_order"])

    def test_auto_route_prefers_a_ready_enabled_provider(self):
        router = AIRouter(provider_order=["custom", "openrouter"])
        custom = MagicMock()
        custom.get_status.return_value = {"available": False}
        openrouter = MagicMock()
        openrouter.get_status.return_value = {"available": True}
        router.providers = {"custom": custom, "openrouter": openrouter}
        self.assertEqual(router._route_order(), ["openrouter"])

    def test_admin_routing_config_rejects_hapi_and_unknown_providers(self):
        router = AIRouter(provider_order=["custom", "openrouter"])
        with self.assertRaisesRegex(ValueError, "Unsupported or excluded"):
            router.configure_routing(
                provider_order=["custom", "hapi"],
                default_provider="custom",
            )
        with self.assertRaisesRegex(ValueError, "Unsupported or excluded"):
            router.configure_routing(
                provider_order=["custom", "unknown"],
                default_provider="custom",
            )
        result = router.configure_routing(
            provider_order=["custom", "openrouter"],
            default_provider="openrouter",
            auto_route=False,
        )
        self.assertEqual(result["default_provider"], "openrouter")
        self.assertFalse(result["auto_route"])

    def test_router_falls_back_from_custom_to_openrouter_not_gemini(self):
        router = AIRouter(provider_order=["custom", "openrouter"])
        custom = MagicMock()
        custom.get_status.return_value = {"available": True}
        custom.generate.side_effect = RuntimeError("custom endpoint offline")
        openrouter = MagicMock()
        openrouter.get_status.return_value = {"available": True}
        openrouter.generate.return_value = "free fallback response"
        gemini = MagicMock()
        gemini.get_status.return_value = {"available": True}
        gemini.generate.return_value = "must not be used"
        router.providers = {
            "custom": custom,
            "openrouter": openrouter,
            "gemini": gemini,
        }

        result = router.generate_with_fallback("hello")

        self.assertTrue(result["success"])
        self.assertEqual(result["provider"], "openrouter")
        self.assertEqual(result["answer"], "free fallback response")
        self.assertIn("custom", result["errors"])
        gemini.generate.assert_not_called()


class TestVisionImageValidation(unittest.TestCase):
    def test_accepts_small_jpeg_data_url(self):
        import base64
        from backend.api_server import _validate_vision_image_data_url

        payload = bytes([0xff, 0xd8, 0xff]) + b"test-image"
        data_url = "data:image/jpeg;base64," + base64.b64encode(payload).decode("ascii")
        self.assertEqual(_validate_vision_image_data_url(data_url), len(payload))

    def test_rejects_non_jpeg_payload(self):
        import base64
        from fastapi import HTTPException
        from backend.api_server import _validate_vision_image_data_url

        data_url = "data:image/jpeg;base64," + base64.b64encode(b"not-jpeg").decode("ascii")
        with self.assertRaises(HTTPException):
            _validate_vision_image_data_url(data_url)


class TestPersonalApiSessionFormat(unittest.TestCase):
    def test_auto_generated_api_session_shape_is_accepted(self):
        session_id = "bittu-v2-api-123e4567-e89b-12d3-a456-426614174000"
        self.assertTrue(SecurityManager().validate_session_id(session_id))


class TestSearXNGSearch(unittest.TestCase):
    def test_search_images_returns_only_safe_https_previews(self):
        response = MagicMock()
        response.json.return_value = {
            "results": [
                {
                    "title": "Movie poster",
                    "url": "https://example.com/poster-page",
                    "img_src": "https://images.example.com/poster.jpg",
                    "thumbnail_src": "https://images.example.com/poster-small.jpg",
                    "engines": ["example-images"],
                },
                {
                    "title": "Unsafe image",
                    "url": "https://example.com/unsafe",
                    "img_src": "javascript:alert(1)",
                    "thumbnail_src": "http://insecure.example.com/poster.jpg",
                },
            ]
        }
        with patch("commands.web_search.requests.get", return_value=response) as get:
            search = WebSearch(searxng_base_url="https://search.example.com")
            result = search.search_images("Interstellar movie poster", max_results=8)

        self.assertTrue(result["success"])
        self.assertEqual(result["result_count"], 1)
        self.assertEqual(result["results"][0]["image_url"], "https://images.example.com/poster.jpg")
        self.assertEqual(result["results"][0]["thumbnail_url"], "https://images.example.com/poster-small.jpg")
        self.assertEqual(get.call_args.kwargs["params"]["categories"], "images")

    def test_uses_searxng_without_tavily_key(self):
        response = MagicMock()
        response.json.return_value = {
            "results": [
                {
                    "title": "Example result",
                    "url": "https://example.com/article",
                    "content": "Grounded search snippet",
                    "score": 0.9,
                },
                {
                    "title": "Unsafe result",
                    "url": "javascript:alert(1)",
                    "content": "Must be ignored",
                },
            ]
        }
        with patch("commands.web_search.requests.get", return_value=response) as get:
            search = WebSearch(searxng_base_url="https://search.example.com")
            result = search.search("BITTU AI", max_results=5)

        self.assertTrue(result["success"])
        self.assertEqual(result["provider"], "searxng")
        self.assertEqual(result["result_count"], 1)
        self.assertIn("https://example.com/article", search.format_sources(result))
        self.assertNotIn("javascript:", search.format_sources(result))
        get.assert_called_once()



class TestVisionRouting(unittest.TestCase):
    def test_router_prefers_custom_vision_model_when_enabled(self):
        router = AIRouter(provider_order=["custom", "openrouter"])
        custom = MagicMock()
        custom.get_status.return_value = {"available": True, "vision_available": True}
        custom.generate_image.return_value = "Photo mein aam hai."
        custom.last_response_metadata = {"vision": True}
        openrouter = MagicMock()
        openrouter.get_status.return_value = {"available": True, "vision_available": True}
        router.providers = {"custom": custom, "openrouter": openrouter}

        result = router.generate_image_with_fallback(
            "Is photo mein kya hai?",
            "data:image/jpeg;base64,/9j/4AAQSkZJRgABAQAAAQABAAD/",
            system_prompt="You are BITTU.",
        )

        self.assertTrue(result["success"])
        self.assertEqual(result["provider"], "custom")
        self.assertEqual(result["answer"], "Photo mein aam hai.")
        custom.generate_image.assert_called_once()
        openrouter.generate_image.assert_not_called()

    def test_router_falls_back_when_custom_model_is_not_vision_capable(self):
        router = AIRouter(provider_order=["custom", "openrouter"])
        custom = MagicMock()
        custom.get_status.return_value = {"available": True, "vision_available": False}
        openrouter = MagicMock()
        openrouter.get_status.return_value = {"available": True, "vision_available": True}
        openrouter.generate_image.return_value = "Photo mein ek aam hai."
        openrouter.last_response_metadata = {"vision": True}
        router.providers = {"custom": custom, "openrouter": openrouter}

        result = router.generate_image_with_fallback(
            "Is photo mein kya hai?",
            "data:image/jpeg;base64,/9j/4AAQSkZJRgABAQAAAQABAAD/",
        )

        self.assertTrue(result["success"])
        self.assertEqual(result["provider"], "openrouter")
        self.assertEqual(result["answer"], "Photo mein ek aam hai.")
        custom.generate_image.assert_not_called()
        openrouter.generate_image.assert_called_once()


if __name__ == "__main__":
    unittest.main(verbosity=2)
