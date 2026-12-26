"""
BITTU AI - Web Search

Supports a self-hosted SearXNG JSON endpoint (no per-request search API key)
and Tavily as an optional managed fallback.
"""
import copy
import logging
import os
import re
import threading
import time
from collections import OrderedDict
import xml.etree.ElementTree as ET
from typing import Dict, Any, Optional
from urllib.parse import urlsplit

import requests


logger = logging.getLogger("BITTU.WEB_SEARCH")


class WebSearch:
    def __init__(
        self,
        api_key: Optional[str] = None,
        searxng_base_url: Optional[str] = None,
    ):
        self.api_key = api_key or os.getenv("TAVILY_API_KEY")
        self.allow_tavily_fallback = os.getenv(
            "BITTU_ALLOW_PAID_SEARCH_FALLBACK", "false"
        ).strip().lower() in ("1", "true", "yes")
        self.searxng_base_url = (
            searxng_base_url or os.getenv("SEARXNG_BASE_URL", "")
        ).strip().rstrip("/")
        self.searxng_api_token = os.getenv("BITTU_SEARXNG_API_TOKEN", "").strip()
        self.tavily_url = "https://api.tavily.com/search"
        # Keep SearXNG failures bounded; ordinary concept questions should not
        # enter this path, and live lookups must fail promptly when upstream engines stall.
        try:
            self.timeout = max(3.0, min(8.0, float(os.getenv("BITTU_SEARCH_TIMEOUT", "6"))))
        except (TypeError, ValueError):
            self.timeout = 6.0
        self._cache = OrderedDict()
        self._cache_lock = threading.Lock()
        self._cache_ttl_seconds = 30.0
        self._cache_max_entries = 100

    @staticmethod
    def _safe_result_url(value: Any) -> bool:
        parsed = urlsplit(str(value or "").strip())
        return parsed.scheme in ("http", "https") and bool(parsed.netloc)

    @staticmethod
    def _categories_for_query(query: str) -> str:
        """Route a search to relevant SearXNG categories, retaining general results."""
        text = (query or "").lower()

        if any(marker in text for marker in (
            "weather", "forecast", "mausam", "मौसम", "तापमान", "बारिश"
        )):
            return "general,weather"

        if any(marker in text for marker in (
            "exchange rate", "currency", "forex", "rupee to", "dollar to",
            "usd to", "inr to", "मुद्रा", "विनिमय दर"
        )):
            return "general,currency"

        if any(marker in text for marker in (
            "news", "breaking", "headlines", "khabar", "खबर", "समाचार",
            "this week", "today's news", "aaj ki"
        )):
            return "general,news"

        if any(marker in text for marker in (
            "research paper", "scientific", "academic paper", "journal article",
            "arxiv", "pubmed", "शोध पत्र", "शोधपत्र"
        )):
            return "general,science,scientific publications"

        if any(marker in text for marker in (
            "programming", "source code", "github", "stackoverflow",
            "software", "developer docs", "api documentation",
            "python", "kotlin", "java code", "javascript"
        )):
            return "general,it,q&a,software wikis,packages"

        if any(marker in text for marker in (
            "image of", "images of", "picture of", "pictures of",
            "photo of", "photos of", "तस्वीर", "फोटो"
        )):
            return "images"

        if any(marker in text for marker in (
            "video of", "videos of", "watch video", "वीडियो"
        )):
            return "videos"

        return "general"

    def _search_searxng(
        self,
        query: str,
        max_results: int,
        categories: Optional[str] = None,
    ) -> Dict[str, Any]:
        started = time.perf_counter()
        response = None
        try:
            response = requests.get(
                self.searxng_base_url + "/search",
                params={
                    "q": query,
                    "categories": categories or self._categories_for_query(query),
                    "format": "json",
                    "language": "auto",
                    "safesearch": 1,
                },
                headers={
                    "Accept": "application/json",
                    **(
                        {"X-BITTU-SEARCH-KEY": self.searxng_api_token}
                        if self.searxng_api_token else {}
                    ),
                },
                timeout=(2.0, self.timeout),
            )
            logger.info(
                "searxng_http_response status_code=%d elapsed_ms=%d",
                int(response.status_code),
                int((time.perf_counter() - started) * 1000),
            )
            response.raise_for_status()
            data = response.json()
            results = []
            seen_urls = set()
            engines = set()
            for item in data.get("results", []):
                url = str(item.get("url") or "").strip()
                if not self._safe_result_url(url) or url in seen_urls:
                    continue
                seen_urls.add(url)
                item_engines = item.get("engines") or ([item.get("engine")] if item.get("engine") else [])
                clean_engines = [
                    str(engine).strip()[:80]
                    for engine in item_engines
                    if isinstance(engine, str) and engine.strip()
                ]
                engines.update(clean_engines)
                image_url = str(
                    item.get("img_src") or item.get("image") or ""
                ).strip()
                thumbnail_url = str(
                    item.get("thumbnail_src") or item.get("thumbnail") or image_url
                ).strip()
                clean_image_url = (
                    image_url
                    if urlsplit(image_url).scheme == "https"
                    and self._safe_result_url(image_url)
                    else ""
                )
                clean_thumbnail_url = (
                    thumbnail_url
                    if urlsplit(thumbnail_url).scheme == "https"
                    and self._safe_result_url(thumbnail_url)
                    else clean_image_url
                )
                results.append({
                    "title": str(item.get("title") or "")[:300],
                    "url": url,
                    "content": str(item.get("content") or item.get("snippet") or "")[:3000],
                    "score": item.get("score"),
                    "engines": clean_engines,
                    "category": str(item.get("category") or "")[:80],
                    "image_url": clean_image_url,
                    "thumbnail_url": clean_thumbnail_url,
                })
                if len(results) >= max_results:
                    break
            if not results:
                return {
                    "success": False,
                    "provider": "searxng",
                    "status_code": int(response.status_code),
                    "error": "SearXNG returned no usable results. Check JSON format and enabled search engines.",
                }
            return {
                "success": True,
                "provider": "searxng",
                "status_code": int(response.status_code),
                "query": query,
                "categories": categories or self._categories_for_query(query),
                "answer": "",
                "results": results,
                "result_count": len(results),
                "engines": sorted(engines),
            }
        except requests.Timeout:
            logger.warning("searxng_http_timeout timeout_s=%.1f", self.timeout)
            return {
                "success": False,
                "provider": "searxng",
                "status_code": None,
                "error": "SearXNG search request timed out.",
            }
        except (requests.RequestException, ValueError, TypeError) as exc:
            status_code = getattr(getattr(exc, "response", None), "status_code", None)
            if status_code is None and response is not None:
                status_code = getattr(response, "status_code", None)
            logger.warning(
                "searxng_http_error status_code=%s error_type=%s",
                status_code if status_code is not None else "unavailable",
                type(exc).__name__,
            )
            return {
                "success": False,
                "provider": "searxng",
                "status_code": status_code,
                "error": "SearXNG search request failed.",
            }

    def _search_tavily(self, query: str, max_results: int) -> Dict[str, Any]:
        if not self.api_key:
            return {
                "success": False,
                "provider": "none",
                "error": "SEARXNG_BASE_URL is not configured and TAVILY_API_KEY is missing.",
                "message": "Configure a private SearXNG endpoint or a Tavily key.",
            }
        payload = {
            "api_key": self.api_key,
            "query": query,
            "search_depth": "basic",
            "max_results": max_results,
            "include_answer": True,
        }
        try:
            response = requests.post(
                self.tavily_url,
                json=payload,
                timeout=min(self.timeout, 20.0),
            )
            response.raise_for_status()
            data = response.json()
            results = []
            for item in data.get("results", []):
                url = str(item.get("url") or "").strip()
                if not self._safe_result_url(url):
                    continue
                results.append({
                    "title": str(item.get("title") or "")[:300],
                    "url": url,
                    "content": str(item.get("content") or "")[:3000],
                    "score": item.get("score"),
                })
            return {
                "success": True,
                "provider": "tavily",
                "query": query,
                "answer": str(data.get("answer") or ""),
                "results": results,
                "result_count": len(results),
            }
        except requests.Timeout:
            return {"success": False, "provider": "tavily", "error": "Tavily search request timed out."}
        except (requests.RequestException, ValueError, TypeError) as exc:
            logger.warning("Tavily search failed: %s", type(exc).__name__)
            return {"success": False, "provider": "tavily", "error": "Tavily search request failed."}

    def _search_google_news_rss(self, query: str, max_results: int) -> Dict[str, Any]:
        """Free news-only fallback using Google's public RSS feed (no API key)."""
        try:
            response = requests.get(
                "https://news.google.com/rss/search",
                params={"q": query, "hl": "hi", "gl": "IN", "ceid": "IN:hi"},
                headers={
                    "Accept": "application/rss+xml, application/xml, text/xml",
                    "User-Agent": "BITTU-AI/1.0 (news RSS fallback)",
                },
                timeout=(2.0, 5.0),
            )
            response.raise_for_status()
            root = ET.fromstring(response.content)
            results = []
            seen = set()
            for item in root.findall("./channel/item"):
                title = (item.findtext("title") or "").strip()
                link = (item.findtext("link") or "").strip()
                if not title or not self._safe_result_url(link) or link in seen:
                    continue
                seen.add(link)
                source_element = item.find("source")
                source_name = (
                    (source_element.text or "").strip()
                    if source_element is not None else "Google News"
                )
                published = (item.findtext("pubDate") or "").strip()
                description = (item.findtext("description") or "").strip()
                clean_description = re.sub(r"<[^>]+>", " ", description)
                clean_description = re.sub(r"\s+", " ", clean_description).strip()
                parts = [part for part in (source_name, published, clean_description) if part]
                results.append({
                    "title": title[:300],
                    "url": link,
                    "content": " · ".join(parts)[:3000],
                    "engines": ["Google News RSS"],
                    "category": "news",
                    "score": None,
                    "published": published,
                })
                if len(results) >= max_results:
                    break
            if not results:
                return {
                    "success": False,
                    "provider": "google_news_rss",
                    "error": "Google News RSS returned no usable items.",
                    "results": [],
                }
            logger.info("google_news_rss_success result_count=%d", len(results))
            return {
                "success": True,
                "provider": "google_news_rss",
                "query": query,
                "categories": "news",
                "answer": "",
                "results": results,
                "result_count": len(results),
                "engines": ["Google News RSS"],
            }
        except requests.Timeout:
            logger.warning("google_news_rss_timeout")
            return {
                "success": False,
                "provider": "google_news_rss",
                "error": "Google News RSS fallback timed out.",
                "results": [],
            }
        except (requests.RequestException, ET.ParseError, ValueError, TypeError) as exc:
            logger.warning("google_news_rss_failed error_type=%s", type(exc).__name__)
            return {
                "success": False,
                "provider": "google_news_rss",
                "error": "Google News RSS fallback is unavailable.",
                "results": [],
            }

    def search(self, query: str, max_results: int = 5) -> Dict[str, Any]:
        """Use a short successful-result cache before the bounded live providers."""
        if not isinstance(query, str) or not query.strip():
            return {"success": False, "error": "Search query cannot be empty."}
        try:
            safe_limit = max(1, min(10, int(max_results)))
        except (ValueError, TypeError):
            safe_limit = 5
        cache_key = (query.strip().casefold(), safe_limit)
        now = time.monotonic()
        with self._cache_lock:
            cached = self._cache.get(cache_key)
            if cached and now - cached[0] < self._cache_ttl_seconds:
                self._cache.move_to_end(cache_key)
                result = copy.deepcopy(cached[1])
                result["cached"] = True
                return result
            if cached:
                self._cache.pop(cache_key, None)
        result = self._search_uncached(query, safe_limit)
        if result.get("success"):
            with self._cache_lock:
                self._cache[cache_key] = (time.monotonic(), copy.deepcopy(result))
                self._cache.move_to_end(cache_key)
                while len(self._cache) > self._cache_max_entries:
                    self._cache.popitem(last=False)
        return result

    def _search_uncached(self, query: str, max_results: int = 5) -> Dict[str, Any]:
        """Use SearXNG, a free news RSS fallback, and optional paid Tavily opt-in."""
        if not isinstance(query, str) or not query.strip():
            return {"success": False, "error": "Search query cannot be empty."}
        try:
            max_results = max(1, min(10, int(max_results)))
        except (ValueError, TypeError):
            max_results = 5

        query = query.strip()
        categories = self._categories_for_query(query)
        # Prefer the fast public RSS source for news; SearXNG remains the
        # fallback if RSS is unavailable or returns no usable items.
        if categories == "general,news":
            rss_result = self._search_google_news_rss(query, max_results)
            if rss_result.get("success"):
                logger.info("search_primary=google_news_rss")
                return rss_result
        if self.searxng_base_url:
            result = self._search_searxng(query, max_results, categories=categories)
            if result.get("success"):
                return result
            if self.api_key and self.allow_tavily_fallback:
                return self._search_tavily(query, max_results)
            return result
        if self.api_key and self.allow_tavily_fallback:
            return self._search_tavily(query, max_results)
        return {
            "success": False,
            "provider": "none",
            "error": (
                "SearXNG is not configured. Paid Tavily fallback is disabled "
                "unless BITTU_ALLOW_PAID_SEARCH_FALLBACK=true."
            ),
        }

    def search_images(self, query: str, max_results: int = 10) -> Dict[str, Any]:
        """Search SearXNG's image category and return only HTTPS image previews."""
        if not isinstance(query, str) or not query.strip():
            return {"success": False, "provider": "searxng", "error": "Image query cannot be empty."}
        if not self.searxng_base_url:
            return {
                "success": False,
                "provider": "none",
                "error": "Image search requires the configured SearXNG service.",
                "results": [],
            }
        try:
            max_results = max(1, min(12, int(max_results)))
        except (TypeError, ValueError):
            max_results = 10

        result = self._search_searxng(query.strip(), max_results * 2, categories="images")
        if not result.get("success"):
            return result
        image_results = []
        seen_images = set()
        for item in result.get("results", []):
            image_url = str(item.get("image_url") or "").strip()
            thumbnail_url = str(item.get("thumbnail_url") or image_url).strip()
            if (
                not self._safe_result_url(image_url)
                or urlsplit(image_url).scheme != "https"
                or not self._safe_result_url(thumbnail_url)
                or urlsplit(thumbnail_url).scheme != "https"
                or image_url in seen_images
            ):
                continue
            seen_images.add(image_url)
            image_results.append({
                "title": str(item.get("title") or "Image result")[:160],
                "image_url": image_url,
                "thumbnail_url": thumbnail_url,
                "source_url": str(item.get("url") or "")[:1000],
                "engine": ", ".join(item.get("engines") or [])[:200],
            })
            if len(image_results) >= max_results:
                break
        return {
            "success": bool(image_results),
            "provider": "searxng",
            "query": query.strip(),
            "result_count": len(image_results),
            "results": image_results,
            "error": None if image_results else "No safe HTTPS image previews were returned.",
        }

    def format_results(self, search_data: Dict[str, Any]) -> str:
        """Format search results as untrusted reference context for the AI."""
        if not search_data.get("success"):
            return search_data.get("error", "Search failed.")
        output = []
        answer = search_data.get("answer")
        if answer:
            output.append("Search summary:\n" + answer)
        for index, item in enumerate(search_data.get("results", []), start=1):
            engine_names = ", ".join(item.get("engines") or []) or "search index"
            category = item.get("category") or "web"
            output.append(
                f"{index}. {item.get('title', 'Untitled')}\n"
                f"Category: {category} · Engine: {engine_names}\n"
                f"{item.get('content', '')}\n"
                f"Source: {item.get('url', '')}"
            )
        return "\n\n".join(output)

    def format_sources(self, search_data: Dict[str, Any], limit: int = 5) -> str:
        """Return a short, de-duplicated source list containing only HTTP(S) URLs."""
        if not search_data.get("success"):
            return ""
        lines = []
        seen = set()
        for item in search_data.get("results", [])[:max(1, min(10, limit))]:
            url = str(item.get("url") or "").strip()
            if not self._safe_result_url(url) or url in seen:
                continue
            seen.add(url)
            host = urlsplit(url).netloc
            title = str(item.get("title") or host).replace("\n", " ").replace("\r", " ")[:180]
            engine_names = ", ".join(item.get("engines") or [])
            via = f" · via {engine_names}" if engine_names else ""
            lines.append(f"- {title} ({host}{via}) — {url}")
        return "Sources:\n" + "\n".join(lines) if lines else ""

    def get_status(self):
        return {
            "provider": (
                "searxng" if self.searxng_base_url
                else "tavily" if self.api_key and self.allow_tavily_fallback
                else "none"
            ),
            "searxng_configured": bool(self.searxng_base_url),
            "tavily_configured": bool(self.api_key),
            "tavily_fallback_enabled": bool(self.api_key and self.allow_tavily_fallback),
            "configured": bool(self.searxng_base_url or (self.api_key and self.allow_tavily_fallback)),
            "available": bool(self.searxng_base_url or (self.api_key and self.allow_tavily_fallback)),
            "timeout": self.timeout,
            "auth_configured": bool(self.searxng_api_token),
            "cache_ttl_seconds": int(self._cache_ttl_seconds),
            "availability_is_configuration_only": True,
        }
