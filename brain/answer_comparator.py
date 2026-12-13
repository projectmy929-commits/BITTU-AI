
"""
BITTU AI - Answer Comparator
Version: 1.0.0

Responsibilities:
- Compare multiple AI responses
- Evaluate answer quality
- Measure relevance to user question
- Check completeness and clarity
- Detect duplicate responses
- Rank AI responses
- Identify the strongest candidate
- Prepare results for Answer Merger

Note:
This is a heuristic comparator, not a factual
verification engine.
"""

import re
import logging
from typing import Dict, Any, List


logger = logging.getLogger("BITTU.AnswerComparator")


class AnswerComparator:
    """Compare and rank responses from multiple AI models."""

    def __init__(self):

        self.weights = {
            "relevance": 0.40,
            "completeness": 0.25,
            "clarity": 0.20,
            "structure": 0.15,
        }

        self.minimum_length = 15

        self.stop_words = {
            "the", "is", "are", "was", "were",
            "a", "an", "and", "or", "but",
            "to", "of", "in", "on", "for",
            "with", "by", "from", "at",
            "this", "that", "it", "as",
            "be", "been", "being", "have",
            "has", "had", "do", "does",
            "did", "will", "would", "can",
            "could", "should", "may", "might",
            "i", "you", "we", "they", "he",
            "she", "my", "your", "our",
            "hai", "hain", "ka", "ki", "ke",
            "ko", "se", "me", "mein", "aur",
            "ye", "yah", "woh", "kya",
            "kaise", "kar", "karo", "ek",
            "bhi", "toh", "hi", "par",
        }

        logger.info("Answer Comparator initialized.")

    # ----------------------------------
    # TEXT PROCESSING
    # ----------------------------------

    def _clean(self, text: str) -> str:

        return re.sub(
            r"\s+",
            " ",
            str(text)
        ).strip()

    def _tokens(self, text: str) -> set:

        words = re.findall(
            r"[a-zA-Z0-9\u0900-\u097F]+",
            text.lower()
        )

        return {
            word
            for word in words
            if word not in self.stop_words
            and len(word) > 1
        }

    # ----------------------------------
    # RELEVANCE
    # ----------------------------------

    def _relevance(
        self,
        question: str,
        answer: str
    ) -> float:

        if not question.strip():
            return 0.5

        question_words = self._tokens(question)
        answer_words = self._tokens(answer)

        if not question_words:
            return 0.5

        if not answer_words:
            return 0.0

        overlap = question_words.intersection(
            answer_words
        )

        score = len(overlap) / len(question_words)

        return min(1.0, score)

    # ----------------------------------
    # COMPLETENESS
    # ----------------------------------

    def _completeness(self, answer: str) -> float:

        words = answer.split()

        if not words:
            return 0.0

        word_count = len(words)

        if word_count < 5:
            return 0.25

        if word_count < 15:
            return 0.50

        if word_count < 35:
            return 0.75

        return 1.0

    # ----------------------------------
    # CLARITY
    # ----------------------------------

    def _clarity(self, answer: str) -> float:

        if not answer.strip():
            return 0.0

        words = answer.split()

        if len(words) < 5:
            return 0.4

        sentences = re.split(
            r"[.!?।]+",
            answer
        )

        sentences = [
            sentence.strip()
            for sentence in sentences
            if sentence.strip()
        ]

        average_sentence_length = (
            len(words) / max(1, len(sentences))
        )

        score = 1.0

        if average_sentence_length > 45:
            score -= 0.25

        if average_sentence_length > 70:
            score -= 0.20

        if len(set(words)) < len(words) * 0.45:
            score -= 0.20

        return max(0.0, min(1.0, score))

    # ----------------------------------
    # STRUCTURE
    # ----------------------------------

    def _structure(self, answer: str) -> float:

        if not answer.strip():
            return 0.0

        score = 0.40

        lines = answer.splitlines()

        if len(lines) > 1:
            score += 0.15

        if re.search(
            r"(^|\n)\s*(#{1,6}\s|\d+[.)]\s|[-*]\s)",
            answer
        ):
            score += 0.25

        if re.search(
            r"```|`[^`]+`",
            answer
        ):
            score += 0.10

        if len(answer.split()) >= 20:
            score += 0.10

        return min(1.0, score)

    # ----------------------------------
    # INDIVIDUAL ANSWER EVALUATION
    # ----------------------------------

    def evaluate(
        self,
        question: str,
        answer: str,
        provider: str = "unknown"
    ) -> Dict[str, Any]:

        answer = self._clean(answer)

        if not answer:

            return {
                "provider": provider,
                "answer": "",
                "score": 0.0,
                "quality": "invalid",
                "dimensions": {},
            }

        dimensions = {
            "relevance": self._relevance(
                question, answer
            ),
            "completeness": self._completeness(
                answer
            ),
            "clarity": self._clarity(
                answer
            ),
            "structure": self._structure(
                answer
            ),
        }

        total_score = sum(
            dimensions[key] * self.weights[key]
            for key in self.weights
        )

        if len(answer) < self.minimum_length:
            total_score *= 0.75

        score = round(
            max(0.0, min(100.0, total_score * 100)),
            2
        )

        if score >= 80:
            quality = "excellent"

        elif score >= 65:
            quality = "good"

        elif score >= 45:
            quality = "average"

        else:
            quality = "weak"

        return {
            "provider": provider,
            "answer": answer,
            "score": score,
            "quality": quality,
            "dimensions": {
                key: round(value * 100, 2)
                for key, value in dimensions.items()
            },
        }

    # ----------------------------------
    # DUPLICATE DETECTION
    # ----------------------------------

    def _similarity(
        self,
        answer1: str,
        answer2: str
    ) -> float:

        tokens1 = self._tokens(answer1)
        tokens2 = self._tokens(answer2)

        if not tokens1 or not tokens2:
            return 0.0

        intersection = len(tokens1 & tokens2)
        union = len(tokens1 | tokens2)

        return intersection / union if union else 0.0

    def detect_duplicates(
        self,
        responses: Dict[str, str],
        threshold: float = 0.85
    ) -> List[Dict[str, Any]]:

        names = list(responses.keys())

        duplicates = []

        for index, first in enumerate(names):

            for second in names[index + 1:]:

                similarity = self._similarity(
                    responses[first],
                    responses[second]
                )

                if similarity >= threshold:

                    duplicates.append({
                        "provider_1": first,
                        "provider_2": second,
                        "similarity": round(
                            similarity * 100, 2
                        ),
                    })

        return duplicates

    # ----------------------------------
    # MULTIPLE ANSWER COMPARISON
    # ----------------------------------

    def compare(
        self,
        question: str,
        responses: Dict[str, str]
    ) -> Dict[str, Any]:

        if not isinstance(responses, dict):

            raise TypeError(
                "Responses must be a dictionary."
            )

        evaluated = []

        for provider, answer in responses.items():

            if not isinstance(answer, str):
                continue

            result = self.evaluate(
                question=question,
                answer=answer,
                provider=provider
            )

            evaluated.append(result)

        if not evaluated:

            return {
                "success": False,
                "winner": None,
                "ranking": [],
                "duplicates": [],
                "error": "No valid answers to compare.",
            }

        ranking = sorted(
            evaluated,
            key=lambda item: item["score"],
            reverse=True
        )

        winner = ranking[0]

        duplicates = self.detect_duplicates(
            {
                item["provider"]: item["answer"]
                for item in ranking
            }
        )

        return {
            "success": True,
            "winner": {
                "provider": winner["provider"],
                "answer": winner["answer"],
                "score": winner["score"],
            },
            "ranking": ranking,
            "duplicates": duplicates,
            "comparison_method": "heuristic",
            "warning": (
                "A higher score does not guarantee "
                "factual correctness."
            ),
        }

    # ----------------------------------
    # CONFIGURATION
    # ----------------------------------

    def update_weights(self, **kwargs):

        allowed = set(self.weights)

        if not set(kwargs).issubset(allowed):
            raise ValueError("Invalid comparison weight.")

        updated = self.weights.copy()
        updated.update(kwargs)

        if any(
            not isinstance(value, (int, float))
            or isinstance(value, bool)
            or value < 0
            for value in updated.values()
        ):
            raise ValueError(
                "Weights must be non-negative numbers."
            )

        total = sum(updated.values())

        if total <= 0:
            raise ValueError(
                "At least one weight must be positive."
            )

        self.weights = {
            key: value / total
            for key, value in updated.items()
        }

        return self.weights.copy()


# --------------------------------------
# STANDALONE TEST
# --------------------------------------

if __name__ == "__main__":

    logging.basicConfig(level=logging.INFO)

    comparator = AnswerComparator()

    question = "What is artificial intelligence?"

    responses = {
        "gemini": (
            "Artificial intelligence is a branch "
            "of computer science that enables machines "
            "to perform tasks requiring human intelligence."
        ),

        "openai": (
            "AI allows computers to perform intelligent "
            "tasks such as learning, reasoning and problem solving."
        ),

        "deepseek": (
            "Artificial intelligence refers to computer "
            "systems designed to perform intelligent tasks."
        ),
    }

    result = comparator.compare(
        question,
        responses
    )

    print("\n===== BITTU ANSWER COMPARATOR =====")

    print("\nWinner:")
    print(result["winner"])

    print("\nRanking:")

    for item in result["ranking"]:

        print(
            item["provider"],
            "->",
            item["score"],
            item["quality"]
        )

    print("\nDuplicates:")
    print(result["duplicates"])
