import unittest

from brain.youtube import normalize_youtube_url


class TestYouTubeUrlValidation(unittest.TestCase):
    def test_watch_url_is_normalized_and_tracking_removed(self):
        self.assertEqual(
            normalize_youtube_url("https://www.youtube.com/watch?v=abcdefghijk&si=tracking"),
            "https://www.youtube.com/watch?v=abcdefghijk",
        )

    def test_short_link(self):
        self.assertEqual(
            normalize_youtube_url("https://youtu.be/abcdefghijk?feature=shared"),
            "https://www.youtube.com/watch?v=abcdefghijk",
        )

    def test_shorts_and_live_links(self):
        for url in (
            "https://youtube.com/shorts/abcdefghijk",
            "https://www.youtube.com/live/abcdefghijk",
        ):
            with self.subTest(url=url):
                self.assertEqual(
                    normalize_youtube_url(url),
                    "https://www.youtube.com/watch?v=abcdefghijk",
                )

    def test_rejects_non_youtube_hosts_and_insecure_urls(self):
        for url in (
            "http://www.youtube.com/watch?v=abcdefghijk",
            "https://example.com/watch?v=abcdefghijk",
            "https://youtube.com.evil.test/watch?v=abcdefghijk",
            "https://user@youtube.com/watch?v=abcdefghijk",
            "https://youtube.com:invalid/watch?v=abcdefghijk",
        ):
            with self.subTest(url=url):
                with self.assertRaises(ValueError):
                    normalize_youtube_url(url)

    def test_rejects_invalid_or_missing_video_ids(self):
        for url in (
            "https://youtube.com/",
            "https://youtube.com/watch?v=not-a-valid-id",
            "https://youtube.com/watch?v=abcdefghij!",
        ):
            with self.subTest(url=url):
                with self.assertRaises(ValueError):
                    normalize_youtube_url(url)


if __name__ == "__main__":
    unittest.main()
