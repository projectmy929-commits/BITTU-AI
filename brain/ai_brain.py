
"""
BITTU AI - Central AI Brain
Connects OfflineBrain, Memory and AIRouter.
"""

from typing import Optional, Dict, Any

from brain.memory import Memory
from brain.offline_brain import OfflineBrain
from brain.ai_router import AIRouter


class AIBrain:
    """Main intelligence controller for BITTU AI."""

    def __init__(
        self,
        memory: Optional[Memory] = None,
        offline_brain: Optional[OfflineBrain] = None,
        ai_router: Optional[AIRouter] = None,
        default_provider: str = "gemini",
        ai_mode: str = "hybrid",
    ):
        self.memory = memory or Memory()
        self.offline = offline_brain or OfflineBrain()
        self.router = ai_router or AIRouter(
            default_provider=default_provider
        )

        self.ai_mode = ai_mode.lower().strip()
        self.last_result: Dict[str, Any] = {}

        if self.ai_mode not in ("offline", "online", "hybrid"):
            raise ValueError("Invalid AI mode.")

    def set_mode(self, mode: str) -> bool:
        mode = mode.lower().strip()

        if mode not in ("offline", "online", "hybrid"):
            raise ValueError("Invalid AI mode.")

        self.ai_mode = mode
        return True

    def get_mode(self) -> str:
        return self.ai_mode

    def _build_prompt(self, message: str) -> str:
        history = self.memory.get_history(limit=10)
        facts = self.memory.get_facts()
        summary = self.memory.get_summary()

        context = []

        if summary:
            context.append(
                "Previous conversation summary:\n" + summary
            )

        if facts:
            fact_lines = [
                f"- {fact['category']}: "
                f"{fact['fact_key']} = {fact['fact_value']}"
                for fact in facts[-30:]
            ]
            context.append(
                "Remembered facts:\n" + "\n".join(fact_lines)
            )

        if history:
            history_lines = [
                f"{item['role']}: {item['content']}"
                for item in history
            ]
            context.append(
                "Recent conversation:\n" + "\n".join(history_lines)
            )

        context_text = "\n\n".join(context)

        return (
            "You are BITTU, a helpful personal AI assistant.\n"
            "Understand Hindi, Hinglish, English and Awadhi.\n"
            "Reply naturally in the language used by the user.\n"
            "Be clear, accurate and respectful.\n"
            "Do not invent facts or claim actions you did not perform.\n\n"
            f"{context_text}\n\n"
            f"User: {message}\n"
            "BITTU:"
        )

    def ask(
        self,
        message: str,
        provider: Optional[str] = None,
    ) -> str:
        if not isinstance(message, str) or not message.strip():
            raise ValueError("Message cannot be empty.")

        message = message.strip()

        # Save user message first.
        self.memory.save("user", message)

        # Offline-only mode.
        if self.ai_mode == "offline":
            answer = self.offline.respond(message)

            if answer is None:
                answer = (
                    "यह सवाल अभी मेरे offline knowledge में उपलब्ध नहीं है।"
                )

            self.memory.save("assistant", answer)

            self.last_result = {
                "success": True,
                "mode": "offline",
                "provider": None,
                "answer": answer,
            }

            return answer

        # Try offline quick response in hybrid mode.
        if self.ai_mode == "hybrid":
            offline_answer = self.offline.respond(message)

            if offline_answer is not None:
                self.memory.save("assistant", offline_answer)

                self.last_result = {
                    "success": True,
                    "mode": "offline",
                    "provider": None,
                    "answer": offline_answer,
                }

                return offline_answer

        # Online mode or hybrid fallback.
        prompt = self._build_prompt(message)

        result = self.router.generate_with_fallback(
            prompt,
            preferred_provider=provider,
        )

        if result["success"]:
            answer = result["answer"]

            self.memory.save("assistant", answer)

            self.last_result = {
                "success": True,
                "mode": "online",
                "provider": result["provider"],
                "answer": answer,
                "errors": result.get("errors", {}),
            }

            return answer

        # Online services unavailable.
        if self.ai_mode == "hybrid":
            answer = (
                "अभी online AI service उपलब्ध नहीं है। "
                "कृपया इंटरनेट या API configuration जाँचें।"
            )
        else:
            answer = (
                "Online AI से जवाब नहीं मिल पाया। "
                "कृपया API key और internet connection जाँचें।"
            )

        self.memory.save("assistant", answer)

        self.last_result = {
            "success": False,
            "mode": "online",
            "provider": None,
            "answer": answer,
            "errors": result.get("errors", {}),
        }

        return answer

    def get_status(self) -> Dict[str, Any]:
        return {
            "mode": self.ai_mode,
            "memory": self.memory.get_stats(),
            "providers": self.router.get_provider_status(),
            "last_result": self.last_result,
        }

    def get_history(self, limit: Optional[int] = None):
        return self.memory.get_history(limit=limit)

    def clear_conversation(self) -> bool:
        return self.memory.clear_conversation()

    def save_fact(
        self,
        category: str,
        key: str,
        value: str,
    ) -> bool:
        return self.memory.save_fact(category, key, value)
