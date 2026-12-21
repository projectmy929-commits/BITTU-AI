import base64
import unittest
from unittest.mock import MagicMock, patch

from backend.vision_engine import VisionEngine


class TestVisionEngine(unittest.TestCase):
    def test_rejects_invalid_base64(self):
        with self.assertRaisesRegex(ValueError, "base64"):
            VisionEngine.decode_image("not-base64!!")

    def test_rejects_mime_mismatch(self):
        wrong = base64.b64encode(b"not an image").decode("ascii")
        with self.assertRaisesRegex(ValueError, "do not match"):
            VisionEngine.decode_image("data:image/png;base64," + wrong)

    def test_rejects_unsupported_mime(self):
        with self.assertRaisesRegex(ValueError, "Only JPEG"):
            VisionEngine.decode_image("data:image/gif;base64," + base64.b64encode(b"GIF89a").decode("ascii"))

    def test_valid_png_is_accepted(self):
        tiny_png = base64.b64encode(b"\x89PNG\r\n\x1a\n" + b"fake").decode("ascii")
        mime, encoded = VisionEngine.decode_image("data:image/png;base64," + tiny_png)
        self.assertEqual(mime, "image/png")
        self.assertEqual(base64.b64decode(encoded)[:8], b"\x89PNG\r\n\x1a\n")

    def test_requires_cloudflare_credentials(self):
        with self.assertRaisesRegex(RuntimeError, "not configured"):
            VisionEngine(account_id="", api_token="").analyze("AA==")


if __name__ == "__main__":
    unittest.main()
