"""Unit tests for bounded PDF upload validation."""
import base64
import unittest

from fastapi import HTTPException

from backend.api_server import _validate_pdf_base64


class TestPdfUploadValidation(unittest.TestCase):
    def test_accepts_pdf_signature(self):
        payload = base64.b64encode(b"%PDF-1.7\nminimal test fixture").decode("ascii")
        self.assertTrue(_validate_pdf_base64(payload).startswith(b"%PDF-"))

    def test_rejects_invalid_base64(self):
        with self.assertRaises(HTTPException) as raised:
            _validate_pdf_base64("not-base64%%%")
        self.assertEqual(raised.exception.status_code, 400)

    def test_rejects_non_pdf_content(self):
        payload = base64.b64encode(b"not a pdf file").decode("ascii")
        with self.assertRaises(HTTPException) as raised:
            _validate_pdf_base64(payload)
        self.assertEqual(raised.exception.status_code, 415)

    def test_rejects_oversized_upload(self):
        payload = base64.b64encode(b"%PDF-" + b"x" * (5 * 1024 * 1024)).decode("ascii")
        with self.assertRaises(HTTPException) as raised:
            _validate_pdf_base64(payload)
        self.assertEqual(raised.exception.status_code, 413)


if __name__ == "__main__":
    unittest.main()
