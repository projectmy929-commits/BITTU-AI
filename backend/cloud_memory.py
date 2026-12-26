"""Authenticated Supabase persistence for BITTU chat and profile memory."""

from __future__ import annotations

import logging
import os
from datetime import datetime, timezone
from typing import Any, Dict, List, Optional
from urllib.parse import quote

import requests


logger = logging.getLogger("BITTU.CLOUD_MEMORY")


class CloudMemoryStore:
    """Supabase REST adapter; user JWT + RLS enforce account ownership."""

    def __init__(
        self,
        base_url: Optional[str] = None,
        api_key: Optional[str] = None,
        timeout: float = 8.0,
    ) -> None:
        self.base_url = (base_url or os.getenv("BITTU_SUPABASE_URL", "")).rstrip("/")
        self.api_key = api_key or os.getenv("BITTU_SUPABASE_PUBLISHABLE_KEY", "")
        self.timeout = max(2.0, float(timeout))
        self.enabled = bool(self.base_url and self.api_key)

    def _request(
        self,
        method: str,
        path: str,
        user_id: str,
        session_id: str,
        access_token: str,
        body: Any = None,
        prefer: Optional[str] = None,
        *,
        allow_conflict: bool = False,
    ) -> requests.Response:
        if not self.enabled:
            raise RuntimeError("Cloud memory is not configured")
        if not access_token or not user_id:
            raise PermissionError("A verified Supabase user session is required.")

        headers = {
            "apikey": self.api_key,
            "Authorization": "Bearer " + access_token,
            "Content-Type": "application/json",
            "Accept": "application/json",
            "x-bittu-session": session_id,
        }
        if prefer:
            headers["Prefer"] = prefer

        response = requests.request(
            method,
            self.base_url + "/rest/v1/" + path,
            headers=headers,
            json=body,
            timeout=self.timeout,
        )
        if allow_conflict and response.status_code == 409:
            return response
        response.raise_for_status()
        return response

    @staticmethod
    def _session_filter(session_id: str) -> str:
        return quote(session_id, safe="")

    def get_history(
        self,
        user_id: str,
        session_id: str,
        access_token: str,
        limit: int = 12,
    ) -> List[Dict[str, Any]]:
        safe_limit = max(1, min(int(limit), 50))
        path = (
            "bittu_messages?select=role,content&user_id=eq."
            + quote(user_id, safe="")
            + "&session_id=eq."
            + self._session_filter(session_id)
            + "&order=id.desc&limit="
            + str(safe_limit)
        )
        rows = self._request(
            "GET", path, user_id, session_id, access_token
        ).json()
        return [
            {"role": row["role"], "content": row["content"]}
            for row in reversed(rows)
            if row.get("role") in ("user", "assistant")
        ]

    def get_memory(
        self, user_id: str, session_id: str, access_token: str
    ) -> str:
        path = (
            "bittu_session_memories?select=content&user_id=eq."
            + quote(user_id, safe="")
            + "&session_id=eq."
            + self._session_filter(session_id)
            + "&limit=1"
        )
        rows = self._request(
            "GET", path, user_id, session_id, access_token
        ).json()
        return rows[0]["content"] if rows else ""

    def save_memory(
        self,
        user_id: str,
        session_id: str,
        access_token: str,
        content: str,
    ) -> None:
        clean = (content or "").strip()[:4000]
        if not clean:
            return
        response = self._request(
            "POST",
            "bittu_session_memories?on_conflict=session_id",
            user_id,
            session_id,
            access_token,
            {
                "user_id": user_id,
                "session_id": session_id,
                "content": clean,
            },
            "resolution=merge-duplicates,return=minimal",
        )
        logger.info(
            "cloud_memory_upsert status_code=%d content_chars=%d",
            int(response.status_code),
            len(clean),
        )

    def get_request(
        self,
        user_id: str,
        session_id: str,
        request_id: str,
        access_token: str,
    ) -> Optional[Dict[str, Any]]:
        path = (
            "bittu_chat_requests?select=status,answer,provider,success,updated_at"
            + "&user_id=eq."
            + quote(user_id, safe="")
            + "&request_id=eq."
            + quote(request_id, safe="")
            + "&session_id=eq."
            + self._session_filter(session_id)
            + "&limit=1"
        )
        rows = self._request(
            "GET", path, user_id, session_id, access_token
        ).json()
        return rows[0] if rows else None

    def claim_request(
        self,
        user_id: str,
        session_id: str,
        request_id: str,
        access_token: str,
    ) -> Dict[str, Any]:
        """Atomically reserve an idempotency key or return its saved result."""
        path = "bittu_chat_requests"
        response = self._request(
            "POST",
            path,
            user_id,
            session_id,
            access_token,
            {
                "user_id": user_id,
                "session_id": session_id,
                "request_id": request_id,
                "status": "processing",
            },
            "return=minimal",
            allow_conflict=True,
        )
        if response.status_code != 409:
            return {"status": "claimed"}

        existing = self.get_request(
            user_id, session_id, request_id, access_token
        )
        if not existing:
            raise RuntimeError("Duplicate request exists but could not be read.")

        if existing.get("status") == "completed":
            return {"status": "completed", **existing}

        if existing.get("status") == "failed":
            retry_path = (
                "bittu_chat_requests?user_id=eq."
                + quote(user_id, safe="")
                + "&request_id=eq."
                + quote(request_id, safe="")
                + "&session_id=eq."
                + self._session_filter(session_id)
                + "&status=eq.failed"
            )
            retry = self._request(
                "PATCH",
                retry_path,
                user_id,
                session_id,
                access_token,
                {"status": "processing", "answer": None, "provider": None, "success": None},
                "return=representation",
            ).json()
            if retry:
                return {"status": "claimed"}

            existing = self.get_request(
                user_id, session_id, request_id, access_token
            ) or existing
            if existing.get("status") == "completed":
                return {"status": "completed", **existing}

        return {"status": "processing"}

    def append_turn(
        self,
        user_id: str,
        session_id: str,
        request_id: str,
        access_token: str,
        user_message: str,
        assistant_message: str,
    ) -> None:
        """Insert both sides of a turn in one PostgREST transaction."""
        payload = [
            {
                "user_id": user_id,
                "session_id": session_id,
                "request_id": request_id,
                "role": "user",
                "content": user_message,
            },
            {
                "user_id": user_id,
                "session_id": session_id,
                "request_id": request_id,
                "role": "assistant",
                "content": assistant_message,
            },
        ]
        self._request(
            "POST",
            "bittu_messages",
            user_id,
            session_id,
            access_token,
            payload,
            "return=minimal",
        )

    def complete_request(
        self,
        user_id: str,
        session_id: str,
        request_id: str,
        access_token: str,
        answer: str,
        provider: str,
        success: bool,
    ) -> None:
        path = (
            "bittu_chat_requests?user_id=eq."
            + quote(user_id, safe="")
            + "&request_id=eq."
            + quote(request_id, safe="")
            + "&session_id=eq."
            + self._session_filter(session_id)
        )
        self._request(
            "PATCH",
            path,
            user_id,
            session_id,
            access_token,
            {
                "status": "completed" if success else "failed",
                "answer": answer[:10000],
                "provider": provider[:50],
                "success": bool(success),
                "updated_at": datetime.now(timezone.utc).isoformat(),
            },
            "return=minimal",
        )


    def complete_turn(
        self,
        user_id: str,
        session_id: str,
        request_id: str,
        access_token: str,
        user_message: str,
        assistant_message: str,
        provider: str,
        success: bool = True,
    ) -> Dict[str, Any]:
        """Atomically save a successful chat turn and finish its idempotency row."""
        response = self._request(
            "POST",
            "rpc/complete_bittu_chat_turn",
            user_id,
            session_id,
            access_token,
            {
                "p_session_id": session_id,
                "p_request_id": request_id,
                "p_user_message": user_message[:10000],
                "p_answer": assistant_message[:10000],
                "p_provider": provider[:50],
                "p_success": bool(success),
            },
            "return=representation",
        )
        payload = response.json()
        return payload if isinstance(payload, dict) else {"result": payload}

    def fail_request(
        self,
        user_id: str,
        session_id: str,
        request_id: str,
        access_token: str,
    ) -> None:
        path = (
            "bittu_chat_requests?user_id=eq."
            + quote(user_id, safe="")
            + "&request_id=eq."
            + quote(request_id, safe="")
            + "&session_id=eq."
            + self._session_filter(session_id)
            + "&status=eq.processing"
        )
        self._request(
            "PATCH",
            path,
            user_id,
            session_id,
            access_token,
            {"status": "failed"},
            "return=minimal",
        )

    def delete_memory(
        self, user_id: str, session_id: str, access_token: str
    ) -> None:
        path = (
            "bittu_session_memories?user_id=eq."
            + quote(user_id, safe="")
            + "&session_id=eq."
            + self._session_filter(session_id)
        )
        self._request(
            "DELETE", path, user_id, session_id, access_token, prefer="return=minimal"
        )


    def delete_chat_session(
        self, user_id: str, session_id: str, access_token: str
    ) -> Dict[str, Any]:
        """Atomically remove one session's transcript, profile snapshot and request copies.

        The SQL RPC is SECURITY INVOKER; authenticated grants and RLS still apply.
        """
        response = self._request(
            "POST",
            "rpc/delete_bittu_chat_session",
            user_id,
            session_id,
            access_token,
            {"p_session_id": session_id},
            "return=representation",
        )
        payload = response.json()
        return payload if isinstance(payload, dict) else {"deleted": payload}
