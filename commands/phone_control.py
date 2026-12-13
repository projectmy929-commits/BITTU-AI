
"""
BITTU AI - Phone Control
Android phone control interface.
"""

import logging
import platform
import subprocess
from typing import Optional, Dict, Any


logger = logging.getLogger("BITTU.PHONE")


class PhoneControl:

    def __init__(self):
        self.android_available = (
            platform.system().lower() == "linux"
            and "ANDROID_ROOT" in __import__("os").environ
        )

        self.native_bridge = None

    def set_native_bridge(self, bridge):
        """Connect an Android native control bridge."""

        if bridge is not None and not callable(bridge):
            return False

        self.native_bridge = bridge
        return True

    def get_device_info(self) -> Dict[str, Any]:
        """Return basic device information."""

        return {
            "platform": platform.system(),
            "system": platform.release(),
            "machine": platform.machine(),
            "android_detected": self.android_available
        }

    def execute_native(self, action: str, **kwargs):
        """Send an action to the connected Android application."""

        if self.native_bridge is None:
            return {
                "success": False,
                "error": "Android native bridge is not connected."
            }

        try:
            return self.native_bridge(action, **kwargs)

        except Exception as exc:
            logger.exception("Native action failed.")

            return {
                "success": False,
                "error": str(exc)
            }

    def open_app(self, package_name: str):
        """Request Android app launch."""

        if not isinstance(package_name, str) or not package_name.strip():
            return {
                "success": False,
                "error": "Invalid package name."
            }

        return self.execute_native(
            "open_app",
            package_name=package_name.strip()
        )

    def set_volume(self, level: int):
        """Request media volume adjustment."""

        try:
            level = max(0, min(100, int(level)))
        except (TypeError, ValueError):
            return {
                "success": False,
                "error": "Invalid volume level."
            }

        return self.execute_native(
            "set_volume",
            level=level
        )

    def set_torch(self, enabled: bool):
        """Request flashlight control."""

        if not isinstance(enabled, bool):
            return {
                "success": False,
                "error": "Torch state must be true or false."
            }

        return self.execute_native(
            "set_torch",
            enabled=enabled
        )

    def get_permissions(self):
        """Request Android permission status."""

        return self.execute_native("get_permissions")

    def get_status(self):
        return {
            "android_detected": self.android_available,
            "native_bridge_connected": self.native_bridge is not None,
            "device": self.get_device_info()
        }
