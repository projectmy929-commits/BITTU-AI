
"""
BITTU AI - Web Search
Searches the web using configurable search providers.
"""

import logging
import os
from typing import Dict, Any, Optional
from urllib.parse import quote_plus, urlsplit

import requests


logger = logging.getLogger("BITTU.WEB_SEARCH")


class WebSearch:

    def __init__(self, api_key: Optional[str] = None):
        self.api_key = api_key or os.getenv("TAVILY_API_KEY")
        self.base_url = "https://api.tavily.com/search"
        self.timeout = 15

    def search(
        self,
        query: str,
        max_results: int = 5
    ) -> Dict[str, Any]:
        """Search the internet using Tavily when configured."""

        if not isinstance(query, str) or not query.strip():
            return {
                "success": False,
                "error": "Search query cannot be empty."
            }

        try:
            max_results = max(1, min(10, int(max_results)))
        except (ValueError, TypeError):
            max_results = 5

        if not self.api_key:
            return {
                "success": False,
                "provider": "none",
                "error": "TAVILY_API_KEY is not configured.",
                "message": "Search provider setup is required."
            }

        payload = {
            "api_key": self.api_key,
            "query": query.strip(),
            "search_depth": "basic",
            "max_results": max_results,
            "include_answer": True
        }

        try:
            response = requests.post(
                self.base_url,
                json=payload,
                timeout=self.timeout
            )

            response.raise_for_status()
            data = response.json()

            results = []

            for item in data.get("results", []):
                results.append({
                    "title": item.get("title", ""),
                    "url": item.get("url", ""),
                    "content": item.get("content", ""),
                    "score": item.get("score")
                })

            return {
                "success": True,
                "provider": "tavily",
                "query": query.strip(),
                "answer": data.get("answer", ""),
                "results": results,
                "result_count": len(results)
            }

        except requests.Timeout:
            return {
                "success": False,
                "error": "Search request timed out."
            }

        except requests.RequestException as exc:
            logger.error("Web search failed: %s", exc)

            return {
                "success": False,
                "error": "Web search request failed."
            }

        except (ValueError, TypeError) as exc:
            logger.error("Invalid search response: %s", exc)

            return {
                "success": False,
                "error": "Invalid search response."
            }

    def format_results(self, search_data: Dict[str, Any]) -> str:
        """Format results for the AI Brain."""

        if not search_data.get("success"):
            return search_data.get("error", "Search failed.")

        output = []

        answer = search_data.get("answer")

        if answer:
            output.append("Search summary:\n" + answer)

        for index, item in enumerate(
            search_data.get("results", []),
            start=1
        ):
            output.append(
                f"{index}. {item.get('title', 'Untitled')}\n"
                f"{item.get('content', '')}\n"
                f"Source: {item.get('url', '')}"
            )

        return "\n\n".join(output)

    def format_sources(self, search_data: Dict[str, Any], limit: int = 5) -> str:
        """Return a short, de-duplicated source list with safe web URLs."""
        if not search_data.get("success"):
            return ""

        lines = []
        seen = set()
        for item in search_data.get("results", [])[:max(1, min(10, limit))]:
            url = str(item.get("url") or "").strip()
            parsed = urlsplit(url)
            if parsed.scheme not in ("http", "https") or not parsed.netloc:
                continue
            if url in seen:
                continue
            seen.add(url)
            title = str(item.get("title") or parsed.netloc).strip()
            title = title.replace("\n", " ").replace("\r", " ")[:180]
            lines.append(f"- {title} — {url}")

        return "Sources:\\n" + "\\n".join(lines) if lines else ""

    def get_status(self):
        return {
            "provider": "tavily",
            "configured": bool(self.api_key),
            "available": bool(self.api_key),
            "timeout": self.timeout
        }
