import unittest
import xml.etree.ElementTree as ET
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"
ANDROID_MANIFEST = ROOT / "android/app/src/main/AndroidManifest.xml"
VOICE_XML = ROOT / "android/app/src/main/res/xml/bittu_voice_interaction_service.xml"
VOICE_XML_V31 = ROOT / "android/app/src/main/res/xml-v31/bittu_voice_interaction_service.xml"
RECOGNITION_XML = ROOT / "android/app/src/main/res/xml/bittu_recognition_service.xml"


class BittuDefaultAssistantManifestTests(unittest.TestCase):
    def setUp(self):
        self.manifest = ET.parse(ANDROID_MANIFEST).getroot()
        self.application = self.manifest.find("application")
        self.services = {
            service.get(ANDROID_NS + "name"): service
            for service in self.application.findall("service")
        }

    def test_voice_interaction_and_session_services_are_registered(self):
        voice = self.services[".BittuVoiceInteractionService"]
        session = self.services[".BittuVoiceInteractionSessionService"]

        self.assertEqual(
            voice.get(ANDROID_NS + "permission"),
            "android.permission.BIND_VOICE_INTERACTION",
        )
        self.assertEqual(voice.get(ANDROID_NS + "exported"), "true")
        self.assertEqual(
            session.get(ANDROID_NS + "permission"),
            "android.permission.BIND_VOICE_INTERACTION",
        )

        metadata = voice.find("meta-data")
        self.assertEqual(
            metadata.get(ANDROID_NS + "name"), "android.voice_interaction"
        )
        self.assertEqual(
            metadata.get(ANDROID_NS + "resource"),
            "@xml/bittu_voice_interaction_service",
        )

    def test_recognition_service_is_registered_and_protected(self):
        recognizer = self.services[".BittuRecognitionService"]
        self.assertEqual(
            recognizer.get(ANDROID_NS + "permission"),
            "android.permission.BIND_RECOGNITION_SERVICE",
        )
        actions = {
            action.get(ANDROID_NS + "name")
            for action in recognizer.findall("intent-filter/action")
        }
        self.assertIn("android.speech.RecognitionService", actions)
        categories = {
            category.get(ANDROID_NS + "name")
            for category in recognizer.findall("intent-filter/category")
        }
        self.assertIn("android.intent.category.DEFAULT", categories)

        metadata = recognizer.find("meta-data")
        self.assertEqual(metadata.get(ANDROID_NS + "name"), "android.speech")
        self.assertEqual(
            metadata.get(ANDROID_NS + "resource"), "@xml/bittu_recognition_service"
        )
        self.assertEqual(ET.parse(RECOGNITION_XML).getroot().tag, "recognition-service")

    def test_voice_interaction_metadata_has_both_required_service_links(self):
        for path in (VOICE_XML, VOICE_XML_V31):
            root = ET.parse(path).getroot()
            self.assertEqual(root.tag, "voice-interaction-service")
            self.assertEqual(
                root.get(ANDROID_NS + "sessionService"),
                "com.bittu.ai.BittuVoiceInteractionSessionService",
            )
            self.assertEqual(
                root.get(ANDROID_NS + "recognitionService"),
                "com.bittu.ai.BittuRecognitionService",
            )

    def test_only_android_12_plus_advertises_assist_support(self):
        legacy = ET.parse(VOICE_XML).getroot()
        modern = ET.parse(VOICE_XML_V31).getroot()
        self.assertEqual(legacy.get(ANDROID_NS + "supportsAssist"), "false")
        self.assertEqual(modern.get(ANDROID_NS + "supportsAssist"), "true")

    def test_speech_recognition_service_is_visible_to_package_queries(self):
        queries = self.manifest.find("queries")
        actions = {
            action.get(ANDROID_NS + "name")
            for action in queries.findall("intent/action")
        }
        self.assertIn("android.speech.RecognitionService", actions)


if __name__ == "__main__":
    unittest.main()
