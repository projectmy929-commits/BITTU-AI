"""Private search access guard for BITTU's SearXNG instance."""

from __future__ import annotations

import hmac
import os

from flask import abort, request
from searx.plugins import Plugin, PluginInfo


class BittuSearchAuthPlugin(Plugin):
    """Allow API search calls only when the BITTU backend presents its shared token."""

    id = "bittu_search_auth"

    def __init__(self, plg_cfg):
        super().__init__(plg_cfg)
        self.info = PluginInfo(
            id=self.id,
            name="BITTU private API access",
            description="Require the BITTU backend access token for JSON search requests.",
        )

    def init(self, app):
        expected = os.getenv("SEARXNG_API_TOKEN", "").strip()

        @app.before_request
        def require_bittu_search_token():
            if request.path.rstrip("/") != "/search":
                return None
            supplied = request.headers.get("X-BITTU-SEARCH-KEY", "")
            if not expected or not supplied or not hmac.compare_digest(expected, supplied):
                abort(403)
            return None

        return True
