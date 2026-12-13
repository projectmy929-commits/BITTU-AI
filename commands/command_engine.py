
"""
BITTU AI - Desi Language Command Engine

Languages:
- Awadhi
- Hindi
- Hinglish
- English
"""

import logging
import re
from typing import Callable, Optional, Dict, Any


logger = logging.getLogger("BITTU.COMMANDS")


class CommandEngine:

    def __init__(self, ai_callback: Optional[Callable] = None):
        self.ai_callback = ai_callback
        self.handlers: Dict[str, Callable] = {}

        self.intents = {
            "greeting": [
                "का हो", "का हाल बा", "राम राम",
                "प्रणाम", "नमस्ते", "नमस्कार",
                "hello", "hi", "hey bittu"
            ],

            "time": [
                "समय बतावा", "टाइम बताओ",
                "कितने बजे", "अबै का टाइम है",
                "time kya hai"
            ],

            "date": [
                "आज कौन दिन है", "आज की तारीख",
                "आज का दिन बतावा", "date batao"
            ],

            "help": [
                "हमका समझावा", "मदद करौ",
                "जरा बतावा", "help karo",
                "समझ नहीं आवत"
            ],

            "open_app": [
                "ऐप खोलौ", "खोल दो",
                "फोनवा में खोलौ", "open app",
                "youtube खोलो", "whatsapp खोलो"
            ],

            "remember": [
                "याद रखिहा", "याद रखना",
                "इका याद रखौ", "remember this"
            ],

            "reminder": [
                "याद दिलावा", "याद दिलाना",
                "बाद मा बतइहा", "remind me"
            ],

            "stop": [
                "रुक जा", "बंद करौ",
                "चुप हो जा", "बस करौ",
                "stop", "cancel"
            ]
        }

    def normalize(self, text: str) -> str:
        """Normalize user language."""

        text = str(text).strip().lower()
        text = re.sub(r"\s+", " ", text)
        return text

    def register_handler(
        self,
        intent: str,
        handler: Callable
    ) -> bool:
        """Register an intent handler."""

        if not callable(handler):
            return False

        self.handlers[intent] = handler
        return True

    def identify_intent(self, text: str):
        """Identify a likely intent from common phrases."""

        text = self.normalize(text)

        for intent, phrases in self.intents.items():
            for phrase in phrases:
                if phrase in text:
                    return intent

        return None

    def execute(self, text: str) -> Dict[str, Any]:
        """Understand and route a user command."""

        if not isinstance(text, str) or not text.strip():
            return {
                "success": False,
                "handled": False,
                "message": "कुछ कहा नहीं गया।"
            }

        normalized = self.normalize(text)
        intent = self.identify_intent(normalized)

        if intent:
            handler = self.handlers.get(intent)

            if handler:
                try:
                    result = handler(normalized)

                    return {
                        "success": True,
                        "handled": True,
                        "intent": intent,
                        "result": result
                    }

                except Exception as exc:
                    logger.exception("Command handler failed.")

                    return {
                        "success": False,
                        "handled": True,
                        "intent": intent,
                        "error": str(exc)
                    }

            return {
                "success": True,
                "handled": True,
                "intent": intent,
                "message": "बात समझ में आ गई, लेकिन इसका handler अभी जुड़ा नहीं है।"
            }

        # Unknown language or complex request goes to AI.
        if self.ai_callback:
            try:
                result = self.ai_callback(normalized)

                return {
                    "success": True,
                    "handled": True,
                    "intent": "ai_fallback",
                    "result": result
                }

            except Exception as exc:
                logger.exception("AI fallback failed.")

                return {
                    "success": False,
                    "handled": False,
                    "error": str(exc)
                }

        return {
            "success": False,
            "handled": False,
            "intent": None,
            "message": "ई बात अभी समझ मा नाहीं आई।"
        }

    def get_supported_intents(self):
        return list(self.intents.keys())

    def get_registered_handlers(self):
        return list(self.handlers.keys())

    def set_ai_callback(self, callback):
        if callback is not None and not callable(callback):
            return False

        self.ai_callback = callback
        return True
