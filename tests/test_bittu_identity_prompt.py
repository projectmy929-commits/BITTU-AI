"""Regression tests for BITTU's public identity and system-role prompting."""

import unittest
from unittest.mock import MagicMock, patch

from brain.ai_brain import AIBrain, BITTU_SYSTEM_PROMPT, clean_assistant_answer
from brain.ai_router import AIRouter
from brain.providers.custom import CustomProvider
from brain.providers.openrouter import OpenRouterProvider


class TestBittuIdentityPrompt(unittest.TestCase):
    def test_identity_is_a_system_instruction_not_user_text(self):
        memory = MagicMock()
        router = MagicMock()
        router.generate_with_fallback.return_value = {
            "success": True,
            "provider": "openrouter",
            "answer": "Main BITTU AI hoon.",
            "errors": {},
        }
        brain = AIBrain(memory=memory, ai_router=router, ai_mode="online")

        answer = brain.ask("Who created you?", persist_memory=False)

        self.assertEqual(answer, "Main BITTU AI hoon.")
        kwargs = router.generate_with_fallback.call_args.kwargs
        self.assertEqual(kwargs["system_prompt"], BITTU_SYSTEM_PROMPT)
        self.assertIn("Your name is BITTU AI", kwargs["system_prompt"])
        self.assertIn("Hariom Ojha", kwargs["system_prompt"])
        self.assertIn("The project creator is Hariom Ojha", kwargs["system_prompt"])
        self.assertIn("invent model-training facts", kwargs["system_prompt"])
        self.assertNotIn("Nemotron", router.generate_with_fallback.call_args.args[0])
        self.assertIn("Never insult, tease, scold, argue", BITTU_SYSTEM_PROMPT)
        self.assertIn("Never say you remember the user's name", BITTU_SYSTEM_PROMPT)
        self.assertIn("NEVER start your answer with", BITTU_SYSTEM_PROMPT)
        self.assertIn("User: Who created you?", router.generate_with_fallback.call_args.args[0])

    def test_router_forwards_system_prompt_to_custom_provider(self):
        router = AIRouter(default_provider="custom", provider_order=["custom"])
        custom = MagicMock()
        custom.get_status.return_value = {"available": True}
        custom.generate.return_value = "ok"
        router.providers = {"custom": custom}

        result = router.generate_with_fallback(
            "User: hello",
            system_prompt="You are BITTU AI.",
        )

        self.assertTrue(result["success"])
        custom.generate.assert_called_once_with(
            "User: hello",
            system_prompt="You are BITTU AI.",
        )


class TestProviderSystemRole(unittest.TestCase):
    @staticmethod
    def fake_response():
        response = MagicMock()
        response.choices = [MagicMock()]
        response.choices[0].message.content = "BITTU response"
        return response

    def test_custom_provider_sends_system_role_and_caps_output(self):
        with patch("openai.OpenAI") as openai_client:
            client = openai_client.return_value
            client.chat.completions.create.return_value = self.fake_response()
            provider = CustomProvider(
                base_url="https://models.example.com/v1",
                api_key="test-key",
                model="custom-model",
            )
            answer = provider.generate(
                "User: hello",
                system_prompt="You are BITTU AI.",
            )

        self.assertEqual(answer, "BITTU response")
        call = client.chat.completions.create.call_args.kwargs
        self.assertEqual(call["messages"][0]["role"], "system")
        self.assertEqual(call["messages"][0]["content"], "You are BITTU AI.")
        self.assertEqual(call["messages"][1]["role"], "user")
        self.assertEqual(call["max_tokens"], 256)

    def test_openrouter_provider_sends_system_role_and_caps_output(self):
        with patch("openai.OpenAI") as openai_client:
            client = openai_client.return_value
            client.chat.completions.create.return_value = self.fake_response()
            provider = OpenRouterProvider(
                api_key="test-key",
                model="tencent/hy4-flash:free",
            )
            answer = provider.generate(
                "User: hello",
                system_prompt="You are BITTU AI.",
            )

        self.assertEqual(answer, "BITTU response")
        call = client.chat.completions.create.call_args.kwargs
        self.assertEqual(call["messages"][0]["role"], "system")
        self.assertEqual(call["messages"][1]["role"], "user")
        self.assertEqual(call["max_tokens"], 384)
        self.assertEqual(
            call["extra_body"],
            {"reasoning": {"effort": "none", "exclude": True}},
        )




class TestAssistantAnswerCleanup(unittest.TestCase):
    def test_removes_repeated_speaker_prefix(self):
        self.assertEqual(
            clean_assistant_answer("BITTU: BITTU AI: Namaste!"),
            "Namaste!",
        )

    def test_removes_only_adjacent_duplicate_paragraphs(self):
        self.assertEqual(
            clean_assistant_answer("Jawab yeh hai.\n\nJawab yeh hai.\n\nAur ek baat."),
            "Jawab yeh hai.\n\nAur ek baat.",
        )

    def test_preserves_empty_and_non_string_values(self):
        self.assertEqual(clean_assistant_answer("  "), "")
        self.assertEqual(clean_assistant_answer(None), "")


if __name__ == "__main__":
    unittest.main(verbosity=2)
