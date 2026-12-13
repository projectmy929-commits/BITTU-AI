
"""
BITTU AI - Voice Module Tests
Tests speech input, speech output, voice settings and wake word.
"""

import unittest
from unittest.mock import Mock

from voice.speech_input import SpeechInput
from voice.speech_output import SpeechOutput
from voice.voice_settings import VoiceSettings
from voice.wake_word import WakeWord


class TestSpeechInput(unittest.TestCase):

    def setUp(self):
        self.voice = SpeechInput()

    def test_default_language(self):
        self.assertEqual(self.voice.language, "hi-IN")

    def test_set_language(self):
        self.voice.set_language("en-IN")
        self.assertEqual(self.voice.language, "en-IN")

    def test_empty_language_rejected(self):
        with self.assertRaises(ValueError):
            self.voice.set_language("")

    def test_microphone_list_type(self):
        result = self.voice.get_microphone_list()
        self.assertIsInstance(result, list)

    def test_missing_recognition_package(self):
        original = self.voice.recognizer
        try:
            self.voice.recognizer = None
            if not self.voice.is_available():
                result = self.voice.listen()
                self.assertFalse(result["success"])
        finally:
            self.voice.recognizer = original


class TestSpeechOutput(unittest.TestCase):

    def setUp(self):
        self.voice = SpeechOutput()

    def test_default_settings(self):
        self.assertEqual(self.voice.rate, 165)
        self.assertEqual(self.voice.language, "hi")

    def test_empty_text_rejected(self):
        result = self.voice.speak("")
        self.assertFalse(result["success"])

    def test_android_callback(self):
        callback = Mock()
        self.voice.set_android_tts(callback)

        result = self.voice.speak("Namaste Bittu")

        self.assertTrue(result["success"])
        self.assertEqual(result["backend"], "android")
        callback.assert_called_once_with("Namaste Bittu")

    def test_invalid_callback(self):
        with self.assertRaises(TypeError):
            self.voice.set_android_tts("invalid")

    def test_rate_limits(self):
        self.voice.set_rate(500)
        self.assertEqual(self.voice.rate, 300)

        self.voice.set_rate(20)
        self.assertEqual(self.voice.rate, 80)

    def test_volume_limits(self):
        self.voice.set_volume(2)
        self.assertEqual(self.voice.volume, 1.0)

        self.voice.set_volume(-1)
        self.assertEqual(self.voice.volume, 0.0)


class TestVoiceSettings(unittest.TestCase):

    def setUp(self):
        self.settings = VoiceSettings()

    def test_default_settings(self):
        self.assertEqual(
            self.settings.get("language"),
            "hi-IN"
        )

    def test_update_language(self):
        self.assertTrue(
            self.settings.set_language("en-IN")
        )
        self.assertEqual(
            self.settings.get("language"),
            "en-IN"
        )

    def test_invalid_setting(self):
        self.assertFalse(
            self.settings.update("unknown_setting", True)
        )

    def test_speech_rate_limits(self):
        self.settings.set_speech_rate(500)
        self.assertEqual(
            self.settings.get("speech_rate"),
            300
        )

    def test_volume_limits(self):
        self.settings.set_volume(2)
        self.assertEqual(
            self.settings.get("volume"),
            1.0
        )

    def test_reset(self):
        self.settings.set_language("en-IN")
        self.settings.reset()

        self.assertEqual(
            self.settings.get("language"),
            "hi-IN"
        )


class TestWakeWord(unittest.TestCase):

    def setUp(self):
        self.wake = WakeWord()

    def test_default_wake_word(self):
        self.assertTrue(
            self.wake.detect("Hey Bittu")
        )

    def test_hindi_wake_word(self):
        self.assertTrue(
            self.wake.detect("हे बिट्टू")
        )

    def test_wake_word_inside_sentence(self):
        self.assertTrue(
            self.wake.detect("Hello Bittu meri baat suno")
        )

    def test_unrelated_text(self):
        self.assertFalse(
            self.wake.detect("Hello everyone")
        )

    def test_disabled_wake_word(self):
        self.wake.disable()

        self.assertFalse(
            self.wake.detect("Hey Bittu")
        )

    def test_custom_wake_word(self):
        self.wake.add_wake_word("hello assistant")

        self.assertTrue(
            self.wake.detect("hello assistant")
        )

    def test_remove_wake_word(self):
        self.wake.remove_wake_word("bittu")

        self.assertFalse(
            self.wake.detect("bittu")
        )

    def test_callback(self):
        callback = Mock()
        self.wake.set_callback(callback)

        self.wake.detect("Hey Bittu")

        callback.assert_called_once()


if __name__ == "__main__":
    unittest.main()
