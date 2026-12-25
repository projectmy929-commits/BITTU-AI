import json
import unittest

from backend.routing_control import (
    ROUTING_SETTINGS_KEY,
    handle_routing_command,
    load_saved_routing,
)


class FakeRedis:
    def __init__(self):
        self.values = {}

    def get(self, key):
        return self.values.get(key)

    def set(self, key, value):
        self.values[key] = value
        return True


class FakeRouter:
    def __init__(self):
        self.provider_order = ["custom", "openrouter"]
        self.default_provider = "custom"
        self.auto_route = True
        self.statuses = {
            "custom": {"available": True},
            "openrouter": {"available": True},
            "gemini": {"available": True},
            "openai": {"available": False},
        }

    def get_routing_status(self):
        return {
            "provider_order": list(self.provider_order),
            "default_provider": self.default_provider,
            "auto_route": self.auto_route,
        }

    def get_provider_status(self):
        return {
            name: {**status, "enabled_for_routing": name in self.provider_order}
            for name, status in self.statuses.items()
        }

    def configure_routing(self, provider_order=None, default_provider=None, auto_route=None):
        self.provider_order = list(provider_order or self.provider_order)
        self.default_provider = default_provider or self.default_provider
        if auto_route is not None:
            self.auto_route = bool(auto_route)
        return self.get_routing_status()


class TestRoutingControl(unittest.TestCase):
    def setUp(self):
        self.router = FakeRouter()
        self.redis = FakeRedis()

    def test_hinglish_and_devanagari_routing_phrases(self):
        from backend.routing_control import _routing_command_kind
        self.assertEqual(
            _routing_command_kind("BITTU auto routing बंद करो"),
            ("auto", None, False),
        )
        self.assertEqual(
            _routing_command_kind("BITTU auto routing चालू करो"),
            ("auto", None, True),
        )
        self.assertEqual(
            _routing_command_kind("BITTU Gemini चालू करो"),
            ("enable", "gemini", None),
        )
        self.assertEqual(
            _routing_command_kind("BITTU Gemini off kar do"),
            ("disable", "gemini", None),
        )
        self.assertEqual(
            _routing_command_kind("BITTU Gemini on karo"),
            ("enable", "gemini", None),
        )

    def test_status_command_is_read_only_and_available_without_admin(self):
        answer = handle_routing_command(
            "Bittu provider status batao", self.router, False, self.redis
        )
        self.assertIn("Auto routing: ON", answer)
        self.assertIn("gemini: ready; routing disabled", answer)
        self.assertEqual(self.router.provider_order, ["custom", "openrouter"])
        self.assertNotIn(ROUTING_SETTINGS_KEY, self.redis.values)

    def test_non_admin_cannot_change_routing(self):
        answer = handle_routing_command(
            "Bittu Gemini enable karo", self.router, False, self.redis
        )
        self.assertIn("verified Admin", answer)
        self.assertNotIn(ROUTING_SETTINGS_KEY, self.redis.values)
        self.assertNotIn("gemini", self.router.provider_order)

    def test_admin_can_enable_configured_provider_and_persist(self):
        answer = handle_routing_command(
            "Bittu Gemini enable karo", self.router, True, self.redis
        )
        self.assertIn("gemini routing mein enable", answer)
        self.assertEqual(self.router.provider_order, ["custom", "openrouter", "gemini"])
        saved = json.loads(self.redis.values[ROUTING_SETTINGS_KEY])
        self.assertEqual(saved["provider_order"], self.router.provider_order)

    def test_unconfigured_provider_cannot_be_enabled(self):
        answer = handle_routing_command(
            "Bittu OpenAI enable karo", self.router, True, self.redis
        )
        self.assertIn("OPENAI_API_KEY", answer)
        self.assertNotIn("openai", self.router.provider_order)
        self.assertNotIn(ROUTING_SETTINGS_KEY, self.redis.values)

    def test_admin_can_change_default_and_toggle_auto_routing(self):
        answer = handle_routing_command(
            "Bittu OpenRouter default provider karo", self.router, True, self.redis
        )
        self.assertIn("default provider set", answer)
        self.assertEqual(self.router.default_provider, "openrouter")

        answer = handle_routing_command(
            "Bittu auto routing off kar do", self.router, True, self.redis
        )
        self.assertIn("OFF", answer)
        self.assertFalse(self.router.auto_route)
        saved = json.loads(self.redis.values[ROUTING_SETTINGS_KEY])
        self.assertFalse(saved["auto_route"])

    def test_saved_settings_restore_after_restart(self):
        self.redis.values[ROUTING_SETTINGS_KEY] = json.dumps({
            "provider_order": ["openrouter", "custom", "gemini"],
            "default_provider": "gemini",
            "auto_route": True,
        })
        new_router = FakeRouter()
        self.assertTrue(load_saved_routing(new_router, self.redis))
        self.assertEqual(new_router.provider_order, ["openrouter", "custom", "gemini"])
        self.assertEqual(new_router.default_provider, "gemini")
        self.assertTrue(new_router.auto_route)

    def test_routing_change_requires_shared_store(self):
        answer = handle_routing_command(
            "Bittu auto routing on kar do", self.router, True, None
        )
        self.assertIn("storage unavailable", answer)
        self.assertEqual(self.router.provider_order, ["custom", "openrouter"])


if __name__ == "__main__":
    unittest.main(verbosity=2)
