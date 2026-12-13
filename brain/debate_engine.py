
"""
BITTU AI - Debate Engine
Compares multiple AI responses through structured review.

Note:
This is a heuristic review system, not a factual verification system.
"""

from typing import Any, Dict, List, Optional
from datetime import datetime
import re


class DebateEngine:
    """Organizes a structured debate between AI responses."""

    def __init__(self, comparator=None, merger=None):
        self.comparator = comparator
        self.merger = merger
        self.last_debate = None
        self.debate_history = []

    @staticmethod
    def _clean(text: Any) -> str:
        if text is None:
            return ""
        return re.sub(r"\s+", " ", str(text)).strip()

    def _normalize_responses(
        self,
        responses: Any
    ) -> List[Dict[str, str]]:
        normalized = []

        if isinstance(responses, dict):
            for provider, answer in responses.items():
                if isinstance(answer, dict):
                    answer = answer.get("answer", answer.get("text", ""))
                normalized.append({
                    "provider": str(provider),
                    "answer": self._clean(answer)
                })

        elif isinstance(responses, list):
            for index, item in enumerate(responses):
                if isinstance(item, dict):
                    provider = item.get(
                        "provider",
                        item.get("model", f"AI-{index + 1}")
                    )
                    answer = item.get(
                        "answer",
                        item.get("text", "")
                    )
                else:
                    provider = f"AI-{index + 1}"
                    answer = item

                normalized.append({
                    "provider": str(provider),
                    "answer": self._clean(answer)
                })

        return [
            item for item in normalized
            if item["answer"]
        ]

    def _compare(self, responses):
        if self.comparator is None:
            return {
                "available": False,
                "message": "Comparator not connected."
            }

        try:
            if hasattr(self.comparator, "compare"):
                return self.comparator.compare(responses)
            return {
                "available": False,
                "message": "Comparator has no compare() method."
            }
        except Exception as exc:
            return {
                "available": False,
                "error": str(exc)
            }

    def _merge(self, responses):
        if self.merger is None:
            return {
                "available": False,
                "message": "Merger not connected."
            }

        try:
            if hasattr(self.merger, "merge_comparison"):
                return self.merger.merge_comparison(responses)

            if hasattr(self.merger, "merge"):
                return self.merger.merge(responses)

            return {
                "available": False,
                "message": "Merger has no supported method."
            }
        except Exception as exc:
            return {
                "available": False,
                "error": str(exc)
            }

    @staticmethod
    def _find_differences(responses):
        """Find simple wording and position differences."""
        differences = []

        if len(responses) < 2:
            return differences

        for i in range(len(responses)):
            for j in range(i + 1, len(responses)):
                first = responses[i]
                second = responses[j]

                first_words = set(
                    re.findall(r"\b\w+\b", first["answer"].lower())
                )
                second_words = set(
                    re.findall(r"\b\w+\b", second["answer"].lower())
                )

                shared = first_words & second_words
                unique_first = first_words - second_words
                unique_second = second_words - first_words

                differences.append({
                    "between": [
                        first["provider"],
                        second["provider"]
                    ],
                    "shared_word_count": len(shared),
                    "unique_to_first": sorted(unique_first)[:20],
                    "unique_to_second": sorted(unique_second)[:20],
                    "note": (
                        "Lexical differences only; "
                        "not proof of factual disagreement."
                    )
                })

        return differences

    def run_debate(
        self,
        question: str,
        responses: Any
    ) -> Dict[str, Any]:
        """Review responses and produce a combined result."""

        question = self._clean(question)
        normalized = self._normalize_responses(responses)

        if not question:
            return {
                "success": False,
                "error": "Question cannot be empty."
            }

        if not normalized:
            return {
                "success": False,
                "error": "No valid AI responses provided."
            }

        comparison = self._compare(normalized)
        merged = self._merge(normalized)
        differences = self._find_differences(normalized)

        result = {
            "success": True,
            "question": question,
            "response_count": len(normalized),
            "responses": normalized,
            "comparison": comparison,
            "merged_result": merged,
            "differences": differences,
            "review_note": (
                "The debate engine organizes and compares responses. "
                "It does not independently verify factual accuracy."
            ),
            "created_at": datetime.now().isoformat()
        }

        self.last_debate = result
        self.debate_history.append(result)

        return result

    def get_last_debate(self) -> Optional[Dict[str, Any]]:
        return self.last_debate

    def get_history(self) -> List[Dict[str, Any]]:
        return list(self.debate_history)

    def clear_history(self) -> None:
        self.debate_history.clear()
        self.last_debate = None

    def get_stats(self) -> Dict[str, int]:
        return {
            "total_debates": len(self.debate_history),
            "last_response_count": (
                self.last_debate["response_count"]
                if self.last_debate else 0
            )
        }


if __name__ == "__main__":
    engine = DebateEngine()

    sample_responses = {
        "Gemini": "Python is a programming language.",
        "DeepSeek": "Python is a popular programming language.",
        "Grok": "Python is used for software development."
    }

    result = engine.run_debate(
        "What is Python?",
        sample_responses
    )

    print(result)
