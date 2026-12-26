"""Safe in-memory document extraction and multilingual embeddings for BITTU."""

from __future__ import annotations

import csv
import html
import io
import json
import logging
import math
import os
import re
import time
import zipfile
from pathlib import PurePath
from typing import Any

import requests

logger = logging.getLogger("BITTU.KNOWLEDGE")

MAX_UPLOAD_BYTES = 10 * 1024 * 1024
MAX_EXTRACTED_CHARS = 150_000
VECTOR_DIMENSIONS = 1536
DEFAULT_EMBEDDING_MODEL = "nvidia/nemotron-3.5-embed-8b:free"

SUPPORTED_FORMATS = {
    ".pdf": "pdf",
    ".docx": "docx",
    ".pptx": "pptx",
    ".xlsx": "xlsx",
    ".csv": "csv",
    ".tsv": "tsv",
    ".txt": "text",
    ".md": "text",
    ".log": "text",
    ".html": "text",
    ".htm": "text",
    ".rtf": "text",
    ".json": "text",
    ".xml": "text",
    ".yaml": "text",
    ".yml": "text",
}


class DocumentProcessingError(ValueError):
    """An expected, user-correctable document validation or extraction error."""

    def __init__(self, detail: str, status_code: int = 422):
        super().__init__(detail)
        self.detail = detail
        self.status_code = status_code


def _safe_zip_package(content: bytes, required_member: str) -> None:
    """Reject malformed or oversized Office containers before a parser opens them."""
    try:
        with zipfile.ZipFile(io.BytesIO(content)) as archive:
            members = archive.infolist()
            if len(members) > 3000:
                raise DocumentProcessingError("This Office file contains too many archive entries.")
            total_uncompressed = sum(item.file_size for item in members)
            if total_uncompressed > 60 * 1024 * 1024:
                raise DocumentProcessingError("This Office file expands beyond the safe processing limit.")
            if any(item.flag_bits & 0x1 for item in members):
                raise DocumentProcessingError("Encrypted Office files are not supported.")
            if required_member not in archive.namelist():
                raise DocumentProcessingError("The file content does not match its extension.", 415)
    except zipfile.BadZipFile as exc:
        raise DocumentProcessingError("The selected Office file is damaged or not a valid Office document.", 415) from exc


def _clean_text(value: str, limit: int = MAX_EXTRACTED_CHARS) -> str:
    text = (value or "").replace("\x00", " ")
    text = re.sub(r"[ \t]+", " ", text)
    text = re.sub(r"\n[ \t]+", "\n", text)
    text = re.sub(r"\n{3,}", "\n\n", text)
    return text.strip()[:limit]


def _extract_pdf(content: bytes) -> tuple[str, dict[str, Any]]:
    from pypdf import PdfReader

    try:
        reader = PdfReader(io.BytesIO(content), strict=False)
        if reader.is_encrypted:
            raise DocumentProcessingError("Password-protected PDFs are not supported.")
        total_pages = len(reader.pages)
        if total_pages < 1:
            raise DocumentProcessingError("This PDF has no readable pages.")
        if total_pages > 60:
            raise DocumentProcessingError("PDFs are limited to 60 pages per knowledge upload.", 413)
        parts = []
        chars_left = MAX_EXTRACTED_CHARS
        for page_number, page in enumerate(reader.pages, start=1):
            if chars_left <= 0:
                break
            page_text = (page.extract_text() or "").strip()
            if page_text:
                chunk = f"[Page {page_number}]\n{page_text[:chars_left]}"
                parts.append(chunk)
                chars_left -= len(chunk)
        extracted = _clean_text("\n\n".join(parts))
        if not extracted:
            raise DocumentProcessingError(
                "This PDF has no selectable text. Use BhashaX OCR first, then add the extracted text to Knowledge Vault."
            )
        return extracted, {"page_count": total_pages, "pages_processed": total_pages, "ocr_performed": False}
    except DocumentProcessingError:
        raise
    except Exception as exc:
        logger.info("knowledge_pdf_extract_failed type=%s", type(exc).__name__)
        raise DocumentProcessingError("BITTU could not extract text from this PDF.") from exc


def _extract_docx(content: bytes) -> tuple[str, dict[str, Any]]:
    _safe_zip_package(content, "word/document.xml")
    from docx import Document

    document = Document(io.BytesIO(content))
    parts = [paragraph.text for paragraph in document.paragraphs if paragraph.text.strip()]
    for table in document.tables:
        for row in table.rows:
            values = [cell.text.strip() for cell in row.cells]
            if any(values):
                parts.append(" | ".join(values))
    return _clean_text("\n".join(parts)), {"paragraph_count": len(document.paragraphs), "table_count": len(document.tables)}


