"""
BITTU AI - Configurable AI Router.

Default route order:
1. Owner-hosted custom model endpoint, when configured.
2. Gemini for general reasoning and multilingual responses.
3. OpenRouter's configured free model as a free-model fallback.
AI_PROVIDER_ORDER can override this routing policy.
"""
from concurrent.futures import ThreadPoolExecutor, as_completed
import os
from typing import Any, Dict, List, Optional

from brain.providers import create_provider, get_provider_names


DEFAULT_PROVIDER_ORDER = ("custom", "gemini", "openrouter")


class AIRouter:
    """Route prompts through only the explicitly enabled server-side providers."""

    def __init__(
        self,
        default_provider: Optional[str] = None,
        provider_settings: Optional[Dict[str, Dict[str, Any]]] = None,
        provider_order: Optional[List[str]] = None,
    ):
        self.default_provider = (
            default_provider or os.getenv("AI_DEFAULT_PROVIDER") or "custom"
        ).lower().strip()
        self.provider_settings = provider_settings or {}
        self.free_only = os.getenv("BITTU_FREE_ONLY", "false").strip().lower() in {
            "1", "true", "yes", "on"
        }
        configured_order = provider_order
        if configured_order is None:
            configured_order = os.getenv(
                "AI_PROVIDER_ORDER", ",".join(DEFAULT_PROVIDER_ORDER)
            ).split(",")
        supported = set(get_provider_names())
        self.provider_order = tuple(dict.fromkeys(
            name.strip().lower()
            for name in configured_order
            if isinstance(name, str) and name.strip().lower() in supported
        ))
        if not self.provider_order:
            self.provider_order = DEFAULT_PROVIDER_ORDER
        self.providers: Dict[str, Any] = {}
        self.last_provider: Optional[str] = None
        self._load_providers()

    def _load_providers(self) -> None:
        """Load providers without requiring every provider key to be configured."""
        for name in get_provider_names():
            try:
                settings = self.provider_settings.get(name, {})
                self.providers[name] = create_provider(name, **settings)
            except Exception:
                continue

    def _route_order(self, preferred_provider: Optional[str] = None) -> List[str]:
        preferred = (preferred_provider or self.default_provider).lower().strip()
        first = preferred if preferred in self.provider_order else self.provider_order[0]
        return [first] + [name for name in self.provider_order if name != first]

    def get_available_providers(self) -> List[str]:
        """Return enabled providers that report themselves ready."""
        available = []
        allowed_names = ["openrouter"] if self.free_only else list(self.provider_order)
        for name in allowed_names:
            provider = self.providers.get(name)
            if provider is None:
                continue
            try:
                if provider.get_status().get("available", False):
                    available.append(name)
            except Exception:
                continue
        return available

    def get_provider_status(self) -> Dict[str, Any]:
        """Return provider readiness without exposing credentials."""
        result = {}
        for name, provider in self.providers.items():
            try:
                status = provider.get_status()
                status["enabled_for_routing"] = (
                    name in self.provider_order and
                    (not self.free_only or name == "openrouter")
                )
                result[name] = status
            except Exception as exc:
                result[name] = {
                    "provider": name,
                    "available": False,
                    "enabled_for_routing": name in self.provider_order,
                    "error": type(exc).__name__,
                }
        return result

    def get_routing_status(self) -> Dict[str, Any]:
        return {
            "default_provider": self.default_provider,
            "provider_order": list(self.provider_order),
            "available_providers": self.get_available_providers(),
            "gemini_enabled": (
                "gemini" in self.provider_order and not self.free_only
            ),
            "free_only": self.free_only,
        }

    def generate(
        self,
        prompt: str,
        provider: Optional[str] = None,
        system_prompt: Optional[str] = None,
        selected_model: Optional[str] = None,
    ) -> str:
        """Generate through an enabled provider; explicit model selection is free-only OpenRouter."""
        if not isinstance(prompt, str) or not prompt.strip():
            raise ValueError("Prompt cannot be empty.")
        selected = (provider or self.default_provider).lower().strip()
        if self.free_only and selected != "openrouter":
            raise RuntimeError("BITTU_FREE_ONLY allows only the OpenRouter free route.")
        if selected not in self.provider_order:
            raise RuntimeError(f"{selected} is not enabled in AI_PROVIDER_ORDER.")
        instance = self.providers.get(selected)
        if instance is None:
            raise ValueError(f"Provider not loaded: {selected}")
        status = instance.get_status()
        if not status.get("available", False):
            raise RuntimeError(status.get("error") or f"{selected} is not configured.")
        if selected_model:
            if selected != "openrouter":
                raise RuntimeError("Explicit model selection is available only through OpenRouter.")
            answer = instance.generate(
                prompt,
                system_prompt=system_prompt,
                model_override=selected_model,
            )
        elif system_prompt and selected in {"custom", "openrouter"}:
            answer = instance.generate(prompt, system_prompt=system_prompt)
        else:
            answer = instance.generate(prompt)
        if not isinstance(answer, str) or not answer.strip():
            raise RuntimeError(f"{selected} returned an empty response.")
        self.last_provider = selected
        return answer.strip()

    def generate_with_fallback(
        self,
        prompt: str,
        preferred_provider: Optional[str] = None,
        system_prompt: Optional[str] = None,
        selected_model: Optional[str] = None,
    ) -> Dict[str, Any]:
        """Try configured providers; explicit model selection remains on free OpenRouter routes."""
        if not isinstance(prompt, str) or not prompt.strip():
            raise ValueError("Prompt cannot be empty.")
        errors: Dict[str, str] = {}
        if selected_model and "openrouter" not in self.provider_order:
            return {
                "success": False,
                "provider": None,
                "answer": None,
                "errors": {"openrouter": "OpenRouter is not enabled in AI_PROVIDER_ORDER."},
            }
        if getattr(self, "free_only", False):
            # Free-only mode is a strict policy boundary: only the explicitly
            # free OpenRouter route may be considered, regardless of preference.
            route_names = ["openrouter"] if "openrouter" in self.provider_order else []
        else:
            route_names = ["openrouter"] if selected_model else self._route_order(preferred_provider)
        for name in route_names:
            instance = self.providers.get(name)
            if instance is None:
                errors[name] = "Provider is not loaded."
                continue
            try:
                status = instance.get_status()
                if not status.get("available", False):
                    errors[name] = status.get("error") or "Provider is not configured."
                    continue
                answer = self.generate(
                    prompt,
                    name,
                    system_prompt=system_prompt,
                    selected_model=selected_model,
                )
                provider_status = instance.get_status()
                return {
                    "success": True,
                    "provider": name,
                    "answer": answer,
                    "provider_metadata": provider_status.get("last_response", {}),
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

    def generate_stream(
        self,
        prompt: str,
        preferred_provider: Optional[str] = None,
        system_prompt: Optional[str] = None,
        selected_model: Optional[str] = None,
    ):
        """Yield provider deltas; fail over only before any user-visible text is sent."""
        if not isinstance(prompt, str) or not prompt.strip():
            raise ValueError("Prompt cannot be empty.")
        if selected_model and "openrouter" not in self.provider_order:
            raise RuntimeError("OpenRouter is not enabled for explicit model selection.")

        if getattr(self, "free_only", False):
            # Never silently route a free-only request to Gemini or a custom
            # endpoint, even if a caller explicitly prefers that provider.
            route_names = ["openrouter"] if "openrouter" in self.provider_order else []
        else:
            route_names = (
                ["openrouter"]
                if selected_model
                else self._route_order(preferred_provider)
            )
        errors: Dict[str, str] = {}
        for name in route_names:
            instance = self.providers.get(name)
            if instance is None:
                errors[name] = "Provider is not loaded."
                continue
            try:
                status = instance.get_status()
                if not status.get("available", False):
                    errors[name] = status.get("error") or "Provider is not configured."
                    continue
                stream_method = getattr(instance, "generate_stream", None)
                if not callable(stream_method):
                    errors[name] = "Provider does not support token streaming."
                    continue

                emitted = False
                stream = (
                    stream_method(
                        prompt,
                        system_prompt=system_prompt,
                        model_override=selected_model,
                    )
                    if name == "openrouter"
                    else stream_method(prompt, system_prompt=system_prompt)
                )
                try:
                    for token in stream:
                        if isinstance(token, str) and token:
                            emitted = True
                            self.last_provider = name
                            yield token
                except Exception as exc:
                    errors[name] = str(exc)[:160]
                    if emitted:
                        raise RuntimeError(
                            f"{name} stream failed after partial output."
                        ) from exc
                    continue

                if emitted:
                    self.last_provider = name
                    return
                errors[name] = "Provider returned an empty stream."
            except Exception as exc:
                errors[name] = str(exc)[:160]
                if isinstance(exc, RuntimeError) and "after partial output" in str(exc):
                    raise

        raise RuntimeError(
            "No enabled AI provider could start a text stream: "
            + "; ".join(f"{name}: {reason}" for name, reason in errors.items())
        )

    def generate_parallel(
        self,
        prompt: str,
        providers: Optional[List[str]] = None,
        max_workers: int = 4,
    ) -> Dict[str, Any]:
        """Generate concurrently, restricted to the configured routing allow-list."""
        if not isinstance(prompt, str) or not prompt.strip():
            raise ValueError("Prompt cannot be empty.")
        requested = providers or list(self.provider_order)
        if self.free_only:
            requested = ["openrouter"]
        selected = list(dict.fromkeys(
            name.lower().strip()
            for name in requested
            if isinstance(name, str) and name.lower().strip() in self.provider_order
        ))
        selected = [name for name in selected if name in self.providers]
        if not selected:
            return {
                "success": False,
                "answers": {},
                "errors": {"router": "No enabled providers were configured."},
            }

        answers: Dict[str, str] = {}
        errors: Dict[str, str] = {}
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
        return {"success": bool(answers), "answers": answers, "errors": errors}

    def get_last_provider(self) -> Optional[str]:
        return self.last_provider
