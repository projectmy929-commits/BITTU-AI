"""Search-first assistant routing and SearXNG source provenance tests."""

import os
import unittest
from unittest.mock import MagicMock, patch

import requests

from brain.ai_brain import AIBrain
from commands.web_search import WebSearch


class TestSearchFailurePolicy(unittest.TestCase):
    def setUp(self):
        self.memory = MagicMock()
        self.memory.get_history.return_value = []
        self.memory.get_facts.return_value = []
        self.memory.get_summary.return_value = ""
        self.router = MagicMock()
        self.router.generate_with_fallback.return_value = {
            "success": True,
            "provider": "openrouter",
            "answer": "A general answer.",
            "errors": {},
        }
        self.search = MagicMock()
        self.search.search.return_value = {
            "success": False,
            "provider": "searxng",
            "error": "SearXNG search request failed.",
        }

    def test_explicit_search_failure_does_not_fabricate(self):
        brain = AIBrain(
            memory=self.memory,
            ai_router=self.router,
            web_search=self.search,
            ai_mode="online",
        )

        answer = brain.ask("Search the web for the latest Android version", persist_memory=False)

        self.assertIn("live search service", answer.lower())
        self.assertFalse(brain.last_result["success"])
        self.router.generate_with_fallback.assert_not_called()
        self.assertEqual(brain.last_result["timings"]["generation_ms"], 0)

    def test_stable_lookup_can_use_general_model_with_warning(self):
        brain = AIBrain(
            memory=self.memory,
            ai_router=self.router,
            web_search=self.search,
            ai_mode="online",
        )

        answer = brain.ask("Who is William Shakespeare?", persist_memory=False)

        self.assertIn("A general answer.", answer)
        self.assertIn("Live web verification was unavailable", answer)
        self.assertIn("Without live search", answer)
        self.assertTrue(brain.last_result["success"])
        self.assertFalse(brain.last_result["web_search"]["success"])
        self.assertGreaterEqual(brain.last_result["timings"]["search_ms"], 0)
        self.assertGreaterEqual(brain.last_result["timings"]["generation_ms"], 0)

    def test_greeting_does_not_call_search(self):
        brain = AIBrain(
            memory=self.memory,
            ai_router=self.router,
            web_search=self.search,
            ai_mode="online",
        )

        brain.ask("Namaste BITTU", persist_memory=False)

        self.search.search.assert_not_called()

    def test_broad_concept_questions_do_not_trigger_web_search(self):
        brain = AIBrain(
            memory=self.memory,
            ai_router=self.router,
            web_search=self.search,
            ai_mode="online",
        )
        for prompt in (
            "What is Newton's second law?",
            "What are vectors in mechanics?",
            "Where is force applied in Pascal's law?",
        ):
            self.assertFalse(brain.needs_web_search(prompt), prompt)
        self.assertTrue(brain.needs_web_search("Who is William Shakespeare?"))
        self.assertTrue(brain.needs_web_search("Search the web for the latest Android version"))


