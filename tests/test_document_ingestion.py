"""Tests for bounded Knowledge Vault document extraction."""
import io
import unittest

from backend.document_ingestion import DocumentIngestionError, extract_document


class TestDocumentIngestion(unittest.TestCase):
    def test_plain_text_is_extracted_without_storing_binary(self):
        text, metadata = extract_document("notes.txt", b"Pascal law\nPressure is force per unit area.")
        self.assertIn("Pascal law", text)
        self.assertFalse(metadata["binary_stored"])
        self.assertEqual(metadata["format"], "txt")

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

    def test_pptx_slide_text_is_extracted(self):
        from pptx import Presentation
        from pptx.util import Inches
        presentation = Presentation()
        slide = presentation.slides.add_slide(presentation.slide_layouts[5])
        box = slide.shapes.add_textbox(Inches(1), Inches(1), Inches(5), Inches(1))
        box.text = "Workshop safety notes"
        output = io.BytesIO()
        presentation.save(output)
        text, metadata = extract_document("workshop.pptx", output.getvalue())
        self.assertIn("Workshop safety notes", text)
        self.assertEqual(metadata["slide_count"], 1)

    def test_unsupported_binary_formats_are_rejected(self):
        with self.assertRaises(DocumentIngestionError):
            extract_document("photo.png", b"not really a png")

    def test_file_size_is_bounded_before_parsing(self):
        with self.assertRaises(DocumentIngestionError):
            extract_document("notes.txt", b"x" * (10 * 1024 * 1024 + 1))

    def test_invalid_office_zip_is_rejected(self):
        with self.assertRaises(DocumentIngestionError):
            extract_document("fake.docx", b"PK-not-a-real-office-zip")


if __name__ == "__main__":
    unittest.main()
