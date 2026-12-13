
"""
BITTU AI - Intelligent AI Router
Version: 1.0.0

Responsibilities:
- Multiple AI provider management
- Automatic provider selection
- Primary and fallback routing
- Multi-model response generation
- Provider health tracking
- Timeout and error handling
- Hybrid AI architecture
"""

import logging
import time
from concurrent.futures import ThreadPoolExecutor, as_completed
from threading import RLock
from typing import Optional, Dict, Any


logger = logging.getLogger("BITTU.Router")


class ProviderStatus:
    """Track provider availability and performance."""

    def __init__(self, name: str):
        self.name = name
        self.available = True
        self.success_count = 0
        self.failure_count = 0
        self.last_error = None
        self.last_used = None
        self.average_response_time = 0.0

    def success(self, duration: float):
        self.success_count += 1
        self.last_used = time.time()
        self.last_error = None

        total = self.success_count
        self.average_response_time += (
            duration - self.average_response_time
        ) / total

    def failure(self, error: str):
        self.failure_count += 1
        self.last_error = str(error)

    def to_dict(self):
        return {
            "name": self.name,
            "available": self.available,
            "success_count": self.success_count,
            "failure_count": self.failure_count,
            "last_error": self.last_error,
            "average_response_time": round(
                self.average_response_time, 3
            ),
        }


