
"""
BITTU AI - Security Manager
Handles API authentication, request validation and rate limiting.
"""

import os
import re
import time
import hashlib
import secrets
import threading

from collections import defaultdict
from typing import Optional


class SecurityManager:
    """Basic security controls for BITTU AI backend."""

    def __init__(
        self,
        api_key: Optional[str] = None,
        max_requests: int = 30,
        time_window: int = 60,
    ):
        self.api_key = api_key or os.getenv("BITTU_API_SECRET", "")
        self.max_requests = max(1, max_requests)
        self.time_window = max(1, time_window)

        self.request_history = defaultdict(list)
        self.failed_attempts = defaultdict(int)
        self.blocked_clients = {}

        self.lock = threading.Lock()

    def generate_api_key(self) -> str:
        """Generate a secure random API key."""
        return secrets.token_urlsafe(32)

    def hash_value(self, value: str) -> str:
        """Create SHA-256 hash of a value."""
        return hashlib.sha256(value.encode("utf-8")).hexdigest()

    def verify_api_key(self, provided_key: Optional[str]) -> bool:
        """Verify a supplied API key."""
        if not self.api_key:
            return False

        if not provided_key:
            return False

        return secrets.compare_digest(
            self.api_key,
            provided_key
        )

    def validate_api_key(self, provided_key: Optional[str]) -> None:
        """Raise an error when authentication fails."""
        if not self.verify_api_key(provided_key):
            raise PermissionError("Invalid or missing API key.")

    def validate_input(self, text: str, max_length: int = 10000) -> bool:
        """Validate user input."""
        if not isinstance(text, str):
            return False

        if not text.strip():
            return False

        if len(text) > max_length:
            return False

        if "\x00" in text:
            return False

        return True

    def validate_session_id(self, session_id: str) -> bool:
        """Allow safe session identifiers."""
        if not isinstance(session_id, str):
            return False

        # Session IDs act as bearer tokens for the public mobile endpoint.
        # Accept only the app's profile-scoped UUID format; length alone is
        # not evidence of entropy (e.g. a repeated "a" string is predictable).
        return bool(re.fullmatch(
            r"bittu-v2-[A-Za-z0-9_-]{1,32}-"
            r"[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-"
            r"[0-9a-fA-F]{4}-[0-9a-fA-F]{12}",
            session_id,
        ))

    def is_rate_limited(self, client_id: str) -> bool:
        """Check whether a client exceeded its request limit."""
        now = time.time()

        with self.lock:
            blocked_until = self.blocked_clients.get(client_id)

            if blocked_until and now < blocked_until:
                return True

            if blocked_until:
                self.blocked_clients.pop(client_id, None)

            history = self.request_history[client_id]

            history[:] = [
                timestamp
                for timestamp in history
                if now - timestamp < self.time_window
            ]

            if len(history) >= self.max_requests:
                return True

            history.append(now)
            return False

    def record_failed_attempt(self, client_id: str) -> int:
        """Record an authentication failure."""
        with self.lock:
            self.failed_attempts[client_id] += 1
            return self.failed_attempts[client_id]

    def reset_failed_attempts(self, client_id: str) -> None:
        """Reset failed attempts after successful authentication."""
        with self.lock:
            self.failed_attempts.pop(client_id, None)

    def get_security_status(self) -> dict:
        """Return basic security configuration."""
        return {
            "authentication_configured": bool(self.api_key),
            "rate_limit": self.max_requests,
            "time_window_seconds": self.time_window,
        }
