
"""
BITTU AI - Command Module Tests
Tests command engine, phone control, app manager,
reminders and web search.
"""

import os
import tempfile
import unittest
from datetime import datetime, timedelta
from unittest.mock import Mock

from commands.command_engine import CommandEngine
from commands.phone_control import PhoneControl
from commands.app_manager import AppManager
from commands.reminders import ReminderManager
from commands.web_search import WebSearch


class TestCommandEngine(unittest.TestCase):

    def setUp(self):
        self.engine = CommandEngine()

    def test_normalize(self):
        self.assertEqual(
            self.engine.normalize("  HELLO   BITTU "),
            "hello bittu"
        )

    def test_greeting_intent(self):
        self.assertEqual(
            self.engine.identify_intent("नमस्ते"),
            "greeting"
        )

    def test_open_app_intent(self):
        self.assertEqual(
            self.engine.identify_intent("youtube खोलो"),
            "open_app"
        )

    def test_empty_command(self):
        result = self.engine.execute("")
        self.assertFalse(result["success"])

    def test_unknown_command(self):
        result = self.engine.execute("unknown random command")
        self.assertFalse(result["handled"])

    def test_registered_handler(self):
        callback = Mock(return_value="OK")
        self.engine.register_handler("greeting", callback)

        result = self.engine.execute("नमस्ते")

        self.assertTrue(result["success"])
        callback.assert_called_once()

    def test_ai_fallback(self):
        callback = Mock(return_value="AI response")
        self.engine.set_ai_callback(callback)

        result = self.engine.execute("Explain quantum computing")

        self.assertEqual(result["intent"], "ai_fallback")
        self.assertEqual(result["result"], "AI response")


class TestAppManager(unittest.TestCase):

    def setUp(self):
        self.manager = AppManager()

    def test_identify_apps(self):
        self.assertEqual(
            self.manager.identify_app("YouTube"),
            "youtube"
        )

        self.assertEqual(
            self.manager.identify_app("व्हाट्सएप"),
            "whatsapp"
        )

    def test_unknown_app(self):
        result = self.manager.open_app("unknown_app")
        self.assertFalse(result["success"])

    def test_bridge_missing(self):
        result = self.manager.open_app("youtube")
        self.assertFalse(result["success"])

    def test_native_bridge(self):
        bridge = Mock(return_value={"success": True})
        self.manager.set_native_bridge(bridge)

        result = self.manager.open_app("youtube")

        self.assertTrue(result["success"])
        bridge.assert_called_once_with(
            "open_app",
            app_name="youtube"
        )

    def test_bridge_error(self):
        def broken_bridge(action, **kwargs):
            raise RuntimeError("Bridge error")

        self.manager.set_native_bridge(broken_bridge)

        result = self.manager.open_app("chrome")

        self.assertFalse(result["success"])
        self.assertIn("error", result)

    def test_invalid_bridge(self):
        self.assertFalse(
            self.manager.set_native_bridge("invalid")
        )


class TestPhoneControl(unittest.TestCase):

    def setUp(self):
        self.phone = PhoneControl()

    def test_device_info(self):
        result = self.phone.get_device_info()

        self.assertIn("platform", result)
        self.assertIn("machine", result)

    def test_bridge_missing(self):
        result = self.phone.open_app("com.example.app")
        self.assertFalse(result["success"])

    def test_native_bridge(self):
        bridge = Mock(return_value={"success": True})
        self.phone.set_native_bridge(bridge)

        result = self.phone.open_app("com.example.app")

        self.assertTrue(result["success"])
        bridge.assert_called_once_with(
            "open_app",
            package_name="com.example.app"
        )

    def test_invalid_package(self):
        result = self.phone.open_app("")
        self.assertFalse(result["success"])

    def test_volume_limits(self):
        bridge = Mock(return_value={"success": True})
        self.phone.set_native_bridge(bridge)

        self.phone.set_volume(150)

        bridge.assert_called_once_with(
            "set_volume",
            level=100
        )

    def test_invalid_volume(self):
        result = self.phone.set_volume("invalid")
        self.assertFalse(result["success"])

    def test_torch_validation(self):
        result = self.phone.set_torch("yes")
        self.assertFalse(result["success"])

    def test_torch_bridge(self):
        bridge = Mock(return_value={"success": True})
        self.phone.set_native_bridge(bridge)

        result = self.phone.set_torch(True)

        self.assertTrue(result["success"])


class TestReminderManager(unittest.TestCase):

    def setUp(self):
        self.temp_dir = tempfile.TemporaryDirectory()
        path = os.path.join(
            self.temp_dir.name,
            "reminders.json"
        )
        self.manager = ReminderManager(path)

    def tearDown(self):
        self.temp_dir.cleanup()

    def test_add_reminder(self):
        future = (
            datetime.now() + timedelta(minutes=10)
        ).isoformat()

        result = self.manager.add_reminder(
            "Study",
            future
        )

        self.assertTrue(result["success"])

    def test_empty_message(self):
        future = (
            datetime.now() + timedelta(minutes=10)
        ).isoformat()

        result = self.manager.add_reminder("", future)
        self.assertFalse(result["success"])

    def test_invalid_time(self):
        result = self.manager.add_reminder(
            "Study",
            "invalid-time"
        )
        self.assertFalse(result["success"])

    def test_past_time(self):
        past = (
            datetime.now() - timedelta(minutes=10)
        ).isoformat()

        result = self.manager.add_reminder("Study", past)
        self.assertFalse(result["success"])

    def test_add_after(self):
        result = self.manager.add_after("Study", 10)
        self.assertTrue(result["success"])

    def test_invalid_minutes(self):
        result = self.manager.add_after("Study", -5)
        self.assertFalse(result["success"])

    def test_complete_and_delete(self):
        result = self.manager.add_after("Study", 10)
        reminder_id = result["reminder"]["id"]

        self.assertTrue(
            self.manager.complete_reminder(reminder_id)
        )

        self.assertTrue(
            self.manager.delete_reminder(reminder_id)
        )

    def test_persistence(self):
        self.manager.add_after("Persistent task", 10)

        new_manager = ReminderManager(
            self.manager.storage_path
        )

        self.assertEqual(
            len(new_manager.get_reminders()),
            1
        )

    def test_status(self):
        self.manager.add_after("Study", 10)

        status = self.manager.get_status()

        self.assertEqual(status["total"], 1)
        self.assertEqual(status["pending"], 1)


class TestWebSearch(unittest.TestCase):

    def setUp(self):
        self.search = WebSearch(api_key=None)

    def test_empty_query(self):
        result = self.search.search("")
        self.assertFalse(result["success"])

    def test_missing_api_key(self):
        self.search.api_key = None

        result = self.search.search("BITTU AI")

        self.assertFalse(result["success"])
        self.assertEqual(result["provider"], "none")

    def test_status(self):
        status = self.search.get_status()

        self.assertIn("configured", status)
        self.assertFalse(status["configured"])

    def test_format_failed_result(self):
        result = self.search.format_results({
            "success": False,
            "error": "Search failed"
        })

        self.assertEqual(result, "Search failed")


if __name__ == "__main__":
    unittest.main()
