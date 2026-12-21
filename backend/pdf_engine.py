"""Safe, bounded PDF text extraction for BITTU AI."""

from __future__ import annotations

from io import BytesIO
from typing import Any


class PDFExtractionError(ValueError):
    """Raised when a PDF cannot be safely processed."""


class PDFEngine:
    MAX_BYTES = 8 * 1024 * 1024
    MAX_PAGES = 100
    MAX_TEXT_CHARS = 100_000

    def extract(self, file_bytes: bytes) -> dict[str, Any]:
        if not isinstance(file_bytes, bytes) or not file_bytes:
            raise PDFExtractionError("PDF file is empty.")
        if len(file_bytes) > self.MAX_BYTES:
            raise PDFExtractionError("PDF exceeds the 8 MB free-processing limit.")
        if not file_bytes.startswith(b"%PDF-"):
            raise PDFExtractionError("The uploaded file is not a valid PDF.")

        try:
            from pypdf import PdfReader
            reader = PdfReader(BytesIO(file_bytes), strict=False)
            if reader.is_encrypted:
                raise PDFExtractionError("Password-protected PDFs are not supported.")
            page_count = len(reader.pages)
            if page_count < 1:
                raise PDFExtractionError("The PDF has no pages.")
            if page_count > self.MAX_PAGES:
                raise PDFExtractionError("PDF exceeds the 100-page processing limit.")

            page_text = []
            extracted_chars = 0
            for page_number, page in enumerate(reader.pages, start=1):
                text = page.extract_text() or ""
                remaining = self.MAX_TEXT_CHARS - extracted_chars
                text = text[:max(0, remaining)]
                extracted_chars += len(text)
                page_text.append({"page": page_number, "text": text})
                if extracted_chars >= self.MAX_TEXT_CHARS:
                    break

            full_text = "\n\n".join(
                f"[Page {item['page']}]\n{item['text']}" for item in page_text
            ).strip()
            return {
                "success": True,
                "page_count": page_count,
                "pages_extracted": len(page_text),
                "text": full_text,
                "truncated": extracted_chars >= self.MAX_TEXT_CHARS,
                "ocr_used": False,
            }
        except PDFExtractionError:
            raise
        except Exception as exc:
            raise PDFExtractionError("PDF could not be read or is damaged.") from exc
