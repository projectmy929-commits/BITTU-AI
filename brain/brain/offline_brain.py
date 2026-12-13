
import re
import ast
import operator
import datetime


class OfflineBrain:

    OPERATORS = {
        ast.Add: operator.add,
        ast.Sub: operator.sub,
        ast.Mult: operator.mul,
        ast.Div: operator.truediv,
        ast.FloorDiv: operator.floordiv,
        ast.Mod: operator.mod,
        ast.USub: operator.neg,
        ast.UAdd: operator.pos,
    }

    def respond(self, text):
        t = text.lower().strip()

        # Greetings
        if re.search(
            r"\b(hello|hi|hey|namaste|namaskar)\b", t
        ):
            return "Namaste! Main Bittu hoon. Bolo, kya madad karoon?"

        # Time
        if re.search(
            r"\b(time|samay|kitne baje)\b", t
        ):
            now = datetime.datetime.now()
            return f"Abhi {now.strftime('%I:%M %p')} baje hain."

        # Date
        if re.search(
            r"\b(date|tarikh|aaj ki date)\b", t
        ):
            now = datetime.datetime.now()
            return f"Aaj {now.strftime('%d %B %Y')} hai."

        # Identity
        if re.search(
            r"\b(kaun ho|tumhara naam|your name)\b", t
        ):
            return "Main Bittu hoon, tumhara personal AI assistant."

        # Thanks
        if re.search(
            r"\b(thanks|thank you|shukriya|dhanyavad)\b", t
        ):
            return "Koi baat nahi!"

        # Help
        if re.search(
            r"\b(help|madad|kya kar sakte ho)\b", t
        ):
            return (
                "Offline mode mein main time, date, "
                "greetings aur basic calculations kar sakta hoon."
            )

        # Goodbye
        if re.search(
            r"\b(bye|goodbye|alvida|tata)\b", t
        ):
            return "Theek hai. Phir milte hain!"

        # Calculator
        result = self.calculate(t)

        if result is not None:
            return result

        return None

    def calculate(self, text):
        text = text.replace("×", "*").replace("x", "*")

        # Sirf mathematical characters allow hain
        if not re.fullmatch(r"[\d\s.+\-*/()%]+", text):
            return None

        try:
            tree = ast.parse(text, mode="eval")

            def evaluate(node, depth=0):
                if depth > 10:
                    raise ValueError("Expression too complex")

                if isinstance(node, ast.Expression):
                    return evaluate(node.body, depth + 1)

                if isinstance(node, ast.Constant):
                    if type(node.value) not in (int, float):
                        raise ValueError("Invalid number")
                    return node.value

                if isinstance(node, ast.BinOp):
                    op = self.OPERATORS.get(type(node.op))
                    if op is None:
                        raise ValueError("Invalid operator")

                    left = evaluate(node.left, depth + 1)
                    right = evaluate(node.right, depth + 1)

                    value = op(left, right)

                    if abs(value) > 10**15:
                        raise ValueError("Result too large")

                    return value

                if isinstance(node, ast.UnaryOp):
                    op = self.OPERATORS.get(type(node.op))
                    if op is None:
                        raise ValueError("Invalid operator")

                    return op(evaluate(node.operand, depth + 1))

                raise ValueError("Invalid expression")

            answer = evaluate(tree)

            return f"Calculation result: {answer}"

        except ZeroDivisionError:
            return "Zero se divide nahi kar sakte."

        except Exception:
            return None
