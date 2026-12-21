"""Allowlisted task planning and tool execution for BITTU AI.

The agent never evaluates arbitrary code, runs shell commands, or takes
unrequested device actions. It can only invoke explicitly registered tools.
"""

from __future__ import annotations

import ast
import math
import operator
import re
from typing import Any, Optional

from backend.pdf_engine import PDFEngine


class AgentEngine:
    MAX_EXPRESSION_LENGTH = 256
    OPERATORS = {
        ast.Add: operator.add,
        ast.Sub: operator.sub,
        ast.Mult: operator.mul,
        ast.Div: operator.truediv,
        ast.FloorDiv: operator.floordiv,
        ast.Mod: operator.mod,
        ast.Pow: operator.pow,
    }
    UNARY = {ast.UAdd: operator.pos, ast.USub: operator.neg}

    def __init__(self, web_search=None, pdf_engine: Optional[PDFEngine] = None):
        self.web_search = web_search
        self.pdf_engine = pdf_engine or PDFEngine()

    @staticmethod
    def plan(task: str) -> dict[str, Any]:
        if not isinstance(task, str) or not task.strip() or len(task) > 5000:
            raise ValueError("Task must contain 1 to 5000 characters.")
        clean = task.strip()
        lowered = clean.lower()
        if any(word in lowered for word in ("pdf", "document", "दस्तावेज")):
            suggested = "pdf_extract"
            note = "Upload a PDF to extract selectable text; scanned pages need OCR."
        elif any(word in lowered for word in ("search", "latest", "today", "news", "खोज")):
            suggested = "web_search"
            note = "Live search requires a configured search provider and may have its own quota."
        elif re.search(r"\d\s*[+*/%-]\s*\d", clean):
            suggested = "calculator"
            note = "A bounded arithmetic tool can calculate this expression."
        else:
            suggested = "ai_chat"
            note = "Use the configured single AI model to answer; no provider fallback is allowed."
        return {
            "success": True,
            "task": clean,
            "steps": [
                {"step": 1, "action": "understand", "status": "planned"},
                {"step": 2, "action": suggested, "status": "awaiting_user_or_tool_input"},
                {"step": 3, "action": "review_result", "status": "planned"},
            ],
            "suggested_tool": suggested,
            "note": note,
            "execution_policy": "allowlisted_tools_only",
        }

    @classmethod
    def calculate(cls, expression: str) -> float | int:
        if not isinstance(expression, str) or not expression.strip():
            raise ValueError("A calculation expression is required.")
        if len(expression) > cls.MAX_EXPRESSION_LENGTH:
            raise ValueError("Expression is too long.")
        try:
            tree = ast.parse(expression, mode="eval")
        except SyntaxError as exc:
            raise ValueError("Invalid arithmetic expression.") from exc

        def evaluate(node, depth=0):
            if depth > 12:
                raise ValueError("Expression is too complex.")
            if isinstance(node, ast.Expression):
                return evaluate(node.body, depth + 1)
            if isinstance(node, ast.Constant) and isinstance(node.value, (int, float)) and not isinstance(node.value, bool):
                if abs(node.value) > 10**12:
                    raise ValueError("Number is outside the allowed range.")
                return node.value
            if isinstance(node, ast.UnaryOp) and type(node.op) in cls.UNARY:
                return cls.UNARY[type(node.op)](evaluate(node.operand, depth + 1))
            if isinstance(node, ast.BinOp) and type(node.op) in cls.OPERATORS:
                left = evaluate(node.left, depth + 1)
                right = evaluate(node.right, depth + 1)
                if isinstance(node.op, ast.Pow) and abs(right) > 8:
                    raise ValueError("Exponent is outside the allowed range.")
                if isinstance(node.op, (ast.Div, ast.FloorDiv, ast.Mod)) and right == 0:
                    raise ValueError("Cannot divide by zero.")
                result = cls.OPERATORS[type(node.op)](left, right)
                if isinstance(result, complex):
                    raise ValueError("Complex numbers are not supported.")
                if not math.isfinite(float(result)) or abs(result) > 10**15:
                    raise ValueError("Result is outside the allowed range.")
                return result
            raise ValueError("Only numeric arithmetic is allowed.")

        result = evaluate(tree)
        if isinstance(result, complex) or not isinstance(result, (int, float)) or not math.isfinite(float(result)):
            raise ValueError("Calculation result is not finite.")
        return result

    def execute_tool(self, tool_name: str, arguments: dict[str, Any]) -> dict[str, Any]:
        if not isinstance(arguments, dict):
            raise ValueError("Tool arguments must be an object.")
        if tool_name == "calculator":
            result = self.calculate(str(arguments.get("expression", "")))
            return {"success": True, "tool": tool_name, "result": result}
        if tool_name == "web_search":
            query = str(arguments.get("query", "")).strip()
            if not query or len(query) > 500:
                raise ValueError("Search query must contain 1 to 500 characters.")
            if self.web_search is None:
                raise RuntimeError("Web search is not configured.")
            result = self.web_search.search(query, max_results=5)
            return {"success": bool(result.get("success")), "tool": tool_name, "result": result}
        if tool_name == "pdf_extract":
            encoded = arguments.get("pdf_base64")
            if not isinstance(encoded, str) or len(encoded) > 11_200_000:
                raise ValueError("PDF base64 data is missing or too large.")
            import base64
            import binascii
            try:
                raw = base64.b64decode(encoded, validate=True)
            except (binascii.Error, ValueError) as exc:
                raise ValueError("PDF must be valid base64 data.") from exc
            result = self.pdf_engine.extract(raw)
            return {"success": True, "tool": tool_name, "result": result}
        raise ValueError("This tool is not in BITTU's allowlist.")
