"""Authenticated Supabase persistence for BITTU chat and profile memory."""

from __future__ import annotations

import logging
import os
from datetime import datetime, timezone
from typing import Any, Dict, List, Optional, Sequence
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

    @staticmethod
    def _vector_literal(values: Sequence[float]) -> str:
        """Serialize a finite 1536-dimensional vector for PostgREST/pgvector."""
        import math

        if len(values) != 1536:
            raise ValueError("BITTU embeddings must contain exactly 1536 dimensions.")
        clean = [float(value) for value in values]
        if any(not math.isfinite(value) for value in clean):
            raise ValueError("BITTU embeddings must contain finite numbers.")
        return "[" + ",".join(f"{value:.8f}" for value in clean) + "]"

    def update_memory_item_embedding(
        self, user_id: str, session_id: str, access_token: str,
        item_id: str, embedding: Sequence[float],
    ) -> None:
        path = (
            "bittu_memory_items?user_id=eq." + quote(user_id, safe="")
            + "&id=eq." + quote(item_id, safe="")
        )
        self._request(
            "PATCH", path, user_id, session_id, access_token,
            {"embedding": self._vector_literal(embedding)},
            "return=minimal",
        )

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

    @staticmethod
    def memory_session_id(user_id: str) -> str:
        """Stable private request scope for long-term memory APIs."""
        return "bittu-v2-memory-" + str(user_id)

    def create_memory_item(
        self, user_id: str, session_id: str, access_token: str, item: Dict[str, Any]
    ) -> Dict[str, Any]:
        """Save a memory and optional supersession atomically under caller RLS."""
        response = self._request(
            "POST",
            "rpc/save_bittu_memory_item",
            user_id,
            session_id,
            access_token,
            {
                "p_project_tag": item.get("project_tag") or "default",
                "p_memory_type": item.get("memory_type") or "fact",
                "p_content": str(item.get("content") or "")[:8000],
                "p_importance": float(item.get("importance", 0.5)),
                "p_source": item.get("source") or "user",
                "p_tags": item.get("tags") or [],
                "p_supersedes_id": item.get("supersedes_id"),
            },
        )
        rows = response.json()
        return rows[0] if isinstance(rows, list) and rows else {}

    def list_memory_items(
        self, user_id: str, session_id: str, access_token: str,
        project_tag: Optional[str] = None, limit: int = 50,
    ) -> List[Dict[str, Any]]:
        safe_limit = max(1, min(int(limit), 100))
        path = (
            "bittu_memory_items?select=id,project_tag,memory_type,content,importance,"
            "source,tags,metadata,supersedes_id,is_latest,created_at,updated_at,"
            "last_accessed_at,access_count&user_id=eq."
            + quote(user_id, safe="")
            + "&is_latest=eq.true&order=importance.desc,updated_at.desc&limit="
            + str(safe_limit)
        )
        if project_tag:
            path += "&project_tag=eq." + quote(project_tag, safe="")
        return self._request("GET", path, user_id, session_id, access_token).json()

    def search_memory_items(
        self, user_id: str, session_id: str, access_token: str,
        query: str, project_tag: Optional[str] = None, limit: int = 20,
        query_embedding: Optional[Sequence[float]] = None,
    ) -> List[Dict[str, Any]]:
        if query_embedding is not None:
            path = "rpc/search_bittu_memory_items_hybrid"
            payload = {
                "p_query": query[:500],
                "p_query_embedding": self._vector_literal(query_embedding),
                "p_project_tag": project_tag,
                "p_limit": max(1, min(int(limit), 50)),
            }
        else:
            path = "rpc/search_bittu_memory_items"
            payload = {
                "p_query": query[:500],
                "p_project_tag": project_tag,
                "p_limit": max(1, min(int(limit), 50)),
            }
        response = self._request("POST", path, user_id, session_id, access_token, payload)
        return response.json()

    def delete_memory_item(
        self, user_id: str, session_id: str, access_token: str, item_id: str
    ) -> None:
        path = (
            "bittu_memory_items?user_id=eq." + quote(user_id, safe="")
            + "&id=eq." + quote(item_id, safe="")
        )
        self._request("DELETE", path, user_id, session_id, access_token, prefer="return=minimal")

    def mark_memory_item_superseded(
        self, user_id: str, session_id: str, access_token: str, item_id: str
    ) -> None:
        path = (
            "bittu_memory_items?user_id=eq." + quote(user_id, safe="")
            + "&id=eq." + quote(item_id, safe="")
            + "&is_latest=eq.true"
        )
        self._request(
            "PATCH", path, user_id, session_id, access_token,
            {"is_latest": False, "updated_at": datetime.now(timezone.utc).isoformat()},
            "return=minimal",
        )

    def get_user_profile(
        self, user_id: str, session_id: str, access_token: str
    ) -> Dict[str, Any]:
        path = (
            "bittu_user_profiles?select=user_id,profile_text,updated_at"
            "&user_id=eq." + quote(user_id, safe="") + "&limit=1"
        )
        rows = self._request("GET", path, user_id, session_id, access_token).json()
        return rows[0] if rows else {"user_id": user_id, "profile_text": ""}

    def save_user_profile(
        self, user_id: str, session_id: str, access_token: str, profile_text: str
    ) -> None:
        self._request(
            "POST", "bittu_user_profiles?on_conflict=user_id", user_id, session_id,
            access_token,
            {"user_id": user_id, "profile_text": profile_text[:12000],
             "updated_at": datetime.now(timezone.utc).isoformat()},
            "resolution=merge-duplicates,return=minimal",
        )

    def create_knowledge_document(
        self, user_id: str, session_id: str, access_token: str,
        title: str, project_tag: str, source_type: str = "text",
        source_uri: Optional[str] = None, metadata: Optional[Dict[str, Any]] = None,
    ) -> Dict[str, Any]:
        response = self._request(
            "POST", "bittu_knowledge_documents", user_id, session_id, access_token,
            {"user_id": user_id, "title": title[:300], "project_tag": project_tag,
             "source_type": source_type, "source_uri": source_uri, "status": "processing",
             "metadata": metadata or {}},
            "return=representation",
        )
        rows = response.json()
        return rows[0] if isinstance(rows, list) and rows else {}

    def insert_knowledge_chunks(
        self, user_id: str, session_id: str, access_token: str,
        document_id: str, chunks: List[str],
        embeddings: Optional[List[Sequence[float]]] = None,
    ) -> None:
        payload = []
        for index, chunk in enumerate(chunks):
            if not chunk.strip():
                continue
            item = {
                "document_id": document_id,
                "user_id": user_id,
                "chunk_index": index,
                "content": chunk,
            }
            if embeddings is not None and index < len(embeddings):
                item["embedding"] = self._vector_literal(embeddings[index])
            payload.append(item)
        if payload:
            self._request(
                "POST", "bittu_knowledge_chunks", user_id, session_id, access_token,
                payload, "return=minimal",
            )

    def set_knowledge_document_status(
        self, user_id: str, session_id: str, access_token: str,
        document_id: str, status: str,
    ) -> None:
        path = (
            "bittu_knowledge_documents?user_id=eq." + quote(user_id, safe="")
            + "&id=eq." + quote(document_id, safe="")
        )
        self._request(
            "PATCH", path, user_id, session_id, access_token,
            {"status": status, "updated_at": datetime.now(timezone.utc).isoformat()},
            "return=minimal",
        )

    def list_knowledge_documents(
        self, user_id: str, session_id: str, access_token: str,
        project_tag: Optional[str] = None, limit: int = 30,
    ) -> List[Dict[str, Any]]:
        path = (
            "bittu_knowledge_documents?select=id,project_tag,title,source_type,"
            "source_uri,status,metadata,created_at,updated_at&user_id=eq."
            + quote(user_id, safe="")
            + "&order=created_at.desc&limit=" + str(max(1, min(int(limit), 100)))
        )
        if project_tag:
            path += "&project_tag=eq." + quote(project_tag, safe="")
        return self._request("GET", path, user_id, session_id, access_token).json()

    def search_knowledge_chunks(
        self, user_id: str, session_id: str, access_token: str,
        query: str, project_tag: Optional[str] = None, limit: int = 10,
        query_embedding: Optional[Sequence[float]] = None,
    ) -> List[Dict[str, Any]]:
        if query_embedding is not None:
            path = "rpc/search_bittu_knowledge_chunks_hybrid"
            payload = {
                "p_query": query[:500],
                "p_query_embedding": self._vector_literal(query_embedding),
                "p_project_tag": project_tag,
                "p_limit": max(1, min(int(limit), 30)),
            }
        else:
            path = "rpc/search_bittu_knowledge_chunks"
            payload = {
                "p_query": query[:500],
                "p_project_tag": project_tag,
                "p_limit": max(1, min(int(limit), 30)),
            }
        response = self._request("POST", path, user_id, session_id, access_token, payload)
        return response.json()

    def delete_knowledge_document(
        self, user_id: str, session_id: str, access_token: str, document_id: str
    ) -> None:
        path = (
            "bittu_knowledge_documents?user_id=eq." + quote(user_id, safe="")
            + "&id=eq." + quote(document_id, safe="")
        )
        self._request("DELETE", path, user_id, session_id, access_token, prefer="return=minimal")
