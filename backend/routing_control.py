"""Admin-controlled, persistent provider routing for BITTU AI.

Routing preferences live in the existing shared Valkey/Redis service. Provider
credentials remain server-side environment variables and are never accepted
from chat commands or returned to clients.
"""
from __future__ import annotations

import json
import re
from typing import Any, Optional

ROUTING_SETTINGS_KEY = "bittu:ai:routing:v1"

_PROVIDER_ALIASES = {
    "custom": ("custom", "owner model", "my model", "apna model"),
    "openrouter": ("openrouter", "open router"),
    "gemini": ("gemini", "google gemini"),
    "openai": ("openai", "open ai", "chatgpt api"),
    "claude": ("claude", "anthropic"),
    "deepseek": ("deepseek", "deep seek"),
    "grok": ("grok", "xai", "x ai"),
    "groq": ("groq",),
}
_PROVIDER_ENV_HINTS = {
    "custom": "BITTU_MODEL_BASE_URL + BITTU_MODEL_NAME (and BITTU_MODEL_API_KEY if required)",
    "openrouter": "OPENROUTER_API_KEY",
    "gemini": "GEMINI_API_KEY",
    "openai": "OPENAI_API_KEY",
    "claude": "ANTHROPIC_API_KEY",
    "deepseek": "DEEPSEEK_API_KEY",
    "grok": "XAI_API_KEY",
    "groq": "GROQ_API_KEY",
}


def _normalize(value: str) -> str:
    return re.sub(r"[^\w\u0900-\u097F]+", " ", (value or "").casefold()).strip()


def _find_provider(text: str) -> Optional[str]:
    normalized = _normalize(text)
    for provider, aliases in _PROVIDER_ALIASES.items():
        for alias in aliases:
            candidate = _normalize(alias)
            if re.search(rf"(?<!\w){re.escape(candidate)}(?!\w)", normalized):
                return provider
    return None


def _is_status_request(text: str) -> bool:
    normalized = _normalize(text)
    markers = (
        "provider status", "providers status", "provider list", "providers list",
        "list providers", "show providers", "all providers", "routing status", "routing settings", "which provider active",
        "kaun kaun se provider", "kaun se provider", "provider batao",
        "providers batao", "provider ka status",
    )
    return any(marker in normalized for marker in markers)


def _routing_command_kind(text: str) -> Optional[tuple[str, Optional[str], Optional[bool]]]:
    normalized = _normalize(text)
    provider = _find_provider(normalized)

    if any(marker in normalized for marker in (
        "auto routing", "automatic routing", "smart routing", "auto route", "self route", "auto choose",
    )):
        auto_off = any(marker in normalized for marker in ("disable", "band", "बंद"))
        auto_on = any(marker in normalized for marker in ("enable", "chalu", "start", "चालू"))
        if auto_off or re.search(r"\boff\b", normalized):
            return ("auto", None, False)
        if auto_on or re.search(r"\bon\b", normalized):
            return ("auto", None, True)

    if provider:
        wants_off = any(marker in normalized for marker in (
            "disable", "deactivate", "turn off", "remove", "band karo",
            "band kar do", "mat use", "hata do", "band karo", "हटा दो", "बंद करो",
        )) or bool(re.search(r"\boff\b", normalized))
        wants_on = any(marker in normalized for marker in (
            "enable", "activate", "turn on", "chalu", "shuru",
            "चालू करो", "चालू कर दो",
        )) or bool(re.search(r"\bon\b", normalized))
        wants_default = any(marker in normalized for marker in (
            "default", "primary", "first", "prefer", "use", "select",
            "choose", "switch", "change", "make", "pehle", "इस्तेमाल करो", "use karo", "डिफ़ॉल्ट", "पहले", "बनाओ",
        ))
        if wants_off:
            return ("disable", provider, None)
        if wants_default:
            return ("default", provider, None)
        if wants_on:
            return ("enable", provider, None)

    return None


def load_saved_routing(router: Any, redis_client: Any) -> bool:
    """Apply the last administrator-approved configuration, if present."""
    if redis_client is None:
        return False
    try:
        raw = redis_client.get(ROUTING_SETTINGS_KEY)
        if not raw:
            return False
        saved = json.loads(raw)
        if not isinstance(saved, dict):
            return False
        provider_order = saved.get("provider_order")
        if not isinstance(provider_order, list):
            return False
        # Existing saved settings predate the Gemini fallback. Bootstrap Gemini
        # only when it is genuinely ready and no admin has explicitly managed
        # the provider allow-list. New explicit admin choices remain authoritative.
        managed = bool(saved.get("provider_order_managed", False))
        auto_gemini = os.getenv("BITTU_GEMINI_AUTO_FALLBACK", "true").strip().lower() not in {
            "0", "false", "off", "no"
        }
        gemini_status = (router.get_provider_status().get("gemini") or {})
        if (
            not managed
            and auto_gemini
            and gemini_status.get("available", False)
            and "gemini" not in provider_order
        ):
            provider_order = [*provider_order, "gemini"]
        router.configure_routing(
            provider_order=provider_order,
            default_provider=saved.get("default_provider"),
            auto_route=saved.get("auto_route", True),
        )
        return True
    except Exception:
        # Invalid or unavailable persisted settings must never prevent startup.
        return False


