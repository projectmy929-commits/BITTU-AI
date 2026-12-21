
"""
BITTU AI - AI Providers Registry

Central registry for supported AI providers.
"""

from .gemini import GeminiProvider
from .openai import OpenAIProvider
from .claude import ClaudeProvider
from .deepseek import DeepSeekProvider
from .grok import GrokProvider
from .groq import GroqProvider
from .openrouter import OpenRouterProvider
from .self_hosted import SelfHostedProvider
from .cloudflare_workers_ai import CloudflareWorkersAIProvider


PROVIDER_CLASSES = {
    "gemini": GeminiProvider,
    "openai": OpenAIProvider,
    "claude": ClaudeProvider,
    "deepseek": DeepSeekProvider,
    "grok": GrokProvider,
    "groq": GroqProvider,
    "openrouter": OpenRouterProvider,
    "self_hosted": SelfHostedProvider,
    "cloudflare": CloudflareWorkersAIProvider,
}


SUPPORTED_PROVIDERS = list(PROVIDER_CLASSES.keys())


def create_provider(name: str, **kwargs):
    """Create a provider using its registered name."""

    provider_name = name.strip().lower()

    provider_class = PROVIDER_CLASSES.get(provider_name)

    if provider_class is None:
        raise ValueError(
            f"Unsupported AI provider: {provider_name}"
        )

    return provider_class(**kwargs)


def get_provider_names():
    """Return all supported provider names."""

    return SUPPORTED_PROVIDERS.copy()


def get_all_provider_status():
    """Initialize providers and return their status."""

    statuses = {}

    for name, provider_class in PROVIDER_CLASSES.items():
        try:
            provider = provider_class()
            statuses[name] = provider.get_status()

        except Exception as exc:
            statuses[name] = {
                "provider": name,
                "available": False,
                "error": str(exc)
            }

    return statuses


__all__ = [
    "GeminiProvider",
    "OpenAIProvider",
    "ClaudeProvider",
    "DeepSeekProvider",
    "GrokProvider",
    "GroqProvider",
    "OpenRouterProvider",
    "SelfHostedProvider",
    "CloudflareWorkersAIProvider",
    "PROVIDER_CLASSES",
    "SUPPORTED_PROVIDERS",
    "create_provider",
    "get_provider_names",
    "get_all_provider_status",
]
