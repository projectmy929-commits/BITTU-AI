
"""
BITTU AI - Brain Test Suite
Tests core brain modules and basic integration.
"""

import importlib
import inspect
import unittest
import tempfile
import os

from unittest.mock import MagicMock


class TestBITTUBrain(unittest.TestCase):

    def setUp(self):
        self.temp_dir = tempfile.TemporaryDirectory()

    def tearDown(self):
        self.temp_dir.cleanup()

    def test_all_core_modules_import(self):
        modules = [
            "brain",
            "brain.config",
            "brain.memory",
            "brain.offline_brain",
            "brain.ai_brain",
            "brain.ai_router",
            "brain.model_manager",
            "brain.answer_comparator",
            "brain.answer_merger",
            "brain.debate_engine",
        ]

        for module_name in modules:
            with self.subTest(module=module_name):
                module = importlib.import_module(module_name)
                self.assertIsNotNone(module)

    def test_brain_package_version(self):
        import brain
        self.assertTrue(hasattr(brain, "__version__"))

    def test_core_classes_exist(self):
        from brain.memory import Memory
        from brain.offline_brain import OfflineBrain
        from brain.ai_brain import AIBrain
        from brain.ai_router import AIRouter
        from brain.model_manager import ModelManager
        from brain.answer_comparator import AnswerComparator
        from brain.answer_merger import AnswerMerger
        from brain.debate_engine import DebateEngine

        classes = [
            Memory,
            OfflineBrain,
            AIBrain,
            AIRouter,
            ModelManager,
            AnswerComparator,
            AnswerMerger,
            DebateEngine,
        ]

        for cls in classes:
            self.assertTrue(inspect.isclass(cls))

    def test_default_ai_mode(self):
        from brain import config

        if hasattr(config, "DEFAULT_AI_MODE"):
            self.assertIn(
                config.DEFAULT_AI_MODE,
                ["offline", "online", "hybrid"],
            )

    def test_offline_brain(self):
        from brain.offline_brain import OfflineBrain

        offline = OfflineBrain()
        self.assertTrue(callable(offline.respond))

        answer = offline.respond("hello")
        self.assertTrue(
            answer is None or isinstance(answer, str)
        )

    def test_memory_basic_methods(self):
        from brain.memory import Memory

        memory = Memory()

        for method in (
            "save",
            "search",
            "get_history",
            "save_fact",
            "get_facts",
            "get_stats",
            "clear_conversation",
        ):
            self.assertTrue(callable(getattr(memory, method, None)))

    def test_memory_save_and_read(self):
        from brain.memory import Memory

        memory = Memory()
        memory.save("user", "BITTU test message")

        history = memory.get_history(limit=1)

        self.assertTrue(len(history) >= 1)
        self.assertEqual(history[-1]["content"], "BITTU test message")

    def test_ai_router_creation(self):
        from brain.ai_router import AIRouter

        router = AIRouter()

        self.assertTrue(
            callable(router.generate)
        )
        self.assertTrue(
            callable(router.generate_with_fallback)
        )
        self.assertTrue(
            callable(router.get_available_providers)
        )

    def test_ai_brain_creation(self):
        from brain.ai_brain import AIBrain

        brain = AIBrain(ai_mode="offline")

        self.assertIsNotNone(brain)
        self.assertEqual(brain.get_mode(), "offline")

    def test_ai_brain_rejects_invalid_mode(self):
        from brain.ai_brain import AIBrain

        with self.assertRaises(ValueError):
            AIBrain(ai_mode="invalid_mode")

    def test_ai_brain_offline_ask(self):
        from brain.ai_brain import AIBrain

        offline = MagicMock()
        offline.respond.return_value = "BITTU offline response"

        memory = MagicMock()
        memory.get_history.return_value = []
        memory.get_facts.return_value = []
        memory.get_summary.return_value = ""

        brain = AIBrain(
            memory=memory,
            offline_brain=offline,
            ai_mode="offline",
        )

        answer = brain.ask("test message")

        self.assertEqual(answer, "BITTU offline response")
        memory.save.assert_any_call("user", "test message")
        memory.save.assert_any_call(
            "assistant",
            "BITTU offline response",
        )

    def test_ai_brain_online_provider(self):
        from brain.ai_brain import AIBrain

        memory = MagicMock()
        memory.get_history.return_value = []
        memory.get_facts.return_value = []
        memory.get_summary.return_value = ""

        router = MagicMock()
        router.generate_with_fallback.return_value = {
            "success": True,
            "provider": "gemini",
            "answer": "Online response",
            "errors": {},
        }

        brain = AIBrain(
            memory=memory,
            ai_router=router,
            ai_mode="online",
        )

        answer = brain.ask("online test")

        self.assertEqual(answer, "Online response")
        router.generate_with_fallback.assert_called_once()

    def test_current_information_questions_trigger_web_search(self):
        from brain.ai_brain import AIBrain

        self.assertTrue(AIBrain.needs_web_search("Aaj kaun si nayi movie release hui?"))
        self.assertTrue(AIBrain.needs_web_search("latest technology news"))
        self.assertFalse(AIBrain.needs_web_search("hello Bittu"))
        self.assertFalse(AIBrain.needs_web_search("movie kya hoti hai?"))
        self.assertFalse(AIBrain.needs_web_search("explain film history"))
        self.assertTrue(AIBrain.needs_web_search("What is the weather in Delhi?"))

    def test_live_search_context_is_sent_to_online_provider(self):
        from brain.ai_brain import AIBrain

        memory = MagicMock()
        memory.get_history.return_value = []
        memory.get_facts.return_value = []
        memory.get_summary.return_value = ""

        router = MagicMock()
        router.generate_with_fallback.return_value = {
            "success": True,
            "provider": "gemini",
            "answer": "Search-backed response",
            "errors": {},
        }

        web_search = MagicMock()
        web_search.search.return_value = {
            "success": True,
            "provider": "tavily",
            "answer": "A new film was released today.",
            "results": [],
            "result_count": 1,
        }
        web_search.format_results.return_value = (
            "A new film was released today. Source: https://example.test/movie"
        )
        web_search.format_sources.return_value = (
            "Sources:\n- Example Movie News — https://example.test/movie"
        )

        brain = AIBrain(
            memory=memory,
            ai_router=router,
            web_search=web_search,
            ai_mode="online",
        )
        answer = brain.ask("Aaj kaun si nayi movie release hui?")

        self.assertIn("Search-backed response", answer)
        self.assertIn("Sources:", answer)
        self.assertIn("https://example.test/movie", answer)
        web_search.search.assert_called_once()
        prompt = router.generate_with_fallback.call_args.args[0]
        self.assertIn("Live web search results", prompt)
        self.assertIn("example.test/movie", prompt)
        self.assertTrue(brain.last_result["web_search"]["success"])


    def test_memory_context_can_be_null(self):
        from brain.ai_brain import AIBrain

        brain = AIBrain(ai_mode="offline")
        prompt = brain._build_prompt("hello", memory_context=None)
        self.assertIn("User: hello", prompt)

    def test_web_source_formatter_rejects_non_web_urls_and_deduplicates(self):
        from commands.web_search import WebSearch

        search = WebSearch(api_key="test")
        formatted = search.format_sources({
            "success": True,
            "results": [
                {"title": "One", "url": "https://example.com/article"},
                {"title": "Duplicate", "url": "https://example.com/article"},
                {"title": "Unsafe", "url": "javascript:alert(1)"},
                {"title": "Two", "url": "http://example.org/news"},
            ],
        })

        self.assertIn("https://example.com/article", formatted)
        self.assertIn("http://example.org/news", formatted)
        self.assertEqual(formatted.count("https://example.com/article"), 1)
        self.assertNotIn("javascript:", formatted)

    def test_missing_web_search_key_does_not_guess_current_facts(self):
        from brain.ai_brain import AIBrain

        memory = MagicMock()
        memory.get_history.return_value = []
        memory.get_facts.return_value = []
        memory.get_summary.return_value = ""

        router = MagicMock()
        web_search = MagicMock()
        web_search.search.return_value = {
            "success": False,
            "error": "TAVILY_API_KEY is not configured.",
        }

        brain = AIBrain(
            memory=memory,
            ai_router=router,
            web_search=web_search,
            ai_mode="online",
        )
        answer = brain.ask("Aaj ki latest movie release batao")

        self.assertIn("TAVILY_API_KEY", answer)
        router.generate_with_fallback.assert_not_called()
        self.assertFalse(brain.last_result["success"])

    def test_provider_selection_forwarded(self):
        from brain.ai_brain import AIBrain

        memory = MagicMock()
        memory.get_history.return_value = []
        memory.get_facts.return_value = []
        memory.get_summary.return_value = ""

        router = MagicMock()
        router.generate_with_fallback.return_value = {
            "success": True,
            "provider": "deepseek",
            "answer": "Test response",
            "errors": {},
        }

        brain = AIBrain(
            memory=memory,
            ai_router=router,
            ai_mode="online",
        )

        brain.ask("test", provider="deepseek")

        router.generate_with_fallback.assert_called_once()
        self.assertEqual(
            router.generate_with_fallback.call_args.kwargs[
                "preferred_provider"
            ],
            "deepseek",
        )

    def test_free_only_router_never_tries_paid_provider_fallback(self):
        from brain.ai_router import AIRouter

        router = AIRouter(default_provider="gemini")
        router.free_only = True

        free_provider = MagicMock()
        free_provider.get_status.return_value = {"available": True}
        free_provider.generate.side_effect = RuntimeError("free endpoints unavailable")

        paid_provider = MagicMock()
        paid_provider.get_status.return_value = {"available": True}
        router.providers = {
            "openrouter": free_provider,
            "gemini": paid_provider,
        }

        result = router.generate_with_fallback(
            "hello",
            preferred_provider="gemini",
        )

        self.assertFalse(result["success"])
        free_provider.generate.assert_called_once_with("hello")
        paid_provider.generate.assert_not_called()


    def test_single_provider_router_uses_self_hosted_without_fallback(self):
        from brain.ai_router import AIRouter

        router = AIRouter(default_provider="self_hosted")
        router.free_only = True
        self_hosted = MagicMock()
        self_hosted.get_status.return_value = {"available": True}
        self_hosted.generate.return_value = "Self-hosted response"
        external = MagicMock()
        external.get_status.return_value = {"available": True}
        router.providers = {
            "self_hosted": self_hosted,
            "openrouter": external,
            "gemini": external,
        }

        result = router.generate_with_fallback(
            "hello",
            preferred_provider="gemini",
        )

        self.assertTrue(result["success"])
        self.assertEqual(result["provider"], "self_hosted")
        self_hosted.generate.assert_called_once_with("hello")
        external.generate.assert_not_called()

    def test_single_provider_mode_ignores_client_provider_override(self):
        from brain.ai_router import AIRouter

        router = AIRouter(default_provider="self_hosted")
        router.free_only = False
        router.single_provider_only = True
        self_hosted = MagicMock()
        self_hosted.get_status.return_value = {"available": True}
        self_hosted.generate.return_value = "Private model response"
        external = MagicMock()
        external.get_status.return_value = {"available": True}
        router.providers = {"self_hosted": self_hosted, "openrouter": external}

        result = router.generate_with_fallback(
            "hello",
            preferred_provider="openrouter",
        )

        self.assertTrue(result["success"])
        self.assertEqual(result["provider"], "self_hosted")
        self_hosted.generate.assert_called_once_with("hello")
        external.generate.assert_not_called()


    def test_free_only_router_uses_cloudflare_without_paid_fallback(self):
        from brain.ai_router import AIRouter

        router = AIRouter(default_provider="cloudflare")
        router.free_only = True
        cloudflare = MagicMock()
        cloudflare.get_status.return_value = {"available": True}
        cloudflare.generate.side_effect = RuntimeError("daily free quota exhausted")
        paid_provider = MagicMock()
        paid_provider.get_status.return_value = {"available": True}
        router.providers = {
            "cloudflare": cloudflare,
            "gemini": paid_provider,
            "openrouter": paid_provider,
        }

        result = router.generate_with_fallback(
            "hello",
            preferred_provider="gemini",
        )

        self.assertFalse(result["success"])
        cloudflare.generate.assert_called_once_with("hello")
        paid_provider.generate.assert_not_called()

    def test_online_brain_does_not_switch_to_offline_after_model_failure(self):
        from brain.ai_brain import AIBrain

        memory = MagicMock()
        memory.get_history.return_value = []
        memory.get_facts.return_value = []
        memory.get_summary.return_value = ""

        router = MagicMock()
        router.generate_with_fallback.return_value = {
            "success": False,
            "provider": None,
            "answer": None,
            "errors": {"openrouter": "rate limited"},
        }

        offline = MagicMock()
        brain = AIBrain(
            memory=memory,
            offline_brain=offline,
            ai_router=router,
            ai_mode="online",
        )
        answer = brain.ask("Explain this")

        self.assertIn("online", answer.lower())
        offline.respond.assert_not_called()

    def test_model_manager_creation(self):
        from brain.model_manager import ModelManager
        self.assertIsNotNone(ModelManager())

    def test_answer_processing_classes(self):
        from brain.answer_comparator import AnswerComparator
        from brain.answer_merger import AnswerMerger
        from brain.debate_engine import DebateEngine

        self.assertIsNotNone(AnswerComparator())
        self.assertIsNotNone(AnswerMerger())
        self.assertIsNotNone(DebateEngine())

    def test_missing_module_detection(self):
        with self.assertRaises(ModuleNotFoundError):
            importlib.import_module(
                "brain.this_module_does_not_exist"
            )


if __name__ == "__main__":
    unittest.main(verbosity=2)
