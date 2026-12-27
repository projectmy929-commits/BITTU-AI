"""Bounded in-memory extraction for BITTU's private Knowledge Vault.

Original binary uploads are never persisted. Only extracted text chunks and safe
metadata are stored. Unsupported binary formats are rejected explicitly.
"""
from __future__ import annotations

import csv
import io
import os
import posixpath
import zipfile
import xml.etree.ElementTree as ET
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
        parts = []
        presentation_ns = "{http://schemas.openxmlformats.org/presentationml/2006/main}"
        drawing_ns = "{http://schemas.openxmlformats.org/drawingml/2006/main}"
        relationship_ns = "{http://schemas.openxmlformats.org/officeDocument/2006/relationships}"
        package_relationship_ns = "{http://schemas.openxmlformats.org/package/2006/relationships}"
        try:
            names = set(archive.namelist())
            if "ppt/_rels/presentation.xml.rels" not in names:
                raise DocumentIngestionError("The PowerPoint relationship file is missing.")
            presentation_xml = archive.read("ppt/presentation.xml")
            relationships_xml = archive.read("ppt/_rels/presentation.xml.rels")
            if b"<!DOCTYPE" in presentation_xml.upper() or b"<!ENTITY" in presentation_xml.upper():
                raise DocumentIngestionError("PowerPoint XML declarations are not supported.")
            if b"<!DOCTYPE" in relationships_xml.upper() or b"<!ENTITY" in relationships_xml.upper():
                raise DocumentIngestionError("PowerPoint XML declarations are not supported.")
            presentation = ET.fromstring(presentation_xml)
            relationships = ET.fromstring(relationships_xml)
            targets = {
                relationship.attrib.get("Id", ""): relationship.attrib.get("Target", "")
                for relationship in relationships.findall(f"{package_relationship_ns}Relationship")
                if relationship.attrib.get("TargetMode") != "External"
            }
            slide_ids = presentation.findall(f".//{presentation_ns}sldId")
            if not slide_ids:
                raise DocumentIngestionError("The PowerPoint presentation contains no slides.")
            slide_paths = []
            for slide_id in slide_ids:
                rel_id = slide_id.attrib.get(f"{relationship_ns}id", "")
                target = targets.get(rel_id, "")
                if not target:
                    continue
                slide_path = (
                    target.lstrip("/")
                    if target.startswith("/")
                    else posixpath.normpath(posixpath.join("ppt", target))
                )
                if (
                    not slide_path.startswith("ppt/slides/")
                    or slide_path not in names
                ):
                    raise DocumentIngestionError("The PowerPoint slide reference is invalid.")
                slide_paths.append(slide_path)

            for index, slide_path in enumerate(slide_paths[:100], start=1):
                slide_xml = archive.read(slide_path)
                if b"<!DOCTYPE" in slide_xml.upper() or b"<!ENTITY" in slide_xml.upper():
                    raise DocumentIngestionError("PowerPoint XML declarations are not supported.")
                slide = ET.fromstring(slide_xml)
                shape_tree = slide.find(f".//{presentation_ns}spTree")
                if shape_tree is None:
                    continue
                parts.append(f"[Slide {index}]")
                for shape in shape_tree.iter():
                    if shape.tag == f"{presentation_ns}sp":
                        text_body = shape.find(f"{presentation_ns}txBody")
                        if text_body is None:
                            continue
                        for paragraph in text_body.findall(f"{drawing_ns}p"):
                            value = "".join(
                                node.text or ""
                                for node in paragraph.findall(f".//{drawing_ns}t")
                            ).strip()
                            if value:
                                parts.append(value)
                    elif shape.tag == f"{presentation_ns}graphicFrame":
                        table = shape.find(f".//{drawing_ns}tbl")
                        if table is None:
                            continue
                        for row in table.findall(f"{drawing_ns}tr"):
                            cells = []
                            for cell in row.findall(f"{drawing_ns}tc"):
                                cell_text = " ".join(
                                    "".join(node.text or "" for node in paragraph.findall(f".//{drawing_ns}t"))
                                    for paragraph in cell.findall(f"{drawing_ns}p")
                                ).strip()
                                cells.append(cell_text)
                            parts.append(" | ".join(cells))
        except (KeyError, ET.ParseError, zipfile.BadZipFile) as exc:
            raise DocumentIngestionError("The PowerPoint document is malformed.") from exc
        finally:
            archive.close()
        metadata["format"] = "pptx"
        metadata["slide_count"] = len(slide_ids) if "slide_ids" in locals() else 0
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
