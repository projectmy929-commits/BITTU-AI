"""Tests for bounded Knowledge Vault document extraction."""
import io
import unittest
import zipfile
import xml.etree.ElementTree as ET

from backend.document_ingestion import (
    MAX_EXTRACTED_CHARS,
    DocumentIngestionError,
    extract_document,
)



def make_test_pptx() -> bytes:
    presentation_ns = "http://schemas.openxmlformats.org/presentationml/2006/main"
    drawing_ns = "http://schemas.openxmlformats.org/drawingml/2006/main"
    relationship_ns = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    package_relationship_ns = "http://schemas.openxmlformats.org/package/2006/relationships"
    p = lambda name: f"{{{presentation_ns}}}{name}"
    a = lambda name: f"{{{drawing_ns}}}{name}"
    r = lambda name: f"{{{relationship_ns}}}{name}"
    pr = lambda name: f"{{{package_relationship_ns}}}{name}"

    presentation = ET.Element(p("presentation"))
    slide_list = ET.SubElement(presentation, p("sldIdLst"))
    ET.SubElement(slide_list, p("sldId"), {"id": "256", r("id"): "rId1"})

    relationships = ET.Element(pr("Relationships"))
    ET.SubElement(
        relationships,
        pr("Relationship"),
        {
            "Id": "rId1",
            "Type": "http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide",
            "Target": "slides/slide1.xml",
        },
    )

    slide = ET.Element(p("sld"))
    common = ET.SubElement(slide, p("cSld"))
    shape_tree = ET.SubElement(common, p("spTree"))
    ET.SubElement(shape_tree, p("nvGrpSpPr"))
    ET.SubElement(shape_tree, p("grpSpPr"))

    text_shape = ET.SubElement(shape_tree, p("sp"))
    tx_body = ET.SubElement(text_shape, p("txBody"))
    ET.SubElement(tx_body, a("bodyPr"))
    ET.SubElement(tx_body, a("lstStyle"))
    paragraph = ET.SubElement(tx_body, a("p"))
    run = ET.SubElement(paragraph, a("r"))
    ET.SubElement(run, a("t")).text = "Workshop safety notes"

    table_shape = ET.SubElement(shape_tree, p("graphicFrame"))
    graphic = ET.SubElement(table_shape, a("graphic"))
    graphic_data = ET.SubElement(
        graphic,
        a("graphicData"),
        {"uri": "http://schemas.openxmlformats.org/drawingml/2006/table"},
    )
    table = ET.SubElement(graphic_data, a("tbl"))
    ET.SubElement(table, a("tblGrid"))
    row = ET.SubElement(table, a("tr"))
    for value in ("Hazard", "Control"):
        cell = ET.SubElement(row, a("tc"))
        cell_paragraph = ET.SubElement(cell, a("p"))
        cell_run = ET.SubElement(cell_paragraph, a("r"))
        ET.SubElement(cell_run, a("t")).text = value

    output = io.BytesIO()
    with zipfile.ZipFile(output, "w", compression=zipfile.ZIP_DEFLATED) as archive:
        archive.writestr("ppt/presentation.xml", ET.tostring(presentation))
        archive.writestr("ppt/_rels/presentation.xml.rels", ET.tostring(relationships))
        archive.writestr("ppt/slides/slide1.xml", ET.tostring(slide))
    return output.getvalue()


