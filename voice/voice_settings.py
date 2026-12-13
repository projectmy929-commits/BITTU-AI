
"""
BITTU AI - Voice Settings
Manages voice input and output preferences.
"""


class VoiceSettings:

    DEFAULT_SETTINGS = {
        "language": "hi-IN",
        "output_language": "hi",
        "voice_gender": "male",
        "speech_rate": 165,
        "volume": 1.0,
        "microphone_enabled": True,
        "wake_word_enabled": True,
        "wake_word": "hey bittu",
        "auto_speak": True,
        "noise_reduction": True,
    }

    def __init__(self):
        self.settings = self.DEFAULT_SETTINGS.copy()

    def get(self, key, default=None):
        return self.settings.get(key, default)

    def get_all(self):
        return self.settings.copy()

    def update(self, key, value):
        if key not in self.DEFAULT_SETTINGS:
            return False

        if key == "speech_rate":
            value = max(80, min(300, int(value)))

        elif key == "volume":
            value = max(0.0, min(1.0, float(value)))

        elif key in (
            "microphone_enabled",
            "wake_word_enabled",
            "auto_speak",
            "noise_reduction",
        ):
            if not isinstance(value, bool):
                return False

        elif key in ("language", "output_language", "wake_word"):
            if not isinstance(value, str) or not value.strip():
                return False
            value = value.strip()

        elif key == "voice_gender":
            if value not in ("male", "female", "neutral"):
                return False

        self.settings[key] = value
        return True

    def reset(self):
        self.settings = self.DEFAULT_SETTINGS.copy()
        return True

    def set_language(self, language):
        return self.update("language", language)

    def set_voice_gender(self, gender):
        return self.update("voice_gender", gender)

    def set_speech_rate(self, rate):
        return self.update("speech_rate", rate)

    def set_volume(self, volume):
        return self.update("volume", volume)

    def get_status(self):
        return {
            "language": self.settings["language"],
            "voice_gender": self.settings["voice_gender"],
            "microphone_enabled": self.settings["microphone_enabled"],
            "wake_word_enabled": self.settings["wake_word_enabled"],
            "auto_speak": self.settings["auto_speak"],
        }