class TestSearXNGProvenance(unittest.TestCase):
    def test_engine_names_are_preserved_and_duplicate_urls_removed(self):
        response = MagicMock()
        response.status_code = 200
        response.json.return_value = {
            "results": [
                {
                    "title": "FastAPI",
                    "url": "https://fastapi.tiangolo.com/",
                    "content": "Official documentation",
                    "engines": ["google cse"],
                    "category": "general",
                    "score": 0.9,
                },
                {
                    "title": "FastAPI duplicate",
                    "url": "https://fastapi.tiangolo.com/",
                    "content": "Duplicate result",
                    "engines": ["wikipedia"],
                    "category": "general",
                    "score": 0.8,
                },
            ]
        }
        with patch.dict(os.environ, {"TAVILY_API_KEY": ""}, clear=False):
            with patch("commands.web_search.requests.get", return_value=response):
                search = WebSearch(searxng_base_url="https://search.example.com", searxng_api_key="test-search-secret")
                result = search.search("FastAPI", max_results=5)

        self.assertTrue(result["success"])
        self.assertEqual(result["result_count"], 1)
        self.assertEqual(result["engines"], ["google cse"])
        self.assertEqual(result["results"][0]["engines"], ["google cse"])
        self.assertIn("via google cse", search.format_sources(result))
        self.assertIn("Engine: google cse", search.format_results(result))

    def test_search_fails_closed_when_shared_key_is_missing(self):
        search = WebSearch(
            searxng_base_url="https://search.example.com",
            searxng_api_key="",
        )
        with patch("commands.web_search.requests.get") as get:
            result = search.search("ordinary search")
        self.assertFalse(result["success"])
        self.assertIn("authentication is not configured", result["error"])
        get.assert_not_called()

    def test_paid_tavily_fallback_is_disabled_without_explicit_opt_in(self):
        with patch.dict(os.environ, {"TAVILY_API_KEY": "test-only-key", "BITTU_ALLOW_PAID_SEARCH_FALLBACK": "false"}, clear=False):
            search = WebSearch(searxng_base_url="https://search.example.com", searxng_api_key="test-search-secret")
            with patch.object(search, "_search_searxng", return_value={
                "success": False, "provider": "searxng", "status_code": 503
            }), patch.object(search, "_search_tavily") as paid:
                result = search.search("ordinary knowledge question")

        self.assertEqual(result["status_code"], 503)
        paid.assert_not_called()

    def test_search_status_does_not_claim_a_live_probe(self):
        search = WebSearch(searxng_base_url="https://search.example.com", searxng_api_key="test-search-secret")
        status = search.get_status()

        self.assertTrue(status["configured"])
        self.assertTrue(status["availability_is_configuration_only"])
        self.assertGreaterEqual(status["timeout"], 3.0)
        self.assertLessEqual(status["timeout"], 8.0)

    def test_search_timeout_is_bounded_for_free_host_cold_starts(self):
        with patch.dict(os.environ, {"BITTU_SEARCH_TIMEOUT": "12"}, clear=False):
            search = WebSearch(searxng_base_url="https://search.example.com", searxng_api_key="test-search-secret")
        self.assertEqual(search.get_status()["timeout"], 8.0)

    def test_searxng_http_503_is_logged_and_returned(self):
        response = MagicMock()
        response.status_code = 503
        response.raise_for_status.side_effect = requests.HTTPError(
            "503 Service Unavailable", response=response
        )
        with patch("commands.web_search.requests.get", return_value=response):
            search = WebSearch(searxng_base_url="https://search.example.com", searxng_api_key="test-search-secret")
            with self.assertLogs("BITTU.WEB_SEARCH", level="WARNING") as captured:
                result = search.search("ordinary knowledge question")

        self.assertFalse(result["success"])
        self.assertEqual(result["status_code"], 503)
        self.assertIn("status_code=503", "\n".join(captured.output))

    def test_categories_route_news_weather_currency_and_technical_queries(self):
        self.assertEqual(
            WebSearch._categories_for_query("latest technology news today"),
            "general,news",
        )
        self.assertEqual(
            WebSearch._categories_for_query("weather forecast in Amethi"),
            "general,weather",
        )
        self.assertEqual(
            WebSearch._categories_for_query("USD to INR exchange rate"),
            "general,currency",
        )
        self.assertEqual(
            WebSearch._categories_for_query("Python programming API documentation"),
            "general,it,q&a,software wikis,packages",
        )
        self.assertEqual(
            WebSearch._categories_for_query("ordinary knowledge question"),
            "general",
        )

    def test_search_sends_selected_categories_to_searxng(self):
        response = MagicMock()
        response.status_code = 200
        response.json.return_value = {
            "results": [{
                "title": "Example news",
                "url": "https://example.com/news",
                "content": "News result",
                "engine": "google news",
                "category": "news",
            }]
        }
        with patch("commands.web_search.requests.get", return_value=response) as get:
            search = WebSearch(searxng_base_url="https://search.example.com", searxng_api_key="test-search-secret")
            result = search.search("latest news today", max_results=5)

        self.assertTrue(result["success"])
        self.assertEqual(
            get.call_args.kwargs["params"]["categories"],
            "general,news",
        )
        self.assertEqual(result["categories"], "general,news")
        self.assertEqual(
            get.call_args.kwargs["headers"]["X-BITTU-SEARCH-KEY"],
            "test-search-secret",
        )
        self.assertEqual(get.call_args.kwargs["timeout"], (2.5, 6.0))


    def test_news_search_falls_back_to_free_google_news_rss(self):
        search = WebSearch(searxng_base_url="https://search.example.com", searxng_api_key="test-search-secret")
        rss = {
            "success": True,
            "provider": "google_news_rss",
            "result_count": 1,
            "results": [{
                "title": "India news headline",
                "url": "https://news.example.com/story",
                "content": "Publisher · Tue, 26 Dec 2026 02:00:00 GMT",
                "engines": ["Google News RSS"],
                "category": "news",
            }],
            "engines": ["Google News RSS"],
        }
        with patch.object(search, "_search_searxng", return_value={
            "success": False, "provider": "searxng", "status_code": 503
        }), patch.object(search, "_search_google_news_rss", return_value=rss) as fallback:
            result = search.search("aaj ki khabar")

        self.assertTrue(result["success"])
        self.assertEqual(result["provider"], "google_news_rss")
        fallback.assert_called_once_with("aaj ki khabar", 5)

    def test_google_news_rss_parses_and_sanitizes_source_items(self):
        xml = b"""<?xml version="1.0" encoding="UTF-8"?>
        <rss><channel><item>
          <title>Latest India headline</title>
          <link>https://news.example.com/story</link>
          <pubDate>Sat, 26 Dec 2026 02:00:00 GMT</pubDate>
          <description><![CDATA[<a href="https://news.example.com">Publisher</a> summary]]></description>
          <source>Example News</source>
        </item></channel></rss>"""
        response = MagicMock()
        response.content = xml
        response.raise_for_status.return_value = None
        with patch("commands.web_search.requests.get", return_value=response) as get:
            search = WebSearch(searxng_base_url="https://search.example.com", searxng_api_key="test-search-secret")
            result = search._search_google_news_rss("aaj ki khabar", 5)

        self.assertTrue(result["success"])
        self.assertEqual(result["provider"], "google_news_rss")
        self.assertEqual(result["results"][0]["engines"], ["Google News RSS"])
        self.assertIn("Example News", result["results"][0]["content"])
        self.assertIn("Latest India headline", search.format_results(result))
        self.assertIn("news.example.com", search.format_sources(result))
        self.assertEqual(get.call_args.kwargs["timeout"], (3.0, 8.0))

    def test_non_news_search_does_not_use_news_rss_as_a_general_search(self):
        search = WebSearch(searxng_base_url="https://search.example.com", searxng_api_key="test-search-secret")
        with patch.object(search, "_search_searxng", return_value={
            "success": False, "provider": "searxng", "status_code": 503
        }), patch.object(search, "_search_google_news_rss") as fallback:
            result = search.search("ordinary programming question")

        self.assertFalse(result["success"])
        fallback.assert_not_called()

if __name__ == "__main__":
    unittest.main(verbosity=2)
