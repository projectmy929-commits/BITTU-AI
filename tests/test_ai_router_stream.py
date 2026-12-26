import unittest

from brain.ai_router import AIRouter


class FakeProvider:
    def __init__(self, chunks=None, failure=None):
        self.chunks = chunks or []
        self.failure = failure

    def get_status(self):
        return {"available": True}

    def generate_stream(self, prompt, system_prompt=None, **kwargs):
        if self.failure == "before":
            raise RuntimeError("provider unavailable before first token")
        for chunk in self.chunks:
            yield chunk
        if self.failure == "after":
            raise RuntimeError("provider disconnected")


class TestAIRouterStreaming(unittest.TestCase):
    def make_router(self, custom, openrouter):
        router = AIRouter(provider_order=["custom", "openrouter"])
        router.providers = {
            "custom": custom,
            "openrouter": openrouter,
        }
        return router

    def test_streams_custom_provider_first(self):
        router = self.make_router(
            FakeProvider(["Namaste ", "dost."]),
            FakeProvider(["fallback"]),
        )

        self.assertEqual(
            list(router.generate_stream("hello", system_prompt="Be concise")),
            ["Namaste ", "dost."],
        )
        self.assertEqual(router.get_last_provider(), "custom")

    def test_falls_back_only_before_first_token(self):
        router = self.make_router(
            FakeProvider(failure="before"),
            FakeProvider(["OpenRouter ", "reply"]),
        )

        self.assertEqual(
            list(router.generate_stream("hello")),
            ["OpenRouter ", "reply"],
        )
        self.assertEqual(router.get_last_provider(), "openrouter")

    def test_does_not_mix_providers_after_partial_output(self):
        router = self.make_router(
            FakeProvider(["partial "], failure="after"),
            FakeProvider(["must not be appended"]),
        )

        with self.assertRaisesRegex(RuntimeError, "after partial output"):
            list(router.generate_stream("hello"))

    def test_non_streaming_gemini_provider_can_be_used_as_fallback(self):
        class BatchOnlyGemini:
            def get_status(self):
                return {"available": True}

            def generate(self, prompt):
                return "Gemini fallback answer."

        router = AIRouter(provider_order=["custom", "gemini"])
        router.providers = {
            "custom": FakeProvider(failure="before"),
            "gemini": BatchOnlyGemini(),
        }

        self.assertEqual(
            list(router.generate_stream("hello")),
            ["Gemini fallback answer."],
        )
        self.assertEqual(router.get_last_provider(), "gemini")

    def test_non_streaming_provider_failure_moves_to_next_provider(self):
        class BrokenBatchProvider:
            def get_status(self):
                return {"available": True}

            def generate(self, prompt):
                raise RuntimeError("temporary provider error")

        router = AIRouter(provider_order=["custom", "gemini", "openrouter"])
        router.providers = {
            "custom": FakeProvider(failure="before"),
            "gemini": BrokenBatchProvider(),
            "openrouter": FakeProvider(["OpenRouter reply"]),
        }

        self.assertEqual(list(router.generate_stream("hello")), ["OpenRouter reply"])
        self.assertEqual(router.get_last_provider(), "openrouter")

    def test_unregistered_provider_is_ignored_during_initialization(self):
        router = AIRouter(provider_order=["not-registered", "custom", "openrouter"])
        self.assertEqual(router.provider_order, ("custom", "openrouter"))
        self.assertNotIn("not-registered", router.providers)

    def test_default_order_contains_only_registered_providers(self):
        router = AIRouter(provider_order=[])
        self.assertEqual(router.provider_order, ("custom", "openrouter"))
        self.assertTrue(set(router.provider_order).issubset(set(router.providers)))


if __name__ == "__main__":
    unittest.main(verbosity=2)