class TestDocumentIngestion(unittest.TestCase):
    def test_plain_text_is_extracted_without_storing_binary(self):
        text, metadata = extract_document("notes.txt", b"Pascal law\nPressure is force per unit area.")
        self.assertIn("Pascal law", text)
        self.assertFalse(metadata["binary_stored"])
        self.assertEqual(metadata["format"], "txt")

    def test_markdown_utf8_text_is_extracted(self):
        text, metadata = extract_document("notes.md", "नमस्ते BITTU\nMechanical notes".encode("utf-8"))
        self.assertIn("नमस्ते BITTU", text)
        self.assertEqual(metadata["format"], "md")

    def test_csv_rows_are_normalized_into_searchable_text(self):
        text, metadata = extract_document("table.csv", b"Name,Value\nPressure,Force/Area\n")
        self.assertIn("Pressure | Force/Area", text)
        self.assertEqual(metadata["format"], "csv")

    def test_docx_paragraphs_and_tables_are_extracted(self):
        from docx import Document
        document = Document()
        document.add_paragraph("Mechanical engineering notes")
        table = document.add_table(rows=1, cols=2)
        table.cell(0, 0).text = "Force"
        table.cell(0, 1).text = "Newton"
        output = io.BytesIO()
        document.save(output)
        text, metadata = extract_document("notes.docx", output.getvalue())
        self.assertIn("Mechanical engineering notes", text)
        self.assertIn("Force | Newton", text)
        self.assertEqual(metadata["table_count"], 1)
        self.assertFalse(metadata["binary_stored"])

    def test_xlsx_sheet_cells_are_extracted(self):
        from openpyxl import Workbook
        workbook = Workbook()
        sheet = workbook.active
        sheet.title = "Formulas"
        sheet.append(["Name", "Formula"])
        sheet.append(["Pressure", "P=F/A"])
        output = io.BytesIO()
        workbook.save(output)
        text, metadata = extract_document("formula.xlsx", output.getvalue())
        self.assertIn("P=F/A", text)
        self.assertEqual(metadata["sheet_count"], 1)

    def test_pptx_slide_text_and_table_are_extracted_without_pptx_runtime(self):
        text, metadata = extract_document("workshop.pptx", make_test_pptx())
        self.assertIn("Workshop safety notes", text)
        self.assertIn("Hazard | Control", text)
        self.assertEqual(metadata["slide_count"], 1)
        self.assertFalse(metadata["binary_stored"])

    def test_scanned_or_image_only_pdf_is_rejected_with_ocr_guidance(self):
        from pypdf import PdfWriter
        writer = PdfWriter()
        writer.add_blank_page(width=612, height=792)
        output = io.BytesIO()
        writer.write(output)
        with self.assertRaisesRegex(DocumentIngestionError, "need OCR"):
            extract_document("scan.pdf", output.getvalue())

    def test_unsupported_binary_and_legacy_doc_formats_are_rejected(self):
        with self.assertRaisesRegex(DocumentIngestionError, "legacy DOC"):
            extract_document("old-notes.doc", b"legacy office binary")
        with self.assertRaises(DocumentIngestionError):
            extract_document("photo.png", b"not really a png")
        with self.assertRaises(DocumentIngestionError):
            extract_document("voice.mp3", b"not really audio")

    def test_file_size_is_bounded_before_parsing(self):
        with self.assertRaisesRegex(DocumentIngestionError, "10 MB or smaller"):
            extract_document("notes.txt", b"x" * (10 * 1024 * 1024 + 1))

    def test_extracted_text_is_capped(self):
        text, _ = extract_document("large.txt", b"x" * (MAX_EXTRACTED_CHARS + 100))
        self.assertEqual(len(text), MAX_EXTRACTED_CHARS)

    def test_invalid_office_zip_is_rejected(self):
        with self.assertRaisesRegex(DocumentIngestionError, "valid ZIP-based"):
            extract_document("fake.docx", b"PK-not-a-real-office-zip")

    def test_zip_bomb_ratio_is_rejected_before_docx_extraction(self):
        output = io.BytesIO()
        with zipfile.ZipFile(output, "w", compression=zipfile.ZIP_DEFLATED) as archive:
            archive.writestr("word/document.xml", "A" * 20_000)
        with self.assertRaisesRegex(DocumentIngestionError, "too large after decompression"):
            extract_document("compressed.docx", output.getvalue())


if __name__ == "__main__":
    unittest.main()
