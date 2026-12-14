"""
BITTU AI - Session Manager
Manages user chat sessions and conversation history.
"""

import time
import uuid
import threading

from typing import Dict, List, Optional, Any


class SessionManager:
    """Manage multiple independent chat sessions."""

    def __init__(
        self,
        max_history: int = 50,
        session_timeout: int = 86400,
    ):
        self.max_history = max(1, max_history)
        self.session_timeout = max(60, session_timeout)

        self.sessions: Dict[str, Dict[str, Any]] = {}
        self.lock = threading.RLock()

    def create_session(
        self,
        user_id: Optional[str] = None,
        session_id: Optional[str] = None,
    ) -> str:
        """Create a session, optionally using a caller-provided stable ID."""
        resolved_id = str(session_id or uuid.uuid4()).strip()
        if not resolved_id:
            raise ValueError("Session ID cannot be empty.")

        now = time.time()

        with self.lock:
            existing = self.sessions.get(resolved_id)
            if existing is not None and not self._is_expired(existing):
                return resolved_id

            self.sessions[resolved_id] = {
                "session_id": resolved_id,
                "user_id": user_id,
                "messages": [],
                "created_at": now,
                "updated_at": now,
                "metadata": {},
            }

        return resolved_id

    def get_session(self, session_id: str) -> Optional[Dict[str, Any]]:
        """Get a session safely."""
        with self.lock:
            session = self.sessions.get(session_id)

            if session is None:
                return None

            if self._is_expired(session):
                self.sessions.pop(session_id, None)
                return None

            return self._copy_session(session)

    def add_message(
        self,
        session_id: str,
        role: str,
        content: str,
    ) -> bool:
        """Add a user or assistant message."""
        if role not in ("user", "assistant", "system"):
            raise ValueError("Invalid message role.")

        if not isinstance(content, str) or not content.strip():
            raise ValueError("Message content cannot be empty.")

        with self.lock:
            session = self.sessions.get(session_id)

            if session is None or self._is_expired(session):
                self.sessions.pop(session_id, None)
                return False

            session["messages"].append({
                "role": role,
                "content": content.strip(),
                "timestamp": time.time(),
            })

            session["messages"] = session["messages"][-self.max_history:]
            session["updated_at"] = time.time()

            return True

    def get_history(
        self,
        session_id: str,
        limit: Optional[int] = None,
    ) -> List[Dict[str, Any]]:
        """Get conversation history."""
        with self.lock:
            session = self.sessions.get(session_id)

            if session is None or self._is_expired(session):
                self.sessions.pop(session_id, None)
                return []

            messages = session["messages"]

            if limit is not None:
                messages = messages[-max(0, limit):]

            return [message.copy() for message in messages]

    def clear_history(self, session_id: str) -> bool:
        """Clear messages without deleting the session."""
        with self.lock:
            session = self.sessions.get(session_id)

            if session is None:
                return False

            session["messages"] = []
            session["updated_at"] = time.time()

            return True

    def delete_session(self, session_id: str) -> bool:
        """Delete a session."""
        with self.lock:
            return self.sessions.pop(session_id, None) is not None

    def update_metadata(
        self,
        session_id: str,
        key: str,
        value: Any,
    ) -> bool:
        """Update session metadata."""
        with self.lock:
            session = self.sessions.get(session_id)

            if session is None:
                return False

            session["metadata"][key] = value
            session["updated_at"] = time.time()

            return True

    def get_session_count(self) -> int:
        """Count active sessions."""
        with self.lock:
            self.cleanup_expired()
            return len(self.sessions)

    def cleanup_expired(self) -> int:
        """Remove expired sessions."""
        now = time.time()

        with self.lock:
            expired = [
                session_id
                for session_id, session in self.sessions.items()
                if now - session["updated_at"] > self.session_timeout
            ]

            for session_id in expired:
                self.sessions.pop(session_id, None)

            return len(expired)

    def _is_expired(self, session: Dict[str, Any]) -> bool:
        return (
            time.time() - session["updated_at"]
            > self.session_timeout
        )

    @staticmethod
    def _copy_session(session: Dict[str, Any]) -> Dict[str, Any]:
        """Return a copy so callers cannot directly modify stored data."""
        return {
            **session,
            "messages": [
                message.copy() for message in session["messages"]
            ],
            "metadata": session["metadata"].copy(),
        }

    def get_status(self) -> Dict[str, Any]:
        """Return session manager status."""
        return {
            "active_sessions": self.get_session_count(),
            "max_history": self.max_history,
            "session_timeout_seconds": self.session_timeout,
            "status": "active",
        }
