"""Bounded, in-memory extraction tests for BITTU's Knowledge Vault."""

import io
import unittest

from docx import Document
from openpyxl import Workbook
from pptx import Presentation

from backend.knowledge_processing import DocumentProcessingError, EmbeddingService, extract_document


class TestKnowledgeDocumentProcessing(unittest.TestCase):
    def test_embedding_vectors_are_truncated_and_normalized_to_pgvector_size(self):
        values = [0.5] * 4096
        normalized = EmbeddingService._normalize(values, 1536)

        self.assertEqual(len(normalized), 1536)
        magnitude = sum(value * value for value in normalized) ** 0.5
        self.assertAlmostEqual(magnitude, 1.0, places=6)

    def test_default_embedding_model_is_the_selected_free_8b_model(self):
        service = EmbeddingService(api_key="test-key")
        self.assertEqual(service.model, "nvidia/nemotron-3.5-embed-8b:free")
        self.assertEqual(service.dimensions, 1536)

    def test_docx_extracts_paragraphs_and_tables(self):
        document = Document()
        document.add_paragraph("Pascal law explains pressure transmission.")
        table = document.add_table(rows=1, cols=2)
        table.cell(0, 0).text = "Force"
        table.cell(0, 1).text = "Area"
        output = io.BytesIO()
        document.save(output)

        text, source_type, metadata = extract_document("mechanical-notes.docx", output.getvalue())

        self.assertEqual(source_type, "docx")
        self.assertIn("Pascal law", text)
        self.assertIn("Force | Area", text)
        self.assertFalse(metadata["stored_original_file"])
        self.assertEqual(metadata["filename"], "mechanical-notes.docx")

    def test_pptx_extracts_slide_text(self):
        presentation = Presentation()
        slide = presentation.slides.add_slide(presentation.slide_layouts[6])
        slide.shapes.add_textbox(0, 0, 4000000, 500000).text = "Thermodynamics"
        output = io.BytesIO()
        presentation.save(output)

        text, source_type, metadata = extract_document("lesson.pptx", output.getvalue())

        self.assertEqual(source_type, "pptx")
        self.assertIn("Thermodynamics", text)
        self.assertEqual(metadata["slide_count"], 1)

    def test_xlsx_extracts_sheet_cells(self):
        workbook = Workbook()
        sheet = workbook.active
        sheet.title = "Formulas"
        sheet.append(["Name", "Value"])
        sheet.append(["Pressure", "Force / Area"])
        output = io.BytesIO()
        workbook.save(output)

        text, source_type, metadata = extract_document("formula-sheet.xlsx", output.getvalue())

        self.assertEqual(source_type, "xlsx")
        self.assertIn("Force / Area", text)
        self.assertEqual(metadata["sheet_count"], 1)

    def test_csv_and_plain_text_are_supported(self):
        csv_text, csv_type, _ = extract_document(
            "table.csv", b"term,value\npressure,force over area\n"
        )
        plain_text, plain_type, _ = extract_document(
            "notes.txt", b"Mechanical engineering revision notes contain useful facts."
        )

        self.assertEqual(csv_type, "csv")
        self.assertIn("pressure | force over area", csv_text)
        self.assertEqual(plain_type, "text")
        self.assertIn("revision notes", plain_text)

    def test_legacy_doc_and_unknown_binary_types_are_rejected(self):
        with self.assertRaises(DocumentProcessingError) as legacy:
            extract_document("old-notes.doc", b"not a modern docx")
        self.assertEqual(legacy.exception.status_code, 415)

        with self.assertRaises(DocumentProcessingError) as binary:
            extract_document("archive.exe", b"\x00binary")
        self.assertEqual(binary.exception.status_code, 415)

    def test_docx_must_be_a_valid_office_zip_package(self):
        with self.assertRaises(DocumentProcessingError):
            extract_document("broken.docx", b"not a zip archive")

    def test_upload_size_is_checked_before_parsing(self):
        with self.assertRaises(DocumentProcessingError) as oversized:
            extract_document("notes.txt", b"x" * (10 * 1024 * 1024 + 1))
        self.assertEqual(oversized.exception.status_code, 413)


if __name__ == "__main__":
    unittest.main()
