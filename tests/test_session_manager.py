import unittest

from backend.session_manager import SessionManager


class TestSessionManager(unittest.TestCase):
    def setUp(self):
        self.manager = SessionManager()

    def test_create_session_with_stable_id(self):
        session_id = self.manager.create_session(session_id="bittu-android-session")
        self.assertEqual(session_id, "bittu-android-session")
        self.assertIsNotNone(self.manager.get_session(session_id))

    def test_stable_session_id_reuses_existing_session(self):
        first = self.manager.create_session(session_id="same-session")
        self.manager.add_message(first, "user", "hello")
        second = self.manager.create_session(session_id="same-session")
        self.assertEqual(first, second)
        self.assertEqual(len(self.manager.get_history(second)), 1)

    def test_messages_are_saved_for_stable_session(self):
        session_id = self.manager.create_session(session_id="android-session")
        self.assertTrue(self.manager.add_message(session_id, "user", "Namaste"))
        self.assertTrue(self.manager.add_message(session_id, "assistant", "Pranam"))
        history = self.manager.get_history(session_id)
        self.assertEqual([item["content"] for item in history], ["Namaste", "Pranam"])

    def test_default_session_id_remains_generated(self):
        session_id = self.manager.create_session()
        self.assertTrue(session_id)
        self.assertIsNotNone(self.manager.get_session(session_id))


if __name__ == "__main__":
    unittest.main(verbosity=2)
