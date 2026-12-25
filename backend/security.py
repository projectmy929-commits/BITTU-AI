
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
import logging
import uuid

from collections import defaultdict
from typing import Optional, Tuple

logger = logging.getLogger(__name__)

_VALKEY_RATE_LIMIT_SCRIPT = """
local key = KEYS[1]
local now = tonumber(ARGV[1])
local window = tonumber(ARGV[2])
local limit = tonumber(ARGV[3])
local member = ARGV[4]
redis.call('ZREMRANGEBYSCORE', key, '-inf', now - window)
local count = redis.call('ZCARD', key)
if count >= limit then
  local oldest = redis.call('ZRANGE', key, 0, 0, 'WITHSCORES')
  local retry = 1
  if oldest[2] then
    retry = math.max(1, math.ceil((tonumber(oldest[2]) + window - now) / 1000))
  end
  return {0, retry}
end
redis.call('ZADD', key, now, member)
redis.call('PEXPIRE', key, window)
return {1, 0}
"""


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
        self.valkey_url = os.getenv("VALKEY_URL") or os.getenv("REDIS_URL", "")
        self._valkey_client = None
        self._valkey_connected = False
        self._valkey_retry_at = 0.0
        self._valkey_lock = threading.Lock()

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

    def _get_valkey_client(self):
        """Return a connected Redis-protocol client, with bounded reconnect attempts."""
        if not self.valkey_url:
            return None
        now = time.monotonic()
        if now < self._valkey_retry_at:
            return None
        with self._valkey_lock:
            if time.monotonic() < self._valkey_retry_at:
                return None
            try:
                if self._valkey_client is None:
                    from redis import Redis

                    self._valkey_client = Redis.from_url(
                        self.valkey_url,
                        socket_connect_timeout=1.5,
                        socket_timeout=1.5,
                        health_check_interval=30,
                        decode_responses=True,
                    )
                if not self._valkey_connected:
                    self._valkey_client.ping()
                    self._valkey_connected = True
                self._valkey_retry_at = 0.0
                return self._valkey_client
            except Exception as exc:
                self._valkey_connected = False
                self._valkey_retry_at = time.monotonic() + 30.0
                logger.warning("valkey_rate_limit_unavailable error=%s", type(exc).__name__)
                return None

    def _check_in_memory(self, client_id: str) -> Tuple[bool, int]:
        """Bounded single-process fallback for local development and Valkey outages."""
        now = time.time()
        hashed_id = self.hash_value(str(client_id))
        with self.lock:
            blocked_until = self.blocked_clients.get(hashed_id)
            if blocked_until and now < blocked_until:
                return True, max(1, int(blocked_until - now + 0.999))
            if blocked_until:
                self.blocked_clients.pop(hashed_id, None)

            history = self.request_history[hashed_id]
            history[:] = [stamp for stamp in history if now - stamp < self.time_window]
            if len(history) >= self.max_requests:
                retry_after = max(1, int(self.time_window - (now - history[0]) + 0.999))
                return True, retry_after
            history.append(now)
            return False, 0

    def check_rate_limit(self, client_id: str) -> Tuple[bool, int]:
        """Atomically enforce a per-user sliding window in shared Valkey.

        Returns (is_limited, retry_after_seconds). User identifiers are hashed
        before they become datastore keys, and every request member is unique.
        """
        client = self._get_valkey_client()
        if client is None:
            return self._check_in_memory(client_id)

        key = "bittu:rate-limit:v1:" + self.hash_value(str(client_id))
        now_ms = int(time.time() * 1000)
        try:
            result = client.eval(
                _VALKEY_RATE_LIMIT_SCRIPT,
                1,
                key,
                now_ms,
                self.time_window * 1000,
                self.max_requests,
                uuid.uuid4().hex,
            )
            limited = int(result[0]) == 0
            retry_after = max(1, int(result[1] or 1)) if limited else 0
            self._valkey_connected = True
            return limited, retry_after
        except Exception as exc:
            self._valkey_connected = False
            self._valkey_retry_at = time.monotonic() + 30.0
            logger.warning("valkey_rate_limit_eval_failed error=%s", type(exc).__name__)
            return self._check_in_memory(client_id)

    def is_rate_limited(self, client_id: str) -> bool:
        """Backward-compatible boolean wrapper."""
        limited, _ = self.check_rate_limit(client_id)
        return limited

    def rate_limiter_status(self) -> str:
        if self._valkey_connected:
            return "valkey"
        if self.valkey_url:
            return "valkey_degraded" if self._valkey_retry_at else "valkey_unchecked"
        return "in_memory"

    def probe_rate_limiter(self) -> str:
        """Perform a bounded Valkey availability probe for the public health endpoint."""
        self._get_valkey_client()
        return self.rate_limiter_status()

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
            "rate_limiter_store": self.rate_limiter_status(),
            "valkey_configured": bool(self.valkey_url),
        }
