
"""
BITTU AI - Answer Merger
Version: 1.0.0

Responsibilities:
- Merge responses from multiple AI providers
- Remove repeated information
- Combine complementary explanations
- Identify conflicting claims
- Preserve provider attribution
- Generate organized final answers
- Prepare output for debate and verification engines

Important:
Conflicting claims are flagged, not silently resolved.
"""

import re
import logging
from typing import Dict, List, Any, Optional


logger = logging.getLogger("BITTU.AnswerMerger")


class AnswerMerger:

    def __init__(self):

        self.similarity_threshold = 0.80

        self.max_answers = 20

        self.settings = {
            "remove_duplicates": True,
            "preserve_attribution": True,
            "preserve_conflicts": True,
            "organize_output": True,
            "minimum_answer_length": 5,
        }

        logger.info("BITTU Answer Merger initialized.")

    # ----------------------------------
    # TEXT PROCESSING
    # ----------------------------------

    def clean_text(self, text: str) -> str:

        text = str(text).strip()

        text = re.sub(
            r"\n{3,}",
            "\n\n",
            text
        )

        text = re.sub(
            r"[ \t]+",
            " ",
            text
        )

        return text

    def tokenize(self, text: str) -> set:

        words = re.findall(
            r"[a-zA-Z0-9\u0900-\u097F]+",
            text.lower()
        )

        return set(words)

    def similarity(
        self,
        text1: str,
        text2: str
    ) -> float:

        words1 = self.tokenize(text1)
        words2 = self.tokenize(text2)

        if not words1 or not words2:
            return 0.0

        intersection = len(words1 & words2)
        union = len(words1 | words2)

        return intersection / union

    # ----------------------------------
    # INPUT VALIDATION
    # ----------------------------------

    def validate_responses(
        self,
        responses: Dict[str, str]
    ) -> Dict[str, str]:

        if not isinstance(responses, dict):

            raise TypeError(
                "Responses must be a dictionary."
            )

        valid = {}

        for provider, answer in list(
            responses.items()
        )[:self.max_answers]:

            if not isinstance(answer, str):
                continue

            answer = self.clean_text(answer)

            if len(answer) < self.settings[
                "minimum_answer_length"
            ]:
                continue

            valid[str(provider)] = answer

        return valid

    # ----------------------------------
    # SPLIT ANSWERS INTO SECTIONS
    # ----------------------------------

    def split_sections(
        self,
        answer: str
    ) -> List[str]:

        sections = re.split(
            r"\n\s*\n",
            answer
        )

        result = []

        for section in sections:

            section = section.strip()

            if section:
                result.append(section)

        return result

    # ----------------------------------
    # DUPLICATE REMOVAL
    # ----------------------------------

    def remove_duplicates(
        self,
        sections: List[str]
    ) -> List[str]:

        unique = []

        for section in sections:

            duplicate = False

            if self.settings["remove_duplicates"]:

                for existing in unique:

                    score = self.similarity(
                        section,
                        existing
                    )

                    if score >= self.similarity_threshold:

                        duplicate = True
                        break

            if not duplicate:
                unique.append(section)

        return unique

    # ----------------------------------
    # CONFLICT DETECTION
    # ----------------------------------

    def detect_conflicts(
        self,
        responses: Dict[str, str]
    ) -> List[Dict[str, Any]]:
        """
        Detect possible disagreements.

        This is a basic lexical heuristic.
        It cannot reliably determine factual contradictions.
        """

        conflicts = []

        providers = list(responses.keys())

        negation_words = {
            "not", "never", "no", "false",
            "cannot", "can't", "isn't",
            "doesn't", "won't", "without",
            "nahi", "nahin", "mat",
            "नहीं", "नही",
        }

        for index, first in enumerate(providers):

            for second in providers[index + 1:]:

                text1 = responses[first]
                text2 = responses[second]

                words1 = self.tokenize(text1)
                words2 = self.tokenize(text2)

                common = words1 & words2

                if len(common) < 3:
                    continue

                negative1 = bool(
                    common & negation_words
                )

                negative2 = bool(
                    common & negation_words
                )

                if negative1 != negative2:

                    conflicts.append({
                        "provider_1": first,
                        "provider_2": second,
                        "type": "possible_negation_difference",
                        "note": (
                            "Possible disagreement detected. "
                            "Manual verification is required."
                        ),
                    })

        return conflicts

    # ----------------------------------
    # PROVIDER ATTRIBUTION
    # ----------------------------------

    def build_attribution(
        self,
        responses: Dict[str, str]
    ) -> List[Dict[str, Any]]:

        attribution = []

        for provider, answer in responses.items():

            attribution.append({
                "provider": provider,
                "answer_length": len(answer),
                "word_count": len(answer.split()),
            })

        return attribution

    # ----------------------------------
    # MERGE ANSWERS
    # ----------------------------------

    def merge(
        self,
        responses: Dict[str, str],
        question: Optional[str] = None
    ) -> Dict[str, Any]:

        valid = self.validate_responses(
            responses
        )

        if not valid:

            return {
                "success": False,
                "answer": None,
                "sources": [],
                "conflicts": [],
                "error": "No valid responses available.",
            }

        all_sections = []

        for provider, answer in valid.items():

            sections = self.split_sections(answer)

            for section in sections:

                all_sections.append({
                    "provider": provider,
                    "text": section,
                })

        # Remove repeated sections
        unique_sections = []

        for item in all_sections:

            duplicate = False

            if self.settings["remove_duplicates"]:

                for existing in unique_sections:

                    score = self.similarity(
                        item["text"],
                        existing["text"]
                    )

                    if score >= self.similarity_threshold:

                        duplicate = True
                        break

            if not duplicate:
                unique_sections.append(item)

        # Preserve source information
        merged_parts = []

        for item in unique_sections:

            if self.settings["preserve_attribution"]:

                merged_parts.append(
                    item["text"]
                )

            else:

                merged_parts.append(
                    item["text"]
                )

        # Detect possible conflicts
        conflicts = []

        if self.settings["preserve_conflicts"]:

            conflicts = self.detect_conflicts(
                valid
            )

        # Organize final output
        if self.settings["organize_output"]:

            final_answer = "\n\n".join(
                merged_parts
            )

        else:

            final_answer = " ".join(
                merged_parts
            )

        return {
            "success": True,
            "question": question,
            "answer": final_answer,
            "total_providers": len(valid),
            "total_sections": len(all_sections),
            "unique_sections": len(unique_sections),
            "removed_sections": (
                len(all_sections) - len(unique_sections)
            ),
            "conflicts": conflicts,
            "sources": self.build_attribution(valid),
            "verification_required": bool(conflicts),
            "method": "heuristic_merge",
        }

    # ----------------------------------
    # MERGE COMPARATOR RESULTS
    # ----------------------------------

    def merge_comparison(
        self,
        comparison: Dict[str, Any],
        question: Optional[str] = None
    ) -> Dict[str, Any]:

        if not isinstance(comparison, dict):

            raise TypeError(
                "Comparison must be a dictionary."
            )

        ranking = comparison.get("ranking", [])

        responses = {}

        for item in ranking:

            if not isinstance(item, dict):
                continue

            provider = item.get("provider")
            answer = item.get("answer")

            if provider and isinstance(answer, str):

                responses[provider] = answer

        if not responses:

            winner = comparison.get("winner")

            if isinstance(winner, dict):

                provider = winner.get(
                    "provider",
                    "unknown"
                )

                answer = winner.get("answer")

                if isinstance(answer, str):

                    responses[provider] = answer

        return self.merge(
            responses,
            question=question
        )

    # ----------------------------------
    # SETTINGS
    # ----------------------------------

    def update_settings(self, **kwargs):

        allowed = set(self.settings)

        for key, value in kwargs.items():

            if key not in allowed:
                continue

            if key == "similarity_threshold":
                continue

            if not isinstance(value, bool):
                continue

            self.settings[key] = value

        return self.settings.copy()

    def set_similarity_threshold(
        self,
        threshold: float
    ) -> bool:

        if not isinstance(threshold, (int, float)):
            return False

        if not 0 <= threshold <= 1:
            return False

        self.similarity_threshold = float(
            threshold
        )

        return True

    def get_status(self):

        return {
            "name": "BITTU Answer Merger",
            "version": "1.0.0",
            "similarity_threshold": (
                self.similarity_threshold
            ),
            "settings": self.settings.copy(),
            "maximum_answers": self.max_answers,
        }


# --------------------------------------
# STANDALONE TEST
# --------------------------------------

if __name__ == "__main__":

    logging.basicConfig(
        level=logging.INFO
    )

    merger = AnswerMerger()

    question = "What is artificial intelligence?"

    responses = {

        "gemini": (
            "Artificial intelligence enables "
            "machines to perform intelligent tasks.\n\n"
            "AI is used in education, healthcare and automation."
        ),

        "openai": (
            "Artificial intelligence enables machines "
            "to perform intelligent tasks.\n\n"
            "AI can help automate repetitive work."
        ),

        "deepseek": (
            "AI systems perform tasks that normally "
            "require human intelligence.\n\n"
            "AI is used in healthcare and education."
        ),
    }

    result = merger.merge(
        responses,
        question
    )

    print("\n===== BITTU ANSWER MERGER =====")

    print("\nFinal Answer:")
    print(result.get("answer"))

    print("\nStatistics:")
    print("Providers:", result.get("total_providers"))
    print("Original sections:", result.get("total_sections"))
    print("Unique sections:", result.get("unique_sections"))

    print("\nPossible Conflicts:")
    print(result.get("conflicts"))

    print("\nStatus:")
    print(merger.get_status())
