import unittest

from backend.agent_engine import AgentEngine


class TestAgentEngine(unittest.TestCase):
    def test_plan_returns_allowlisted_tool(self):
        plan = AgentEngine.plan("Please calculate 12 + 8")
        self.assertEqual(plan["suggested_tool"], "calculator")
        self.assertEqual(plan["execution_policy"], "allowlisted_tools_only")

    def test_calculator_valid_arithmetic(self):
        self.assertEqual(AgentEngine.calculate("(12 + 8) * 2"), 40)

    def test_calculator_rejects_code_execution(self):
        with self.assertRaisesRegex(ValueError, "Only numeric arithmetic"):
            AgentEngine.calculate("__import__('os').system('echo no')")

    def test_calculator_rejects_large_exponent(self):
        with self.assertRaisesRegex(ValueError, "Exponent"):
            AgentEngine.calculate("9 ** 99")

    def test_calculator_rejects_complex_results(self):
        with self.assertRaisesRegex(ValueError, "Complex numbers"):
            AgentEngine.calculate("(-1) ** 0.5")

    def test_calculator_rejects_divide_by_zero(self):
        with self.assertRaisesRegex(ValueError, "divide by zero"):
            AgentEngine.calculate("3 / 0")

    def test_unknown_tool_is_rejected(self):
        with self.assertRaisesRegex(ValueError, "allowlist"):
            AgentEngine().execute_tool("shell", {"command": "whoami"})

    def test_tool_dispatches_calculator(self):
        result = AgentEngine().execute_tool("calculator", {"expression": "7 * 6"})
        self.assertEqual(result["result"], 42)


if __name__ == "__main__":
    unittest.main()
