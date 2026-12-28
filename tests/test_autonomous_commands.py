"""Tests for BITTU's bounded autonomous slash-command registry."""
import unittest

from commands.autonomous_commands import (
    COMMAND_SPECS,
    HELP_TEXT,
    dispatch_autonomous_command,
    parse_command,
)
from commands.slash_commands import COMMAND_INSTRUCTIONS


class TestAutonomousCommandRegistry(unittest.TestCase):
    def test_plain_chat_is_not_treated_as_a_command(self):
        self.assertIsNone(parse_command("Please explain this"))
        self.assertIsNone(dispatch_autonomous_command("hello BITTU"))

    def test_help_text_uses_real_line_breaks_for_repair_commands(self):
        self.assertNotIn("\\n", HELP_TEXT)
        lines = HELP_TEXT.splitlines()
        engineering_index = next(i for i, line in enumerate(lines) if line.startswith("Engineering:"))
        backend_index = next(i for i, line in enumerate(lines) if line.startswith("Other backend commands:"))
        self.assertLess(engineering_index, backend_index)

    def test_requested_beast_commands_are_registered(self):
        expected = {
            "bittu-beast", "beast-mode", "audit", "debug", "bhasa-x-beast", "brain-evolve", "github-hunter",
            "repo-integrator", "solution-loop", "full-test", "auto-fix", "verify",
            "multi-ai", "infinite-memory", "deep-research",
            "coding-agent", "self-improve", "agent-swarm", "tool-master",
            "vision-studio", "voice-master", "security-shield",
            "performance-boost", "memory-manager", "quality-gate",
            "github-release", "status-report",
        }
        self.assertTrue(expected.issubset(COMMAND_SPECS))
        for name in expected:
            with self.subTest(command=name):
                parsed = parse_command(f"/{name} inspect this")
                self.assertEqual(parsed["name"], name)
                self.assertEqual(parsed["task"], "inspect this")

    def test_aliases_are_normalized(self):
        self.assertEqual(parse_command("/berserk repair")[ "name"], "beast-mode")
        self.assertEqual(parse_command("/beastmode build")[ "name"], "beast-mode")
        self.assertEqual(parse_command("/solution fix login")[ "name"], "solution-loop")
        self.assertEqual(parse_command("/solution-loop fix login")["name"], "solution-loop")
        self.assertEqual(parse_command("/fix-loop fix login")["name"], "solution-loop")
        self.assertEqual(parse_command("/bhasa-x-beast test")["name"], "bhasa-x-beast")
        self.assertEqual(parse_command("/bhasha-x-beast test")["name"], "bhasa-x-beast")
        self.assertEqual(parse_command("/repair-loop fix login")[ "name"], "solution-loop")
        self.assertEqual(parse_command("/fulltest suite")[ "name"], "full-test")
        self.assertEqual(parse_command("/auto-fix fix login")[ "name"], "auto-fix")
        self.assertEqual(parse_command("/githubhunter audit")[ "name"], "github-hunter")
        self.assertEqual(parse_command("/statusreport")[ "name"], "status-report")

    def test_response_shortcuts_use_unified_dispatch_and_unknowns_fall_back(self):
        research = dispatch_autonomous_command("/research latest Android")
        explain = dispatch_autonomous_command("/explain photosynthesis")
        self.assertEqual(research["kind"], "brain")
        self.assertIn("Search the web for", research["prompt"])
        self.assertNotIn("\\n", research["prompt"])
        self.assertEqual(explain["kind"], "brain")
        self.assertIn("Explain the topic accurately", explain["prompt"])
        self.assertIsNone(dispatch_autonomous_command("/not-a-real-command test"))

    def test_status_report_uses_live_snapshot_fields(self):
        result = dispatch_autonomous_command(
            "/status-report",
            runtime_snapshot={
                "providers": {
                    "openrouter": {"available": True},
                    "gemini": {"available": False},
                },
                "routing": {
                    "default_provider": "openrouter",
                    "provider_order": ["openrouter", "gemini"],
                },
                "security": {"rate_limiter_store": "valkey"},
                "memory": {"cloud_enabled": True, "profile_present": True, "recent_message_count": 6},
                "embeddings": {"enabled": True, "loaded": False},
                "search": {"configured": True},
            },
        )
        self.assertEqual(result["kind"], "local")
        self.assertIn("AI providers ready: 1", result["answer"])
        self.assertIn("Default provider: openrouter", result["answer"])
        self.assertIn("Recent", result["answer"]) if "Recent" in result["answer"] else None
        self.assertIn("not connected to this API runtime", result["answer"])

    def test_multi_ai_reports_readiness_without_credentials(self):
        result = dispatch_autonomous_command(
            "/multi-ai",
            runtime_snapshot={
                "providers": {
                    "openrouter": {"available": True},
                    "openai": {"available": False},
                },
                "routing": {"default_provider": "openrouter", "auto_route": True},
            },
        )
        self.assertIn("openrouter: ready", result["answer"])
        self.assertIn("openai: not ready", result["answer"])
        self.assertNotIn("API_KEY", result["answer"])

    def test_memory_and_security_commands_are_read_only(self):
        memory = dispatch_autonomous_command(
            "/memory-manager",
            runtime_snapshot={
                "memory": {"cloud_enabled": True, "profile_present": True},
            },
        )
        security = dispatch_autonomous_command(
            "/security-shield",
            runtime_snapshot={
                "security": {
                    "rate_limit": 30,
                    "time_window_seconds": 60,
                    "rate_limiter_store": "valkey",
                    "valkey_configured": True,
                },
            },
        )
        self.assertIn("read-only", memory["answer"])
        self.assertIn("Rate limiter store: valkey", security["answer"])

    def test_admin_only_external_writes_are_blocked_without_admin(self):
        for name in ("repo-integrator", "github-release"):
            with self.subTest(command=name):
                result = dispatch_autonomous_command(f"/{name} deploy", is_admin=False)
                self.assertEqual(result["kind"], "blocked")
                self.assertIn("Permission denied", result["answer"])

    def test_admin_external_writes_still_require_a_configured_executor(self):
        result = dispatch_autonomous_command("/github-release v1.0", is_admin=True)
        self.assertEqual(result["kind"], "unavailable")
        self.assertIn("No repository", result["answer"])
        self.assertIn("No repository", result["answer"])

    def test_ai_commands_preserve_execution_and_truthfulness_contract(self):
        result = dispatch_autonomous_command("/coding-agent fix a parser bug")
        self.assertEqual(result["kind"], "brain")
        self.assertIn("Never invent tests", result["prompt"])
        self.assertIn("fix a parser bug", result["prompt"])
        self.assertIn("repository files were changed", result["prompt"])


    def test_solution_loop_has_bounded_repair_test_and_recheck_cycle(self):
        result = dispatch_autonomous_command(
            "/solution fix the current failing CI check",
        )
        self.assertEqual(result["kind"], "brain")
        prompt = result["prompt"]
        for expected in (
            "reproduce the failure",
            "Trace the root cause",
            "Apply the smallest safe change",
            "focused regression test",
            "re-run the original failing check",
            "repeat from step 3",
            "at most 5 repair cycles",
            "BLOCKED/INCOMPLETE",
            "Never spin indefinitely",
        ):
            with self.subTest(expected=expected):
                self.assertIn(expected.lower(), prompt.lower())

    def test_beast_mode_uses_the_same_repair_loop(self):
        result = dispatch_autonomous_command("/beast-mode repair all failing checks")
        self.assertEqual(result["kind"], "brain")
        self.assertIn("ITERATIVE SOLUTION LOOP (mandatory)", result["prompt"])
        self.assertIn("maximum 5 repair cycles", result["prompt"])
        self.assertIn("Do not merge", result["prompt"])

    def test_help_command_lists_repair_and_verification_shortcuts(self):
        result = dispatch_autonomous_command("/help")
        self.assertEqual(result["kind"], "local")
        for command in ("/solution", "/solution-loop", "/repair-loop", "/fix-loop", "/beast-mode", "/berserk", "/audit", "/debug", "/full-test", "/auto-fix", "/verify", "/bhasa-x-beast"):
            with self.subTest(command=command):
                self.assertIn(command, result["answer"])

    def test_full_test_command_is_read_only_and_never_fabricates_checks(self):
        result = dispatch_autonomous_command("/full-test run all checks")
        self.assertEqual(result["kind"], "brain")
        prompt = result["prompt"]
        self.assertIn("FULL TEST MODE (read-only)", prompt)
        self.assertIn("PASS, FAIL or NOT RUN", prompt)
        self.assertIn("never simulate execution", prompt.lower())
        self.assertIn("Do not change source", prompt)

    def test_berserk_alias_uses_the_same_bounded_repair_protocol(self):
        result = dispatch_autonomous_command("/berserk repair all failures")
        self.assertEqual(result["command"], "beast-mode")
        self.assertIn("ITERATIVE SOLUTION LOOP (mandatory)", result["prompt"])
        self.assertIn("maximum 5 repair cycles", result["prompt"])

    def test_auto_fix_uses_the_bounded_repair_protocol(self):
        result = dispatch_autonomous_command("/auto-fix repair the failing feature")
        self.assertEqual(result["kind"], "brain")
        self.assertIn("ITERATIVE SOLUTION LOOP (mandatory)", result["prompt"])
        self.assertIn("maximum 5 repair cycles", result["prompt"])
        self.assertIn("Do not merge, release", result["prompt"])

    def test_verify_command_is_read_only(self):
        result = dispatch_autonomous_command("/verify latest changes")
        self.assertEqual(result["kind"], "brain")
        self.assertIn("VERIFY MODE (read-only)", result["prompt"])
        self.assertIn("Do not edit files", result["prompt"])
        self.assertIn("NOT VERIFIED", result["prompt"])

    def test_workflow_helpers_are_recognized_without_claiming_context_compaction(self):
        status = dispatch_autonomous_command("/status")
        compact = dispatch_autonomous_command("/compact")
        self.assertEqual(status["kind"], "local")
        self.assertIn("not model context-token usage", status["answer"])
        self.assertEqual(compact["kind"], "brain")
        self.assertIn("does not alter", compact["prompt"])


    def test_audit_is_read_only_and_reports_evidence_status(self):
        result = dispatch_autonomous_command("/audit full project")
        self.assertEqual(result["kind"], "brain")
        prompt = result["prompt"]
        self.assertIn("READ-ONLY ENGINEERING AUDIT", prompt)
        self.assertIn("PASS, FAIL or NOT RUN", prompt)
        self.assertIn("Do not edit files", prompt)
        self.assertNotIn("\\n", prompt)

    def test_debug_is_registered_and_uses_bounded_regression_repair(self):
        result = dispatch_autonomous_command("/debug reproduce the login crash")
        self.assertEqual(result["command"], "debug")
        self.assertEqual(result["kind"], "brain")
        self.assertIn("ITERATIVE SOLUTION LOOP (mandatory)", result["prompt"])
        self.assertIn("reproduce the login crash", result["prompt"])
        self.assertIn("maximum 5 repair cycles", result["prompt"])

    def test_bhasa_x_beast_has_a_dedicated_multilingual_test_contract(self):
        result = dispatch_autonomous_command("/bhasa-x-beast audit translation pipeline")
        self.assertEqual(result["command"], "bhasa-x-beast")
        self.assertEqual(result["kind"], "brain")
        prompt = result["prompt"]
        self.assertNotIn("\\n", prompt)
        for expected in ("BHASHA-X MULTILINGUAL ENGINEERING MODE", "Hindi", "English",
                         "Hinglish", "Roman Hindi", "Unicode", "transliteration",
                         "accuracy", "maximum 5 repair cycles"):
            with self.subTest(expected=expected):
                self.assertIn(expected.lower(), prompt.lower())


    def test_all_response_shortcuts_are_registered_and_dispatched_by_unified_registry(self):
        for name in COMMAND_INSTRUCTIONS:
            with self.subTest(command=name):
                self.assertIn(name, COMMAND_SPECS)
                result = dispatch_autonomous_command(f"/{name} test task")
                self.assertIsNotNone(result)
                self.assertEqual(result["kind"], "brain")
                self.assertIn("test task", result["prompt"])
                self.assertNotIn("\\n", result["prompt"])


if __name__ == "__main__":
    unittest.main()