def _extract_pptx(content: bytes) -> tuple[str, dict[str, Any]]:
    _safe_zip_package(content, "ppt/presentation.xml")
    from pptx import Presentation

    presentation = Presentation(io.BytesIO(content))
    if len(presentation.slides) > 300:
        raise DocumentProcessingError("PowerPoint files are limited to 300 slides.", 413)
    parts = []
    for slide_number, slide in enumerate(presentation.slides, start=1):
        slide_parts = []
        for shape in slide.shapes:
            if getattr(shape, "has_text_frame", False):
                value = shape.text.strip()
                if value:
                    slide_parts.append(value)
            if getattr(shape, "has_table", False):
                for row in shape.table.rows:
                    values = [cell.text.strip() for cell in row.cells]
                    if any(values):
                        slide_parts.append(" | ".join(values))
        if slide_parts:
            parts.append(f"[Slide {slide_number}]\n" + "\n".join(slide_parts))
    return _clean_text("\n\n".join(parts)), {"slide_count": len(presentation.slides)}


def _extract_xlsx(content: bytes) -> tuple[str, dict[str, Any]]:
    _safe_zip_package(content, "xl/workbook.xml")
    from openpyxl import load_workbook

    workbook = load_workbook(io.BytesIO(content), read_only=True, data_only=True)
    parts = []
    processed_cells = 0
    try:
        if len(workbook.sheetnames) > 50:
            raise DocumentProcessingError("Excel files are limited to 50 sheets.", 413)
        for sheet in workbook.worksheets:
            rows = []
            for row in sheet.iter_rows(values_only=True):
                cells = [str(value).strip() for value in row if value is not None and str(value).strip()]
                processed_cells += len(cells)
                if cells:
                    rows.append(" | ".join(cells))
                if processed_cells >= 20_000:
                    break
            if rows:
                parts.append(f"[Sheet: {sheet.title}]\n" + "\n".join(rows))
            if processed_cells >= 20_000:
                break
    finally:
        workbook.close()
    return _clean_text("\n\n".join(parts)), {
        "sheet_count": len(workbook.sheetnames),
        "cells_processed": processed_cells,
    }


def _extract_csv(content: bytes, delimiter: str) -> tuple[str, dict[str, Any]]:
    try:
        decoded = content.decode("utf-8-sig")
    except UnicodeDecodeError:
        decoded = content.decode("cp1252", errors="replace")
    rows = []
    cell_count = 0
    try:
        for row in csv.reader(io.StringIO(decoded), delimiter=delimiter):
            clean = [str(cell).strip() for cell in row]
            if any(clean):
                rows.append(" | ".join(clean))
                cell_count += len(clean)
            if len(rows) >= 10_000 or cell_count >= 30_000:
                break
    except csv.Error as exc:
        raise DocumentProcessingError("BITTU could not read this spreadsheet text.") from exc
    return _clean_text("\n".join(rows)), {"rows_processed": len(rows), "cells_processed": cell_count}


def _extract_text_file(content: bytes, extension: str) -> tuple[str, dict[str, Any]]:
    try:
        decoded = content.decode("utf-8-sig")
    except UnicodeDecodeError:
        decoded = content.decode("cp1252", errors="replace")
    if extension in {".html", ".htm"}:
        decoded = re.sub(r"(?is)<(script|style).*?>.*?</\1>", " ", decoded)
        decoded = re.sub(r"(?s)<[^>]+>", " ", decoded)
        decoded = html.unescape(decoded)
    elif extension == ".rtf":
        decoded = re.sub(r"\\'[0-9a-fA-F]{2}", " ", decoded)
        decoded = re.sub(r"\\[a-zA-Z]+-?\d* ?", " ", decoded)
        decoded = re.sub(r"[{}]", " ", decoded)
    elif extension == ".json":
        try:
            decoded = json.dumps(json.loads(decoded), ensure_ascii=False, indent=2)
        except json.JSONDecodeError as exc:
            raise DocumentProcessingError("This JSON file is not valid.") from exc
    return _clean_text(decoded), {"format": extension.lstrip(".")}


