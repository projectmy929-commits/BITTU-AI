"""Bounded in-memory extraction for BITTU's private Knowledge Vault.

Original binary uploads are never persisted. Only extracted text chunks and safe
metadata are stored. Unsupported binary formats are rejected explicitly.
"""
from __future__ import annotations

import csv
import io
import os
import zipfile
from pathlib import PurePath
from typing import Any

MAX_FILE_BYTES = 10 * 1024 * 1024
MAX_EXTRACTED_CHARS = 120_000
MAX_PDF_PAGES = 100
MAX_ZIP_ENTRIES = 2_000
MAX_ZIP_UNCOMPRESSED = 80 * 1024 * 1024
MAX_ZIP_RATIO = 100

SUPPORTED_EXTENSIONS = {".pdf", ".docx", ".xlsx", ".pptx", ".txt", ".md", ".csv"}


class DocumentIngestionError(ValueError):
    pass


def _check_size(data: bytes) -> None:
    if not data:
        raise DocumentIngestionError("The selected file is empty.")
    if len(data) > MAX_FILE_BYTES:
        raise DocumentIngestionError("Files must be 10 MB or smaller.")


def _check_office_archive(data: bytes, required_member: str) -> zipfile.ZipFile:
    if not zipfile.is_zipfile(io.BytesIO(data)):
        raise DocumentIngestionError("The Office document is not a valid ZIP-based file.")
    archive = zipfile.ZipFile(io.BytesIO(data))
    infos = archive.infolist()
    if len(infos) > MAX_ZIP_ENTRIES:
        archive.close()
        raise DocumentIngestionError("The Office document contains too many internal files.")
    total_size = sum(info.file_size for info in infos)
    compressed_size = max(1, sum(info.compress_size for info in infos))
    if total_size > MAX_ZIP_UNCOMPRESSED or total_size / compressed_size > MAX_ZIP_RATIO:
        archive.close()
        raise DocumentIngestionError("The Office document is too large after decompression.")
    if required_member not in archive.namelist():
        archive.close()
        raise DocumentIngestionError("The file extension does not match its document contents.")
    return archive


def _clean(text: str) -> str:
    text = (text or "").replace("\x00", " ")
    lines = [line.rstrip() for line in text.splitlines()]
    return "\n".join(lines).strip()[:MAX_EXTRACTED_CHARS]


def extract_document(filename: str, data: bytes) -> tuple[str, dict[str, Any]]:
    _check_size(data)
    extension = PurePath(filename or "").suffix.lower()
    if extension not in SUPPORTED_EXTENSIONS:
        raise DocumentIngestionError(
            "Supported formats: PDF, DOCX, XLSX, PPTX, TXT, MD and CSV. "
            "Images, audio, video and legacy DOC files are not supported in Knowledge Vault yet."
        )

    metadata: dict[str, Any] = {
        "file_name": os.path.basename(filename or "upload"),
        "file_extension": extension.lstrip("."),
        "file_size_bytes": len(data),
        "binary_stored": False,
    }

    if extension == ".pdf":
        if not data.startswith(b"%PDF-"):
            raise DocumentIngestionError("The selected file is not a valid PDF.")
        from pypdf import PdfReader
        reader = PdfReader(io.BytesIO(data), strict=False)
        if reader.is_encrypted:
            raise DocumentIngestionError("Password-protected PDFs are not supported.")
        pages = len(reader.pages)
        if pages < 1 or pages > MAX_PDF_PAGES:
            raise DocumentIngestionError("PDFs must contain between 1 and 100 pages.")
        parts = []
        for index, page in enumerate(reader.pages):
            page_text = (page.extract_text() or "").strip()
            if page_text:
                parts.append(f"[Page {index + 1}]\n{page_text}")
        metadata["page_count"] = pages
        metadata["format"] = "pdf"
        cleaned = _clean("\n\n".join(parts))
        if not cleaned:
            raise DocumentIngestionError(
                "No selectable text was found. Scanned PDFs need OCR before import."
            )
        return cleaned, metadata

    if extension == ".docx":
        archive = _check_office_archive(data, "word/document.xml")
        archive.close()
        from docx import Document
        document = Document(io.BytesIO(data))
        parts = [paragraph.text for paragraph in document.paragraphs if paragraph.text.strip()]
        for table_index, table in enumerate(document.tables, start=1):
            parts.append(f"[Table {table_index}]")
            for row in table.rows:
                parts.append(" | ".join(cell.text.strip() for cell in row.cells))
        metadata["format"] = "docx"
        metadata["table_count"] = len(document.tables)
        return _clean("\n".join(parts)), metadata

    if extension == ".xlsx":
        archive = _check_office_archive(data, "xl/workbook.xml")
        archive.close()
        from openpyxl import load_workbook
        workbook = load_workbook(io.BytesIO(data), read_only=True, data_only=True)
        parts = []
        row_count = 0
        sheets = workbook.worksheets[:20]
        for sheet in sheets:
            parts.append(f"[Sheet: {sheet.title}]")
            for row in sheet.iter_rows(max_row=5000, max_col=50, values_only=True):
                values = [str(value).strip() for value in row if value is not None and str(value).strip()]
                if values:
                    parts.append(" | ".join(values))
                row_count += 1
                if row_count >= 10000:
                    break
            if row_count >= 10000:
                break
        metadata["format"] = "xlsx"
        metadata["sheet_count"] = len(sheets)
        metadata["rows_read"] = row_count
        workbook.close()
        return _clean("\n".join(parts)), metadata

    if extension == ".pptx":
        archive = _check_office_archive(data, "ppt/presentation.xml")
        archive.close()
        from pptx import Presentation
        presentation = Presentation(io.BytesIO(data))
        parts = []
        for index, slide in enumerate(presentation.slides, start=1):
            if index > 100:
                break
            parts.append(f"[Slide {index}]")
            for shape in slide.shapes:
                if getattr(shape, "has_text_frame", False):
                    value = shape.text.strip()
                    if value:
                        parts.append(value)
                if getattr(shape, "has_table", False):
                    for row in shape.table.rows:
                        parts.append(" | ".join(cell.text.strip() for cell in row.cells))
        metadata["format"] = "pptx"
        metadata["slide_count"] = len(presentation.slides)
        return _clean("\n".join(parts)), metadata

    try:
        text = data.decode("utf-8-sig")
    except UnicodeDecodeError as exc:
        raise DocumentIngestionError("This text file must use UTF-8 encoding.") from exc
    if extension == ".csv":
        rows = csv.reader(io.StringIO(text))
        text = "\n".join(" | ".join(cell.strip() for cell in row) for row in rows)
    metadata["format"] = extension.lstrip(".")
    cleaned = _clean(text)
    if not cleaned:
        raise DocumentIngestionError("No readable text was found in this file.")
    return cleaned, metadata
