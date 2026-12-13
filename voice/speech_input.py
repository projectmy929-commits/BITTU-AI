
"""
BITTU AI - Speech Input
Converts microphone speech into text.
"""

import logging
import threading
from typing import Optional

try:
    import speech_recognition as sr
except ImportError:
    sr = None


logger = logging.getLogger("BITTU.VOICE")


class SpeechInput:
    """Handle speech recognition and microphone input."""

    def __init__(
        self,
        language: str = "hi-IN",
        timeout: int = 5,
        phrase_time_limit: int = 15,
    ):
        self.language = language
        self.timeout = timeout
        self.phrase_time_limit = phrase_time_limit

        self.recognizer = None
        self.microphone = None
        self._stop_event = threading.Event()

        if sr is not None:
            self.recognizer = sr.Recognizer()
            self.recognizer.dynamic_energy_threshold = True

    def is_available(self) -> bool:
        """Check whether speech recognition is installed."""
        return sr is not None

    def get_microphone_list(self):
        """Return available microphone names."""
        if sr is None:
            return []

        try:
            return sr.Microphone.list_microphone_names()
        except Exception as exc:
            logger.error("Microphone detection failed: %s", exc)
            return []

    def listen(
        self,
        language: Optional[str] = None,
    ) -> dict:
        """Listen once and convert speech to text."""

        if sr is None:
            return {
                "success": False,
                "text": "",
                "error": "SpeechRecognition package is not installed."
            }

        try:
            with sr.Microphone() as source:
                self.recognizer.adjust_for_ambient_noise(
                    source,
                    duration=0.5
                )

                audio = self.recognizer.listen(
                    source,
                    timeout=self.timeout,
                    phrase_time_limit=self.phrase_time_limit
                )

            text = self.recognizer.recognize_google(
                audio,
                language=language or self.language
            )

            return {
                "success": True,
                "text": text.strip(),
                "language": language or self.language,
                "error": None
            }

        except sr.WaitTimeoutError:
            return {
                "success": False,
                "text": "",
                "error": "Listening timed out."
            }

        except sr.UnknownValueError:
            return {
                "success": False,
                "text": "",
                "error": "Speech could not be understood."
            }

        except sr.RequestError:
            return {
                "success": False,
                "text": "",
                "error": "Speech recognition service unavailable."
            }

        except Exception as exc:
            logger.exception("Speech input failed")
            return {
                "success": False,
                "text": "",
                "error": str(exc)
            }

    def listen_hindi(self) -> dict:
        return self.listen("hi-IN")

    def listen_english(self) -> dict:
        return self.listen("en-IN")

    def set_language(self, language: str) -> None:
        if not language:
            raise ValueError("Language cannot be empty.")

        self.language = language

    def stop(self) -> None:
        """Set stop signal for future continuous-listening support."""
        self._stop_event.set()

    def reset(self) -> None:
        self._stop_event.clear()