class AIRouter:
    """
    Central provider routing controller.

    Provider contract:
        provider.generate(prompt) -> string

    Providers are registered separately.
    """

    def __init__(
        self,
        default_provider: str = "gemini",
        timeout: int = 45,
    ):

        self.default_provider = default_provider
        self.timeout = timeout

        self.providers: Dict[str, Any] = {}
        self.status: Dict[str, ProviderStatus] = {}

        self.primary_provider = default_provider

        self.fallback_order = [
            "gemini",
            "openai",
            "claude",
            "deepseek",
            "grok",
            "groq",
            "openrouter",
        ]

        self.lock = RLock()

        logger.info("BITTU AI Router initialized.")

    # ----------------------------------
    # PROVIDER REGISTRATION
    # ----------------------------------

    def register_provider(
        self,
        name: str,
        provider: Any,
        available: bool = True,
    ) -> bool:

        name = name.lower().strip()

        if not name or not callable(
            getattr(provider, "generate", None)
        ):
            logger.error("Invalid provider: %s", name)
            return False

        with self.lock:

            self.providers[name] = provider

            status = ProviderStatus(name)
            status.available = available

            self.status[name] = status

        logger.info("Provider registered: %s", name)

        return True

    def unregister_provider(self, name: str) -> bool:

        name = name.lower().strip()

        with self.lock:

            if name not in self.providers:
                return False

            del self.providers[name]
            self.status.pop(name, None)

        return True

    def set_primary_provider(self, name: str) -> bool:

        name = name.lower().strip()

        if name not in self.providers:
            return False

        self.primary_provider = name

        logger.info(
            "Primary provider changed to %s", name
        )

        return True

    # ----------------------------------
    # PROVIDER SELECTION
    # ----------------------------------

    def get_available_providers(self):

        with self.lock:

            return [
                name
                for name, status in self.status.items()
                if status.available
                and name in self.providers
            ]

    def get_provider(self, name: str):

        with self.lock:
            return self.providers.get(name)

    def _get_route(self, preferred=None):

        route = []

        if preferred:
            route.append(preferred.lower())

        if self.primary_provider not in route:
            route.append(self.primary_provider)

        if self.default_provider not in route:
            route.append(self.default_provider)

        for name in self.fallback_order:

            if name not in route:
                route.append(name)

        return [
            name
            for name in route
            if name in self.providers
            and self.status[name].available
        ]

    # ----------------------------------
    # SINGLE AI GENERATION
    # ----------------------------------

    def _call_provider(
        self,
        name: str,
        prompt: str,
    ) -> Optional[str]:

        provider = self.get_provider(name)

        if provider is None:
            return None

        start = time.time()

        try:

            answer = provider.generate(prompt)

            duration = time.time() - start

            if isinstance(answer, dict):
                answer = answer.get("text") or answer.get(
                    "content"
                )

            if not isinstance(answer, str):
                raise ValueError(
                    "Provider returned an invalid response."
                )

            answer = answer.strip()

            if not answer:
                raise ValueError("Empty AI response.")

            with self.lock:
                self.status[name].success(duration)

            return answer

        except Exception as error:

            with self.lock:
                self.status[name].failure(str(error))

            logger.warning(
                "%s provider failed: %s",
                name,
                error,
            )

            return None

    def generate(
        self,
        prompt: str,
        preferred: Optional[str] = None,
    ) -> Dict[str, Any]:

        if not isinstance(prompt, str) or not prompt.strip():

            return {
                "success": False,
                "answer": None,
                "provider": None,
                "error": "Empty prompt.",
            }

        route = self._get_route(preferred)

        if not route:

            return {
                "success": False,
                "answer": None,
                "provider": None,
                "error": "No AI provider available.",
            }

        for name in route:

            answer = self._call_provider(name, prompt)

            if answer:

                return {
                    "success": True,
                    "answer": answer,
                    "provider": name,
                    "error": None,
                }

        return {
            "success": False,
            "answer": None,
            "provider": None,
            "error": "All available providers failed.",
        }

    # ----------------------------------
    # MULTI AI GENERATION
    # ----------------------------------

    def generate_multiple(
        self,
        prompt: str,
        providers=None,
        max_workers: int = 4,
    ) -> Dict[str, Any]:

        if not isinstance(prompt, str) or not prompt.strip():

            return {
                "success": False,
                "responses": {},
                "error": "Empty prompt.",
            }

        selected = providers or self.get_available_providers()

        selected = [
            name.lower()
            for name in selected
            if name.lower() in self.providers
            and self.status[name.lower()].available
        ]

        if not selected:

            return {
                "success": False,
                "responses": {},
                "error": "No providers available.",
            }

        selected = list(dict.fromkeys(selected))

        results = {}

        workers = min(
            max(1, max_workers),
            len(selected),
        )

        with ThreadPoolExecutor(
            max_workers=workers
        ) as executor:

            futures = {
                executor.submit(
                    self._call_provider,
                    name,
                    prompt,
                ): name
                for name in selected
            }

            for future in as_completed(
                futures,
                timeout=self.timeout,
            ):

                name = futures[future]

                try:
                    answer = future.result()

                    if answer:
                        results[name] = answer

                except Exception as error:
                    logger.warning(
                        "%s generation failed: %s",
                        name,
                        error,
                    )

        return {
            "success": bool(results),
            "responses": results,
            "total_responses": len(results),
            "error": None if results else (
                "No provider returned a valid answer."
            ),
        }

    # ----------------------------------
    # HEALTH AND INFORMATION
    # ----------------------------------

    def set_provider_status(
        self,
        name: str,
        available: bool,
    ) -> bool:

        with self.lock:

            if name not in self.status:
                return False

            self.status[name].available = bool(
                available
            )

        return True

    def get_status(self):

        with self.lock:

            return {
                "primary_provider": self.primary_provider,
                "default_provider": self.default_provider,
                "registered_providers": list(
                    self.providers.keys()
                ),
                "available_providers": (
                    self.get_available_providers()
                ),
                "providers": {
                    name: status.to_dict()
                    for name, status in self.status.items()
                },
            }

    def reset_statistics(self):

        with self.lock:

            for name in self.status:

                available = self.status[name].available

                self.status[name] = ProviderStatus(name)
                self.status[name].available = available

        return True


# --------------------------------------
# STANDALONE TEST
# --------------------------------------

if __name__ == "__main__":

    logging.basicConfig(level=logging.INFO)

    router = AIRouter()

    print("BITTU AI Router")
    print("================")

    print(
        "Registered providers:",
        router.get_available_providers(),
    )

    print("Router status:")
    print(router.get_status())
