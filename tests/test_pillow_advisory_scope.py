"""Guard the narrowly documented Pillow CVE exposure boundary."""
import unittest
from pathlib import Path

from backend.document_ingestion import SUPPORTED_EXTENSIONS


class TestPillowAdvisoryScope(unittest.TestCase):
    def test_knowledge_vault_does_not_accept_tiff_inputs(self):
        self.assertNotIn(".tif", SUPPORTED_EXTENSIONS)
        self.assertNotIn(".tiff", SUPPORTED_EXTENSIONS)

    def test_application_sources_do_not_call_pillow_imagemath(self):
        roots = (Path("backend"), Path("brain"), Path("commands"), Path("voice"))
        forbidden = (
            "from PIL import ImageMath",
            "import PIL.ImageMath",
            "ImageMath.lambda_eval",
        )
        for root in roots:
            if not root.exists():
                continue
            for path in root.rglob("*.py"):
                source = path.read_text(encoding="utf-8")
                for marker in forbidden:
                    with self.subTest(path=str(path), marker=marker):
                        self.assertNotIn(marker, source)


if __name__ == "__main__":
    unittest.main()
