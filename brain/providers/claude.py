
"""
BITTU AI - Claude Provider
Connects BITTU AI with the Anthropic Claude API.
"""

from typing import Optional
import os


class ClaudeProvider:
    """Anthropic Claude API provider."""

    def __init__(
        self,
        api_key: Optional[str] = None,
        model: Optional[str] = None
    ):
        self.api_key = api_key or os.getenv("ANTHROPIC_API_KEY")
        self.model = model or os.getenv("CLAUDE_MODEL") or "claude-sonnet-4-20250514"
        self.client = None
        self.available = False
        self.last_error = None

        self._initialize()

    def _initialize(self):
        if not self.api_key:
            self.last_error = "ANTHROPIC_API_KEY is not configured."
            return

        try:
            from anthropic import Anthropic

            self.client = Anthropic(api_key=self.api_key)
            self.available = True
            self.last_error = None

        except ImportError:
            self.last_error = (
                "Anthropic SDK is missing. Install the anthropic package."
            )

        except Exception as exc:
            self.last_error = str(exc)

    def generate(self, prompt: str) -> str:
        """Generate a response using Claude."""

        if not self.available or self.client is None:
            raise RuntimeError(
                self.last_error or "Claude is unavailable."
            )

        if not isinstance(prompt, str) or not prompt.strip():
            raise ValueError("Prompt cannot be empty.")

        try:
            response = self.client.messages.create(
                model=self.model,
                max_tokens=2048,
                messages=[
                    {
                        "role": "user",
                        "content": prompt
                    }
                ]
            )

            answer_parts = []

            for block in response.content:
                if getattr(block, "type", None) == "text":
                    answer_parts.append(block.text)

            answer = "\n".join(answer_parts).strip()

            if not answer:
                raise RuntimeError(
                    "Claude returned an empty response."
                )

            return answer

        except Exception as exc:
            self.last_error = str(exc)
            raise RuntimeError(
                f"Claude request failed: {exc}"
            ) from exc

    def get_status(self) -> dict:
        return {
            "provider": "Claude",
            "model": self.model,
            "available": self.available,
            "error": self.last_error
        }
