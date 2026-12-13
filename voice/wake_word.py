
"""
BITTU AI - Wake Word
Detects the configured activation phrase in recognized text.
"""

import logging
import threading
from typing import Callable, Optional


logger = logging.getLogger("BITTU.VOICE")


class WakeWord:
    def __init__(
        self,
        wake_words=None,
        callback: Optional[Callable] = None
    ):
        self.wake_words = wake_words or [
            "hey bittu",
            "hello bittu",
            "ए बित्तू",
            "हे बिट्टू",
            "बिट्टू"
        ]

        self.callback = callback
        self.enabled = True
        self.detected = False

        self._lock = threading.Lock()

    def normalize(self, text: str):
        """Normalize recognized text."""

        return " ".join(
            str(text).strip().lower().split()
        )

    def detect(self, text: str):
        """Check whether recognized text contains a wake word."""

        if not self.enabled or not text:
            return False

        normalized_text = self.normalize(text)

        with self._lock:
            for wake_word in self.wake_words:
                normalized_word = self.normalize(wake_word)

                if normalized_word and normalized_word in normalized_text:
                    self.detected = True

                    if self.callback:
                        try:
                            self.callback(normalized_text)
                        except Exception as exc:
                            logger.error(
                                "Wake callback failed: %s",
                                exc
                            )

                    return True

        return False

    def add_wake_word(self, word: str):
        """Add a custom activation phrase."""

        word = self.normalize(word)

        if not word:
            return False

        with self._lock:
            if word not in self.wake_words:
                self.wake_words.append(word)

        return True

    def remove_wake_word(self, word: str):
        """Remove an activation phrase."""

        word = self.normalize(word)

        with self._lock:
            self.wake_words = [
                item for item in self.wake_words
                if self.normalize(item) != word
            ]

        return True

    def set_callback(self, callback: Optional[Callable]):
        """Set the function called after detection."""

        if callback is not None and not callable(callback):
            return False

        self.callback = callback
        return True

    def enable(self):
        self.enabled = True
        return True

    def disable(self):
        self.enabled = False
        self.detected = False
        return True

    def reset(self):
        self.detected = False
        return True

    def get_status(self):
        return {
            "enabled": self.enabled,
            "detected": self.detected,
            "wake_words": self.wake_words.copy()
        }