def _save_routing(router: Any, redis_client: Any, order: list[str],
                  default_provider: str, auto_route: bool) -> bool:
    if redis_client is None:
        return False
    payload = {
        "provider_order": order,
        "default_provider": default_provider,
        "auto_route": bool(auto_route),
        "provider_order_managed": True,
    }
    previous = router.get_routing_status()
    try:
        # Validate/apply in memory before writing a setting that must survive restart.
        router.configure_routing(
            provider_order=order,
            default_provider=default_provider,
            auto_route=auto_route,
        )
        saved = redis_client.set(
            ROUTING_SETTINGS_KEY,
            json.dumps(payload, separators=(",", ":")),
        )
        if saved is False:
            raise RuntimeError("Routing settings store rejected the write.")
        return True
    except Exception:
        # A failed durable write must not leave an unpersisted live-only change.
        try:
            router.configure_routing(
                provider_order=previous.get("provider_order"),
                default_provider=previous.get("default_provider"),
                auto_route=previous.get("auto_route", True),
            )
        except Exception:
            pass
        return False


def _status_answer(router: Any) -> str:
    routing = router.get_routing_status()
    statuses = router.get_provider_status()
    enabled = set(routing.get("provider_order") or [])
    lines = [
        "BITTU provider status:",
        f"Auto routing: {'ON' if routing.get('auto_route', True) else 'OFF'}",
        f"Default: {routing.get('default_provider') or 'none'}",
        "Enabled order: " + (", ".join(routing.get("provider_order") or []) or "none"),
    ]
    for name, status in statuses.items():
        if name == "hapi":
            continue
        configured = bool(status.get("available"))
        state = "ready" if configured else "not configured / unavailable"
        route = "enabled" if name in enabled else "disabled"
        lines.append(f"- {name}: {state}; routing {route}")
    lines.append("API keys are kept on the server and are not shown here.")
    return "\n".join(lines)


def handle_routing_command(
    message: str,
    router: Any,
    is_admin: bool,
    redis_client: Any,
) -> Optional[str]:
    """Handle explicit provider/routing commands; return None for normal chat."""
    text = _normalize(message)
    if _is_status_request(text):
        return _status_answer(router)

    command = _routing_command_kind(text)
    if command is None:
        return None
    if not is_admin:
        return "Provider/routing settings badalne ke liye BITTU ka verified Admin access chahiye. Status dekhna sabhi signed-in users ke liye available hai."

    kind, provider, auto_value = command
    current = router.get_routing_status()
    order = list(current.get("provider_order") or [])
    default_provider = str(current.get("default_provider") or (order[0] if order else ""))
    auto_route = bool(current.get("auto_route", True))

    if kind == "auto":
        auto_route = bool(auto_value)
        success = _save_routing(router, redis_client, order, default_provider, auto_route)
        if not success:
            return "Routing setting save nahi hui: shared Valkey/Redis storage unavailable hai. Koi live setting change nahi ki."
        return f"BITTU automatic ready-provider routing {'ON' if auto_route else 'OFF'} kar diya. Enabled providers ke beech fallback configured order ke hisaab se chalega."

    if not provider:
        return None
    statuses = router.get_provider_status()
    provider_status = statuses.get(provider) or {}
    if kind == "enable":
        if provider in order:
            return f"{provider} pehle se routing ke liye enabled hai."
        if not provider_status.get("available", False):
            hint = _PROVIDER_ENV_HINTS.get(provider, "server-side provider credentials")
            return f"{provider} abhi configured/ready nahi hai. Render ke server environment mein {hint} set karna hoga. BITTU API key khud generate ya invent nahi kar sakta."
        order.append(provider)
        if not default_provider or default_provider not in order:
            default_provider = provider
        success_text = f"{provider} routing mein enable ho gaya. Current default {default_provider} hai; ready enabled provider aur fallback order use karega."
    elif kind == "disable":
        if provider not in order:
            return f"{provider} already disabled hai."
        remaining = [name for name in order if name != provider]
        if not remaining:
            return "Kam se kam ek provider enabled rehna chahiye. Pehle doosra provider enable karo."
        order = remaining
        if default_provider == provider:
            default_provider = order[0]
        success_text = f"{provider} routing se disable ho gaya. Naya default {default_provider} hai."
    else:  # default provider
        if provider not in order:
            return f"{provider} abhi enabled nahi hai. Pehle 'Bittu {provider} enable karo' bolo."
        if not provider_status.get("available", False):
            return f"{provider} enabled hai, lekin abhi ready nahi hai. Server provider credentials/configuration check karo."
        default_provider = provider
        success_text = f"{provider} ko BITTU ka default provider set kar diya."

    if not _save_routing(router, redis_client, order, default_provider, auto_route):
        return "Routing setting save nahi hui: shared Valkey/Redis storage unavailable hai. Koi live setting change nahi ki."
    return success_text
