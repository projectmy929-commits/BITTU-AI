
"""
BITTU AI - App Manager
Manages Android application requests.
"""

import logging
from typing import Optional, Callable, Dict, Any


logger = logging.getLogger("BITTU.APP_MANAGER")


class AppManager:

    def __init__(self, native_bridge: Optional[Callable] = None):
        self.native_bridge = native_bridge

        self.app_aliases = {
            "youtube": [
                "youtube", "यूट्यूब"
            ],
            "whatsapp": [
                "whatsapp", "व्हाट्सएप"
            ],
            "chrome": [
                "chrome", "क्रोम"
            ],
            "instagram": [
                "instagram", "इंस्टाग्राम"
            ],
            "settings": [
                "settings", "सेटिंग", "सेटिंग्स"
            ],
            "camera": [
                "camera", "कैमरा"
            ],
            "gallery": [
                "gallery", "गैलरी"
            ],
            "phone": [
                "phone", "फोन", "कॉल"
            ],
        }

    def set_native_bridge(self, bridge):
        if bridge is not None and not callable(bridge):
            return False

        self.native_bridge = bridge
        return True

    def _call_native(self, action: str, **kwargs) -> Dict[str, Any]:
        """Safely communicate with Android native application."""

        if self.native_bridge is None:
            return {
                "success": False,
                "error": "Android native bridge is not connected."
            }

        try:
            result = self.native_bridge(action, **kwargs)

            if isinstance(result, dict):
                return result

            return {
                "success": True,
                "result": result
            }

        except Exception as exc:
            logger.exception("Android app operation failed.")

            return {
                "success": False,
                "error": str(exc)
            }

    def normalize(self, text: str) -> str:
        return " ".join(str(text).strip().lower().split())

    def identify_app(self, name: str) -> Optional[str]:
        """Identify common app names and aliases."""

        name = self.normalize(name)

        for app_name, aliases in self.app_aliases.items():
            if name == app_name:
                return app_name

            if name in aliases:
                return app_name

        return None

    def open_app(self, name: str) -> Dict[str, Any]:
        """Request an app launch."""

        app_name = self.identify_app(name)

        if app_name is None:
            return {
                "success": False,
                "error": "App not recognized."
            }

        return self._call_native(
            "open_app",
            app_name=app_name
        )

    def search_apps(self, query: str) -> Dict[str, Any]:
        """Search installed applications."""

        query = self.normalize(query)

        if not query:
            return {
                "success": False,
                "error": "Search query cannot be empty."
            }

        return self._call_native(
            "search_apps",
            query=query
        )

    def get_installed_apps(self) -> Dict[str, Any]:
        """Request installed application list."""

        return self._call_native("get_installed_apps")

    def get_app_details(self, package_name: str) -> Dict[str, Any]:
        """Request details for a package."""

        if not isinstance(package_name, str) or not package_name.strip():
            return {
                "success": False,
                "error": "Invalid package name."
            }

        return self._call_native(
            "get_app_details",
            package_name=package_name.strip()
        )

    def get_supported_aliases(self):
        return {
            app: aliases.copy()
            for app, aliases in self.app_aliases.items()
        }

    def get_status(self):
        return {
            "native_bridge_connected": self.native_bridge is not None,
            "supported_apps": list(self.app_aliases.keys())
        }
