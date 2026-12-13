
"""
BITTU AI - Brain Test Suite
Tests core AI brain modules and their basic behavior.
"""

import unittest
import importlib
import inspect
from unittest.mock import MagicMock, patch


class TestBITTUBrain(unittest.TestCase):

    @classmethod
    def setUpClass(cls):
        cls.modules = [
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

    # ---------------------------------
    # PACKAGE AND MODULE TESTS
    # ---------------------------------

    def test_all_core_modules_import(self):
        """Every core module should import successfully."""

        for module_name in self.modules:
            with self.subTest(module=module_name):
                module = importlib.import_module(module_name)
                self.assertIsNotNone(module)

    def test_brain_package_version(self):
        import brain

        self.assertTrue(
            hasattr(brain, "__version__"),
            "Brain package version is missing."
        )

    # ---------------------------------
    # CLASS EXISTENCE TESTS
    # ---------------------------------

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
            with self.subTest(class_name=cls.__name__):
                self.assertTrue(inspect.isclass(cls))

    # ---------------------------------
    # CONFIGURATION TESTS
    # ---------------------------------

    def test_config_defaults(self):
        from brain import config

        self.assertIsNotNone(config)

    def test_default_ai_mode(self):
        from brain import config

        if hasattr(config, "DEFAULT_AI_MODE"):
            self.assertIn(
                config.DEFAULT_AI_MODE,
                ["offline", "online", "hybrid"]
            )

    # ---------------------------------
    # OFFLINE BRAIN TESTS
    # ---------------------------------

    def test_offline_brain_creation(self):
        from brain.offline_brain import OfflineBrain

        offline = OfflineBrain()

        self.assertIsNotNone(offline)

    def test_offline_brain_response_method(self):
        from brain.offline_brain import OfflineBrain

        offline = OfflineBrain()

        self.assertTrue(
            any(
                callable(getattr(offline, name, None))
                for name in ("respond", "generate", "process")
            ),
            "OfflineBrain has no recognized response method."
        )

    # ---------------------------------
    # MEMORY TESTS
    # ---------------------------------

    def test_memory_creation(self):
        from brain.memory import Memory

        memory = Memory()

        self.assertIsNotNone(memory)

    def test_memory_basic_methods(self):
        from brain.memory import Memory

        memory = Memory()

        expected_methods = [
            "save",
            "search",
            "get_history",
        ]

        for method in expected_methods:
            with self.subTest(method=method):
                self.assertTrue(
                    callable(getattr(memory, method, None)),
                    f"Memory method missing: {method}"
                )

    # ---------------------------------
    # AI ROUTER TESTS
    # ---------------------------------

    def test_ai_router_creation(self):
        from brain.ai_router import AIRouter

        router = AIRouter()

        self.assertIsNotNone(router)

    def test_ai_router_provider_methods(self):
        from brain.ai_router import AIRouter

        router = AIRouter()

        self.assertTrue(
            callable(getattr(router, "generate", None))
        )

        self.assertTrue(
            callable(getattr(router, "get_available_providers", None))
        )

    # ---------------------------------
    # MODEL MANAGER TESTS
    # ---------------------------------

    def test_model_manager_creation(self):
        from brain.model_manager import ModelManager

        manager = ModelManager()

        self.assertIsNotNone(manager)

    # ---------------------------------
    # ANSWER PROCESSING TESTS
    # ---------------------------------

    def test_answer_comparator_creation(self):
        from brain.answer_comparator import AnswerComparator

        comparator = AnswerComparator()

        self.assertIsNotNone(comparator)

    def test_answer_merger_creation(self):
        from brain.answer_merger import AnswerMerger

        merger = AnswerMerger()

        self.assertIsNotNone(merger)

    def test_debate_engine_creation(self):
        from brain.debate_engine import DebateEngine

        engine = DebateEngine()

        self.assertIsNotNone(engine)

    # ---------------------------------
    # FAILURE HANDLING TESTS
    # ---------------------------------

    def test_missing_module_detection(self):
        with self.assertRaises(ModuleNotFoundError):
            importlib.import_module(
                "brain.this_module_does_not_exist"
            )

    def test_invalid_ai_mode_rejected_by_test(self):
        from brain import config

        if hasattr(config, "DEFAULT_AI_MODE"):
            self.assertNotEqual(
                config.DEFAULT_AI_MODE,
                "invalid_mode"
            )


if __name__ == "__main__":
    unittest.main(verbosity=2)
