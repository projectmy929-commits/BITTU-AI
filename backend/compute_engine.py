"""Read-only CPU/GPU and model-runtime diagnostics for BITTU AI."""

from __future__ import annotations

import os
import platform
import shutil
import subprocess
from typing import Any, Dict, Optional


class ComputeEngine:
    """Inspect resources visible to this process; never provisions paid hardware."""

    @staticmethod
    def _memory_bytes() -> Optional[int]:
        try:
            if hasattr(os, "sysconf"):
                page_size = os.sysconf("SC_PAGE_SIZE")
                page_count = os.sysconf("SC_PHYS_PAGES")
                if page_size > 0 and page_count > 0:
                    return int(page_size * page_count)
        except (OSError, ValueError, TypeError, AttributeError):
            pass
        return None

    @staticmethod
    def _nvidia_gpus() -> list[dict[str, str]]:
        executable = shutil.which("nvidia-smi")
        if not executable:
            return []
        try:
            result = subprocess.run(
                [
                    executable,
                    "--query-gpu=name,memory.total",
                    "--format=csv,noheader",
                ],
                check=True,
                capture_output=True,
                text=True,
                timeout=3,
            )
            devices = []
            for line in result.stdout.splitlines():
                parts = [part.strip() for part in line.split(",", 1)]
                if parts and parts[0]:
                    devices.append({
                        "name": parts[0][:120],
                        "memory": parts[1][:40] if len(parts) > 1 else "unknown",
                    })
            return devices
        except (OSError, subprocess.SubprocessError):
            return []

    def get_status(self, provider_status: Optional[Dict[str, Any]] = None) -> dict:
        memory = self._memory_bytes()
        gpus = self._nvidia_gpus()
        selected_provider = os.getenv("AI_DEFAULT_PROVIDER", "openrouter").strip().lower()
        providers = provider_status or {}
        selected_status = providers.get(selected_provider, {}) if isinstance(providers, dict) else {}

        return {
            "engine": "BITTU Compute Engine",
            "inspection_only": True,
            "runtime": {
                "os": platform.system(),
                "architecture": platform.machine(),
                "python": platform.python_version(),
                "cpu": platform.processor() or "unknown",
                "cpu_cores_visible": os.cpu_count() or 1,
                "memory_bytes_visible": memory,
            },
            "gpu": {
                "detected": bool(gpus),
                "detection_method": "nvidia-smi" if gpus else "NVIDIA GPU not detected by this runtime",
                "devices": gpus,
            },
            "ai_runtime": {
                "selected_provider": selected_provider,
                "configured": bool(selected_status.get("available", False)),
                "model": selected_status.get("model"),
            },
            "paid_resources_provisioned": False,
        }