def extract_document(filename: str, content: bytes) -> tuple[str, str, dict[str, Any]]:
    """Extract supported file formats in memory; raw uploads are never written to disk."""
    safe_name = PurePath((filename or "").replace("\\", "/")).name[:255]
    extension = PurePath(safe_name).suffix.lower()
    source_type = SUPPORTED_FORMATS.get(extension)
    if not safe_name or not source_type:
        supported = ", ".join(sorted(SUPPORTED_FORMATS))
        raise DocumentProcessingError(
            f"Unsupported file type. Supported formats: {supported}. Legacy .doc/.xls and audio/video files are not supported.",
            415,
        )
    if not isinstance(content, bytes) or not content:
        raise DocumentProcessingError("The selected file is empty.", 400)
    if len(content) > MAX_UPLOAD_BYTES:
        raise DocumentProcessingError("Knowledge uploads are limited to 10 MB.", 413)

    if extension == ".pdf":
        if not content.startswith(b"%PDF-"):
            raise DocumentProcessingError("The file content is not a valid PDF.", 415)
        extracted, metadata = _extract_pdf(content)
    elif extension == ".docx":
        extracted, metadata = _extract_docx(content)
    elif extension == ".pptx":
        extracted, metadata = _extract_pptx(content)
    elif extension == ".xlsx":
        extracted, metadata = _extract_xlsx(content)
    elif extension == ".csv":
        extracted, metadata = _extract_csv(content, ",")
    elif extension == ".tsv":
        extracted, metadata = _extract_csv(content, "\t")
    else:
        extracted, metadata = _extract_text_file(content, extension)

    extracted = _clean_text(extracted)
    if len(extracted) < 20:
        raise DocumentProcessingError("No useful selectable text was found in this file.")
    metadata.update({
        "filename": safe_name,
        "file_size_bytes": len(content),
        "extracted_characters": len(extracted),
        "stored_original_file": False,
    })
    return extracted, source_type, metadata


class EmbeddingService:
    """OpenRouter-compatible multilingual text embeddings with a free default model."""

    def __init__(
        self,
        api_key: str | None = None,
        model: str | None = None,
        dimensions: int = VECTOR_DIMENSIONS,
        timeout: float = 12.0,
    ):
        self.api_key = api_key or os.getenv("OPENROUTER_API_KEY", "")
        self.model = model or os.getenv("BITTU_EMBEDDING_MODEL", DEFAULT_EMBEDDING_MODEL)
        self.dimensions = VECTOR_DIMENSIONS
        self.timeout = max(5.0, min(float(timeout), 15.0))

    @property
    def configured(self) -> bool:
        return bool(self.api_key and self.model)

    @staticmethod
    def _normalize(values: list[Any], dimensions: int) -> list[float]:
        if len(values) < dimensions:
            raise ValueError("Embedding response has fewer dimensions than the BITTU index.")
        vector = [float(value) for value in values[:dimensions]]
        if any(not math.isfinite(value) for value in vector):
            raise ValueError("Embedding response contains non-finite values.")
        norm = math.sqrt(sum(value * value for value in vector))
        if norm <= 0:
            raise ValueError("Embedding response is a zero vector.")
        return [value / norm for value in vector]

    def embed_texts(self, texts: list[str]) -> list[list[float]] | None:
        clean = [str(text or "").strip()[:12_000] for text in texts]
        if not clean or any(not item for item in clean) or not self.configured:
            return None
        all_vectors: list[list[float]] = []
        try:
            for offset in range(0, len(clean), 16):
                batch = clean[offset:offset + 16]
                response = requests.post(
                    "https://openrouter.ai/api/v1/embeddings",
                    headers={
                        "Authorization": "Bearer " + self.api_key,
                        "Content-Type": "application/json",
                        "Accept": "application/json",
                    },
                    json={
                        "model": self.model,
                        "input": batch,
                        "encoding_format": "float",
                    },
                    timeout=(3.0, self.timeout),
                )
                response.raise_for_status()
                payload = response.json()
                rows = payload.get("data") if isinstance(payload, dict) else None
                if not isinstance(rows, list) or len(rows) != len(batch):
                    raise ValueError("Embedding provider returned an incomplete batch.")
                rows = sorted(rows, key=lambda row: int(row.get("index", 0)))
                for row in rows:
                    vector = row.get("embedding")
                    if not isinstance(vector, list):
                        raise ValueError("Embedding provider returned an invalid vector.")
                    all_vectors.append(self._normalize(vector, self.dimensions))
            return all_vectors if len(all_vectors) == len(clean) else None
        except Exception as exc:
            logger.warning("bittu_embedding_unavailable type=%s", type(exc).__name__)
            return None
