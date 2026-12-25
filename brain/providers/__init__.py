"""
BITTU AI - AI Providers Registry
"""
from .custom import CustomProvider
from .hapi import HAPIProvider
from .gemini import GeminiProvider
from .openai import OpenAIProvider
from .claude import ClaudeProvider
from .deepseek import DeepSeekProvider
from .grok import GrokProvider
from .groq import GroqProvider
from .openrouter import OpenRouterProvider


PROVIDER_CLASSES = {
    "hapi": HAPIProvider,
    "custom": CustomProvider,
    "gemini": GeminiProvider,
    "openai": OpenAIProvider,
    "claude": ClaudeProvider,
    "deepseek": DeepSeekProvider,
    "grok": GrokProvider,
    "groq": GroqProvider,
    "openrouter": OpenRouterProvider,
}

SUPPORTED_PROVIDERS = list(PROVIDER_CLASSES.keys())


def create_provider(name: str, **kwargs):
    """Create a provider using its registered name."""
    provider_name = name.strip().lower()
    provider_class = PROVIDER_CLASSES.get(provider_name)
    if provider_class is None:
        raise ValueError(f"Unsupported AI provider: {provider_name}")
    return provider_class(**kwargs)


def get_provider_names():
    """Return all supported provider names."""
    return SUPPORTED_PROVIDERS.copy()


def get_all_provider_status():
    """Initialize providers and return their status."""
    statuses = {}
    for name, provider_class in PROVIDER_CLASSES.items():
        try:
            statuses[name] = provider_class().get_status()
        except Exception as exc:
            statuses[name] = {
                "provider": name,
                "available": False,
                "error": type(exc).__name__,
            }
    return statuses


__all__ = [
    "HAPIProvider",
    "CustomProvider",
    "GeminiProvider",
    "OpenAIProvider",
    "ClaudeProvider",
    "DeepSeekProvider",
    "GrokProvider",
    "GroqProvider",
    "OpenRouterProvider",
    "PROVIDER_CLASSES",
    "SUPPORTED_PROVIDERS",
    "create_provider",
    "get_provider_names",
    "get_all_provider_status",
]
