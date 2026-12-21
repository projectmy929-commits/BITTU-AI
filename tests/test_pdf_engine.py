import unittest

from backend.pdf_engine import PDFEngine, PDFExtractionError


class TestPDFEngine(unittest.TestCase):
    def test_rejects_empty_file(self):
        with self.assertRaisesRegex(PDFExtractionError, "empty"):
            PDFEngine().extract(b"")

    def test_rejects_non_pdf(self):
        with self.assertRaisesRegex(PDFExtractionError, "not a valid PDF"):
            PDFEngine().extract(b"not a pdf")

    def test_rejects_oversized_pdf(self):
        with self.assertRaisesRegex(PDFExtractionError, "8 MB"):
            PDFEngine().extract(b"%PDF-" + (b"x" * PDFEngine.MAX_BYTES))


if __name__ == "__main__":
    unittest.main()
