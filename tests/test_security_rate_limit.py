import unittest
from unittest.mock import MagicMock

from backend.security import SecurityManager


class TestSecurityRateLimit(unittest.TestCase):
    def test_in_memory_fallback_is_per_user_and_bounded(self):
        limiter = SecurityManager(max_requests=2, time_window=60)
        limited, retry = limiter.check_rate_limit("user-a")
        self.assertFalse(limited)
        self.assertEqual(retry, 0)
        self.assertEqual(limiter.check_rate_limit("user-a"), (False, 0))
        self.assertTrue(limiter.check_rate_limit("user-a")[0])
        self.assertFalse(limiter.check_rate_limit("user-b")[0])

    def test_valkey_uses_hashed_user_key_and_atomic_eval(self):
        limiter = SecurityManager(max_requests=30, time_window=60)
        limiter.valkey_url = "redis://red-test:6379"
        fake = MagicMock()
        fake.eval.return_value = [1, 0]
        limiter._valkey_client = fake

        limited, retry = limiter.check_rate_limit("11111111-1111-4111-8111-111111111111")

        self.assertFalse(limited)
        self.assertEqual(retry, 0)
        args = fake.eval.call_args.args
        key = args[2]
        self.assertTrue(key.startswith("bittu:rate-limit:v1:"))
        self.assertNotIn("11111111-1111-4111-8111-111111111111", key)
        self.assertEqual(args[1], 1)
        self.assertEqual(fake.ping.call_count, 1)

    def test_valkey_returns_retry_after_for_limited_user(self):
        limiter = SecurityManager(max_requests=1, time_window=60)
        limiter.valkey_url = "redis://red-test:6379"
        fake = MagicMock()
        fake.eval.return_value = [0, 9]
        limiter._valkey_client = fake

        self.assertEqual(limiter.check_rate_limit("user-a"), (True, 9))


if __name__ == "__main__":
    unittest.main(verbosity=2)
