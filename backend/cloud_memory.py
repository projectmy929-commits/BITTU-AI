"""BITTU cloud conversation and profile-memory persistence."""
import os
from typing import Any, Dict, List, Optional
from urllib.parse import quote
import requests

class CloudMemoryStore:
    """Supabase REST adapter using a publishable key and session-scoped RLS."""
    def __init__(self, base_url: Optional[str] = None, api_key: Optional[str] = None, timeout: float = 8.0):
        self.base_url = (base_url or os.getenv("BITTU_SUPABASE_URL", "")).rstrip("/")
        self.api_key = api_key or os.getenv("BITTU_SUPABASE_PUBLISHABLE_KEY", "")
        self.timeout = timeout
        self.enabled = bool(self.base_url and self.api_key)

    def _request(self, method: str, path: str, session_id: str, body: Any = None, prefer: Optional[str] = None):
        if not self.enabled:
            raise RuntimeError("Cloud memory is not configured")
        headers = {"apikey": self.api_key, "Authorization": "Bearer " + self.api_key,
                   "Content-Type": "application/json", "x-bittu-session": session_id}
        if prefer:
            headers["Prefer"] = prefer
        response = requests.request(method, self.base_url + "/rest/v1/" + path,
                                    headers=headers, json=body, timeout=self.timeout)
        response.raise_for_status()
        return response

    def get_history(self, session_id: str, limit: int = 12) -> List[Dict[str, Any]]:
        path = ("bittu_messages?select=role,content&session_id=eq." + quote(session_id, safe="")
                + "&order=id.desc&limit=" + str(max(1, min(limit, 50))))
        rows = self._request("GET", path, session_id).json()
        return [{"role": r["role"], "content": r["content"]} for r in reversed(rows)
                if r.get("role") in ("user", "assistant")]

    def append_message(self, session_id: str, role: str, content: str) -> None:
        if role not in ("user", "assistant"):
            raise ValueError("Invalid message role")
        self._request("POST", "bittu_messages", session_id,
                      {"session_id": session_id, "role": role, "content": content},
                      "return=minimal")

    def get_memory(self, session_id: str) -> str:
        path = ("bittu_session_memories?select=content&session_id=eq."
                + quote(session_id, safe="") + "&limit=1")
        rows = self._request("GET", path, session_id).json()
        return rows[0]["content"] if rows else ""

    def save_memory(self, session_id: str, content: str) -> None:
        self._request("POST", "bittu_session_memories?on_conflict=session_id", session_id,
                      {"session_id": session_id, "content": content[:4000]},
                      "resolution=merge-duplicates,return=minimal")
