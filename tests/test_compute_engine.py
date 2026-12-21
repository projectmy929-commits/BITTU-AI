import unittest
from unittest.mock import patch

from backend.compute_engine import ComputeEngine


class TestComputeEngine(unittest.TestCase):
    def test_status_reports_cpu_and_does_not_claim_unprovisioned_gpu(self):
        engine = ComputeEngine()
        with patch.object(engine, "_nvidia_gpus", return_value=[]):
            status = engine.get_status({})
        self.assertEqual(status["engine"], "BITTU Compute Engine")
        self.assertGreaterEqual(status["runtime"]["cpu_cores_visible"], 1)
        self.assertFalse(status["gpu"]["detected"])
        self.assertFalse(status["paid_resources_provisioned"])
        self.assertTrue(status["inspection_only"])

    def test_status_reports_detected_gpu(self):
        engine = ComputeEngine()
        with patch.object(engine, "_nvidia_gpus", return_value=[{"name": "Test GPU", "memory": "8 GiB"}]):
            status = engine.get_status({"openrouter": {"available": True}})
        self.assertTrue(status["gpu"]["detected"])
        self.assertEqual(status["gpu"]["devices"][0]["name"], "Test GPU")


if __name__ == "__main__":
    unittest.main()
