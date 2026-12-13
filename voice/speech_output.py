
"""
BITTU AI - Speech Output
Converts text responses into spoken audio.
"""

import logging
import threading
from typing import Optional, Callable

try:
    import pyttsx3
except ImportError:
    pyttsx3 = None


logger = logging.getLogger("BITTU.VOICE")


class SpeechOutput:
    def __init__(
        self,
        rate: int = 165,
        volume: float = 1.0,
        language: str = "hi"
    ):
        self.rate = rate
        self.volume = max(0.0, min(1.0, volume))
        self.language = language

        self.engine = None
        self.android_tts_callback: Optional[Callable] = None

        self._lock = threading.Lock()
        self._speaking = False
        self._initialized = False

        self._initialize_engine()

    def _initialize_engine(self):
        """Initialize optional desktop TTS engine."""

        if pyttsx3 is None:
            logger.info("pyttsx3 is not installed.")
            return False

        try:
            self.engine = pyttsx3.init()
            self.engine.setProperty("rate", self.rate)
            self.engine.setProperty("volume", self.volume)
            self._initialized = True
            return True

        except Exception as exc:
            logger.error("TTS initialization failed: %s", exc)
            self.engine = None
            return False

    def set_android_tts(self, callback: Callable):
        """
        Connect Android's native TextToSpeech system.

        The Android application must provide this callback.
        """

        if not callable(callback):
            raise TypeError("TTS callback must be callable.")

        self.android_tts_callback = callback
        return True

    def is_available(self):
        """Check whether any TTS backend is connected."""

        return (
            self._initialized
            or self.android_tts_callback is not None
        )

    def speak(self, text: str):
        """Speak the supplied text."""

        if not isinstance(text, str) or not text.strip():
            return {
                "success": False,
                "error": "Text cannot be empty."
            }

        text = text.strip()

        try:
            with self._lock:
                if self.android_tts_callback is not None:
                    self.android_tts_callback(text)

                    return {
                        "success": True,
                        "backend": "android",
                        "text": text
                    }

                if self.engine is None:
                    return {
                        "success": False,
                        "error": "No TTS engine available."
                    }

                self._speaking = True
                self.engine.say(text)
                self.engine.runAndWait()
                self._speaking = False

                return {
                    "success": True,
                    "backend": "pyttsx3",
                    "text": text
                }

        except Exception as exc:
            self._speaking = False
            logger.error("Speech failed: %s", exc)

            return {
                "success": False,
                "error": str(exc)
            }

    def speak_async(self, text: str):
        """Speak without blocking the calling thread."""

        thread = threading.Thread(
            target=self.speak,
            args=(text,),
            daemon=True
        )
        thread.start()
        return thread

    def stop(self):
        """Stop current speech."""

        try:
            if self.engine is not None:
                self.engine.stop()

            self._speaking = False

            return True

        except Exception as exc:
            logger.error("Speech stop failed: %s", exc)
            return False

    def set_rate(self, rate: int):
        """Change speech speed."""

        self.rate = max(80, min(300, int(rate)))

        try:
            if self.engine is not None:
                self.engine.setProperty("rate", self.rate)

            return True

        except Exception:
            return False

    def set_volume(self, volume: float):
        """Change speech volume."""

        self.volume = max(0.0, min(1.0, float(volume)))

        try:
            if self.engine is not None:
                self.engine.setProperty("volume", self.volume)

            return True

        except Exception:
            return False

    def set_language(self, language: str):
        """Store the preferred language."""

        if not isinstance(language, str) or not language.strip():
            return False

        self.language = language.strip()
        return True

    def get_status(self):
        """Return current TTS configuration."""

        if self.android_tts_callback is not None:
            backend = "android"
        elif self._initialized:
            backend = "pyttsx3"
        else:
            backend = "unavailable"

        return {
            "available": self.is_available(),
            "backend": backend,
            "language": self.language,
            "rate": self.rate,
            "volume": self.volume,
            "speaking": self._speaking
        }
