"""
BITTU AI - AI Router
Routes requests to configured AI providers with configurable fallback priority.
"""

import os
from concurrent.futures import ThreadPoolExecutor, as_completed
from typing import Any, Dict, List, Optional

from brain.providers import create_provider, get_provider_names


class AIRouter:
    """Manage AI providers and route user requests."""

    def __init__(
        self,
        default_provider: Optional[str] = None,
        provider_settings: Optional[Dict[str, Dict[str, Any]]] = None,
    ):
        self.default_provider = (
            default_provider
            or os.getenv("BITTU_DEFAULT_PROVIDER")
            or "openrouter"
        ).lower().strip()
        self.provider_settings = provider_settings or {}
        self.providers: Dict[str, Any] = {}
        self.last_provider: Optional[str] = None
        self._load_providers()

    def _load_providers(self) -> None:
        """Load provider instances without requiring API keys."""
        for name in get_provider_names():
            try:
                settings = self.provider_settings.get(name, {})
                self.providers[name] = create_provider(name, **settings)
            except Exception:
                continue

    def get_available_providers(self) -> List[str]:
        """Return configured providers in the preferred fallback order."""
        available = []
        for name, provider in self.providers.items():
            try:
                if provider.get_status().get("available", False):
                    available.append(name)
            except Exception:
                continue

        configured_order = [
            name.strip().lower()
            for name in os.getenv(
                "BITTU_PROVIDER_ORDER",
                "openrouter,groq,deepseek,gemini,openai,claude,grok",
            ).split(",")
            if name.strip()
        ]
        rank = {name: index for index, name in enumerate(configured_order)}
        return sorted(available, key=lambda name: rank.get(name, len(rank)))

    def get_provider_status(self) -> Dict[str, Any]:
        """Return status information for every loaded provider."""
        result = {}
        for name, provider in self.providers.items():
            try:
                result[name] = provider.get_status()
            except Exception as exc:
                result[name] = {
                    "provider": name,
                    "available": False,
                    "error": str(exc),
                }
        return result

    def generate(
        self,
        prompt: str,
        provider: Optional[str] = None,
    ) -> str:
        """Generate an answer using the selected provider."""
        if not isinstance(prompt, str) or not prompt.strip():
            raise ValueError("Prompt cannot be empty.")

        selected = (provider or self.default_provider).lower().strip()
        if selected not in self.providers:
            raise ValueError(f"Provider not loaded: {selected}")

        instance = self.providers[selected]
        status = instance.get_status()
        if not status.get("available", False):
            raise RuntimeError(f"{selected} is not configured or available.")

        answer = instance.generate(prompt)
        if not isinstance(answer, str) or not answer.strip():
            raise RuntimeError(f"{selected} returned an empty response.")

        self.last_provider = selected
        return answer.strip()

    def generate_with_fallback(
        self,
        prompt: str,
        preferred_provider: Optional[str] = None,
    ) -> Dict[str, Any]:
        """Try the preferred provider, then configured providers by priority."""
        preferred = (preferred_provider or self.default_provider).lower().strip()
        order = [preferred]
        order.extend(
            name for name in self.get_available_providers()
            if name != preferred
        )
        errors = {}

        for name in order:
            if name not in self.providers:
                continue
            try:
                answer = self.generate(prompt, name)
                return {
                    "success": True,
                    "provider": name,
                    "answer": answer,
                    "errors": errors,
                }
            except Exception as exc:
                errors[name] = str(exc)

        return {
            "success": False,
            "provider": None,
            "answer": None,
            "errors": errors,
        }

    def generate_parallel(
        self,
        prompt: str,
        providers: Optional[List[str]] = None,
        max_workers: int = 4,
    ) -> Dict[str, Any]:
        """Generate answers from multiple providers concurrently."""
        if not isinstance(prompt, str) or not prompt.strip():
            raise ValueError("Prompt cannot be empty.")

        selected = providers or self.get_available_providers()
        selected = list(dict.fromkeys(
            name.lower().strip() for name in selected
        ))
        selected = [name for name in selected if name in self.providers]

        if not selected:
            return {
                "success": False,
                "answers": {},
                "errors": {"router": "No configured providers found."},
            }

        answers = {}
        errors = {}
        worker_count = max(1, min(max_workers, len(selected)))

        with ThreadPoolExecutor(max_workers=worker_count) as executor:
            futures = {
                executor.submit(self.generate, prompt, name): name
                for name in selected
            }
            for future in as_completed(futures):
                name = futures[future]
                try:
                    answers[name] = future.result()
                except Exception as exc:
                    errors[name] = str(exc)

        return {
            "success": bool(answers),
            "answers": answers,
            "errors": errors,
        }

    def get_last_provider(self) -> Optional[str]:
        """Return the provider used for the last successful request."""
        return self.last_provider
