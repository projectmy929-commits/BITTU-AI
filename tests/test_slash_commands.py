"""Regression tests for BITTU's slash-command shortcuts."""
import unittest

from commands.slash_commands import (
    COMMAND_INSTRUCTIONS,
    HELP_TEXT,
    parse_slash_command,
)


class TestSlashCommands(unittest.TestCase):
    def test_plain_chat_is_not_interpreted_as_a_command(self):
        self.assertIsNone(parse_slash_command("Explain photosynthesis"))
        self.assertIsNone(parse_slash_command(""))
        self.assertIsNone(parse_slash_command(None))

    def test_all_documented_commands_are_registered(self):
        for name in list(COMMAND_INSTRUCTIONS) + ["berserk"]:
            with self.subTest(command=name):
                parsed = parse_slash_command(f"/{name} do this task")
                self.assertIsNotNone(parsed)
                self.assertEqual(parsed["command"], name)
                self.assertIn("do this task", parsed["prompt"])
                self.assertIsNone(parsed["response"])

    def test_help_is_local_and_lists_berserk(self):
        parsed = parse_slash_command("/help")
        self.assertEqual(parsed["command"], "help")
        self.assertEqual(parsed["response"], HELP_TEXT)
        self.assertIn("/berserk", parsed["response"])
        self.assertIn("/research", parsed["response"])


    def test_repair_help_uses_real_line_breaks(self):
        self.assertNotIn("\\n", HELP_TEXT)
        lines = HELP_TEXT.splitlines()
        repair_index = next(i for i, line in enumerate(lines) if line.startswith("Repair loop:"))
        workflow_index = next(i for i, line in enumerate(lines) if line.startswith("Workflow helpers:"))
        self.assertLess(repair_index, workflow_index)


    def test_unknown_command_returns_help_direction(self):
        parsed = parse_slash_command("/not-a-real-command hello")
        self.assertEqual(parsed["command"], "not-a-real-command")
        self.assertIn("/help", parsed["response"])
        self.assertEqual(parsed["prompt"], "")

    def test_command_name_is_case_insensitive_and_task_is_preserved(self):
        parsed = parse_slash_command("/DeBuG  ValueError in parser ")
        self.assertEqual(parsed["command"], "debug")
        self.assertEqual(parsed["task"], "ValueError in parser")
        self.assertIn("ValueError in parser", parsed["prompt"])

    def test_research_explicitly_asks_for_live_search(self):
        parsed = parse_slash_command("/research latest Android security updates")
        self.assertIn("Search the web for", parsed["prompt"])
        self.assertIn("latest Android security updates", parsed["prompt"])

    def test_empty_command_uses_conversation_context(self):
        parsed = parse_slash_command("/summarize")
        self.assertIn("most recent relevant topic", parsed["prompt"])

    def test_berserk_is_rigorous_but_does_not_bypass_safety(self):
        parsed = parse_slash_command("/berserk")
        self.assertEqual(parsed["command"], "berserk")
        self.assertIn("maximum rigor", parsed["prompt"])
        self.assertIn("safety", parsed["prompt"])
        self.assertIn("Never claim to have changed files", parsed["prompt"])


if __name__ == "__main__":
    unittest.main()
