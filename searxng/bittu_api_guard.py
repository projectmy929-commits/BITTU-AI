"""SearXNG guard for BITTU's server-to-server search requests.

The instance remains publicly hosted on Render Free, but search execution is
rejected unless the BITTU backend supplies the configured shared secret.
"""
import hmac
import os

from flask import abort, request
from searx.plugins import Plugin, PluginInfo


class BittuAPIGuard(Plugin):
    id = "bittu_api_guard"

    def __init__(self, plg_cfg):
        super().__init__(plg_cfg)
        self.info = PluginInfo(
            id=self.id,
            name="BITTU API access guard",
            description="Restricts search execution to the authenticated BITTU API.",
        )

    @staticmethod
    def _authorize(request) -> None:
        expected = os.getenv("BITTU_SEARCH_API_KEY", "").strip()
        supplied = request.headers.get("X-BITTU-SEARCH-KEY", "").strip()
        if not expected or not supplied or not hmac.compare_digest(expected, supplied):
            abort(401, description="Unauthorized search API request.")

    def init(self, app) -> bool:
        """Reject direct search HTTP requests before SearXNG starts engine work."""
        @app.before_request
        def enforce_bittu_search_key():
            if request.path.rstrip("/") == "/search":
                self._authorize(request)
            return None
        return True

    def pre_search(self, request, search) -> bool:
        # Defense in depth for plugin pipelines that invoke search independently.
        self._authorize(request)
        return True
