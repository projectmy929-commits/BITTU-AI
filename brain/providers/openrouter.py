"""
BITTU AI - OpenRouter provider with a free-model failover.
Primary: Tencent Hy4 Flash free. Fallback: OpenRouter's free-model router.
"""
import os
from typing import Optional


class OpenRouterProvider:
    """OpenRouter chat provider. All configured routes must remain free."""

    BASE_URL = "https://openrouter.ai/api/v1"
    DEFAULT_MODEL = "tencent/hy4-flash:free"
    DEFAULT_FALLBACK_MODEL = "openrouter/free"

    def __init__(
        self,
        api_key: Optional[str] = None,
        model: Optional[str] = None,
        fallback_model: Optional[str] = None,
    ):
        self.api_key = api_key or os.getenv("OPENROUTER_API_KEY")
        self.model = (
            model or os.getenv("OPENROUTER_MODEL") or self.DEFAULT_MODEL
        ).strip()
        self.fallback_model = (
            fallback_model
            or os.getenv("OPENROUTER_FALLBACK_MODEL")
            or self.DEFAULT_FALLBACK_MODEL
        ).strip()
        self.client = None
        self.available = False
        self.last_error = None
        self.last_model = None
        self.last_response_metadata = {}

        self._validate_free_model(self.model, "primary")
        self._validate_free_model(self.fallback_model, "fallback")
        self._initialize()

    @staticmethod
    def _validate_free_model(model: str, role: str) -> None:
        """Do not allow a paid model to enter either OpenRouter route."""
        if model != "openrouter/free" and not model.endswith(":free"):
            raise ValueError(
                f"OpenRouter {role} model must be a verified free model "
                "(:free suffix or openrouter/free)."
            )

    @staticmethod
    def _extract_text_content(message) -> str:
        """Extract user-visible text from string or structured OpenAI content."""
        content = getattr(message, "content", None)
        if isinstance(content, str):
            return content.strip()
        if isinstance(content, list):
            parts = []
            for item in content:
                if isinstance(item, str):
                    text = item
                elif isinstance(item, dict):
                    text = item.get("text", "")
                else:
                    text = getattr(item, "text", "")
                if isinstance(text, str) and text.strip():
                    parts.append(text.strip())
            return "\n".join(parts).strip()
        return ""

    @staticmethod
    def _response_metadata(response, choice, message, requested_model, fallback_used):
        usage = getattr(response, "usage", None)
        details = getattr(usage, "completion_tokens_details", None)
        served_model = getattr(response, "model", None)
        return {
            "requested_model": requested_model,
            "served_model": (
                served_model.strip()
                if isinstance(served_model, str) and served_model.strip()
                else requested_model
            ),
            "fallback_used": bool(fallback_used),
            "finish_reason": str(getattr(choice, "finish_reason", None) or "unknown"),
            "prompt_tokens": getattr(usage, "prompt_tokens", None),
            "completion_tokens": getattr(usage, "completion_tokens", None),
            "reasoning_tokens": getattr(details, "reasoning_tokens", None),
            "content_chars": len(OpenRouterProvider._extract_text_content(message)),
            "refusal": bool(getattr(message, "refusal", None)),
        }

    @staticmethod
    def _read_timeout() -> float:
        try:
            return max(
                8.0,
                min(20.0, float(os.getenv("BITTU_OPENROUTER_TIMEOUT", "15"))),
            )
        except (TypeError, ValueError):
            return 15.0

    def _initialize(self):
        if not self.api_key:
            self.last_error = "OPENROUTER_API_KEY is not configured."
            return
        try:
            from openai import OpenAI

            self.client = OpenAI(
                api_key=self.api_key,
                base_url=self.BASE_URL,
                timeout=self._read_timeout(),
                max_retries=0,
            )
            self.available = True
            self.last_error = None
        except ImportError:
            self.last_error = "OpenAI SDK is missing. Install the openai package."
        except Exception as exc:
            self.last_error = type(exc).__name__

    def _request(self, model: str, messages: list, max_tokens: int):
        return self.client.chat.completions.create(
            model=model,
            messages=messages,
            max_tokens=max_tokens,
            extra_body={
                "reasoning": {
                    "effort": "none",
                    "exclude": True,
                }
            },
            stream=False,
        )

    def generate(
        self,
        prompt: str,
        system_prompt: Optional[str] = None,
        model_override: Optional[str] = None,
    ) -> str:
        """Use the selected free model, then the configured free-model router fallback."""
        if not self.available or self.client is None:
            raise RuntimeError(self.last_error or "OpenRouter is unavailable.")
        if not isinstance(prompt, str) or not prompt.strip():
            raise ValueError("Prompt cannot be empty.")

        messages = []
        if system_prompt and system_prompt.strip():
            messages.append({"role": "system", "content": system_prompt.strip()})
        messages.append({"role": "user", "content": prompt})

        primary_model = (model_override or self.model).strip()
        self._validate_free_model(primary_model, "selected")
        routes = [(primary_model, False, 384)]
        if self.fallback_model != primary_model:
            routes.append((self.fallback_model, True, 512))

        failures = []
        for requested_model, fallback_used, max_tokens in routes:
            try:
                response = self._request(requested_model, messages, max_tokens)
                choices = getattr(response, "choices", None) or []
                if not choices:
                    reason = "no_choices"
                    self.last_response_metadata = {
                        "requested_model": requested_model,
                        "fallback_used": fallback_used,
                        "finish_reason": reason,
                    }
                    failures.append(f"{requested_model}: no completion choices")
                    continue

                choice = choices[0]
                message = getattr(choice, "message", None)
                answer = self._extract_text_content(message) if message is not None else ""
                metadata = self._response_metadata(
                    response, choice, message, requested_model, fallback_used
                )
                self.last_response_metadata = metadata

                if answer:
                    self.last_model = metadata["served_model"]
                    self.last_error = None
                    return answer

                finish_reason = metadata["finish_reason"]
                if metadata["refusal"] or finish_reason in {"content_filter", "safety"}:
                    raise RuntimeError("OpenRouter refused this request.")
                failures.append(
                    f"{requested_model}: empty text (finish_reason={finish_reason})"
                )
                self.last_error = failures[-1]
            except RuntimeError as exc:
                if str(exc) == "OpenRouter refused this request.":
                    self.last_error = str(exc)
                    raise
                failures.append(f"{requested_model}: {str(exc)[:120]}")
                self.last_error = failures[-1]
            except Exception as exc:
                status_code = getattr(exc, "status_code", None)
                safe_reason = (
                    f"HTTP_{status_code}"
                    if isinstance(status_code, int)
                    else type(exc).__name__
                )
                failures.append(f"{requested_model}: {safe_reason}")
                self.last_error = failures[-1]
                if status_code in (401, 402, 403):
                    break

        raise RuntimeError("OpenRouter routes returned no usable text: " + "; ".join(failures))

    def generate_stream(
        self,
        prompt: str,
        system_prompt: Optional[str] = None,
        model_override: Optional[str] = None,
    ):
        """Yield text deltas from a free model; fall back only before the first delta."""
        if not self.available or self.client is None:
            raise RuntimeError(self.last_error or "OpenRouter is unavailable.")
        if not isinstance(prompt, str) or not prompt.strip():
            raise ValueError("Prompt cannot be empty.")

        messages = []
        if system_prompt and system_prompt.strip():
            messages.append({"role": "system", "content": system_prompt.strip()})
        messages.append({"role": "user", "content": prompt.strip()})

        primary_model = (model_override or self.model).strip()
        self._validate_free_model(primary_model, "selected")
        routes = [(primary_model, False, 384)]
        if not model_override and self.fallback_model != primary_model:
            routes.append((self.fallback_model, True, 512))

        failures = []
        for requested_model, fallback_used, max_tokens in routes:
            produced = False
            served_model = requested_model
            try:
                stream = self.client.chat.completions.create(
                    model=requested_model,
                    messages=messages,
                    max_tokens=max_tokens,
                    extra_body={
                        "reasoning": {
                            "effort": "none",
                            "exclude": True,
                        }
                    },
                    stream=True,
                )
                for chunk in stream:
                    chunk_model = getattr(chunk, "model", None)
                    if isinstance(chunk_model, str) and chunk_model.strip():
                        served_model = chunk_model.strip()
                    choices = getattr(chunk, "choices", None) or []
                    if not choices:
                        continue
                    delta = getattr(choices[0], "delta", None)
                    content = getattr(delta, "content", None) if delta is not None else None
                    if isinstance(content, str) and content:
                        produced = True
                        yield content

                if produced:
                    self.last_model = served_model
                    self.last_error = None
                    self.last_response_metadata = {
                        "requested_model": requested_model,
                        "served_model": served_model,
                        "fallback_used": bool(fallback_used),
                        "streaming": True,
                    }
                    return
                failures.append(f"{requested_model}: empty stream")
                self.last_error = failures[-1]
            except Exception as exc:
                status_code = getattr(exc, "status_code", None)
                safe_reason = f"HTTP_{status_code}" if isinstance(status_code, int) else type(exc).__name__
                failures.append(f"{requested_model}: {safe_reason}")
                self.last_error = failures[-1]
                if produced:
                    raise RuntimeError("OpenRouter stream failed after partial output.") from exc
                if status_code in (401, 402, 403):
                    break

        raise RuntimeError("OpenRouter stream routes returned no text: " + "; ".join(failures))

    def generate_image(
        self,
        prompt: str,
        image_data_url: str,
        system_prompt: Optional[str] = None,
    ) -> str:
        """Analyze a user-provided image through OpenRouter's free vision router only."""
        if not self.available or self.client is None:
            raise RuntimeError(self.last_error or "OpenRouter is unavailable.")
        if not isinstance(prompt, str) or not prompt.strip():
            raise ValueError("Prompt cannot be empty.")
        if not isinstance(image_data_url, str) or not image_data_url.startswith(
            "data:image/jpeg;base64,"
        ):
            raise ValueError("A validated JPEG data URL is required.")
        if len(image_data_url) > 6_000_000:
            raise ValueError("Image payload is too large.")

        messages = []
        if system_prompt and system_prompt.strip():
            messages.append({"role": "system", "content": system_prompt.strip()})
        messages.append({
            "role": "user",
            "content": [
                {"type": "text", "text": prompt.strip()},
                {
                    "type": "image_url",
                    "image_url": {"url": image_data_url},
                },
            ],
        })

        try:
            # The free router filters for image-understanding support and cannot
            # silently route this request to a paid model.
            response = self._request("openrouter/free", messages, 512)
            choices = getattr(response, "choices", None) or []
            if not choices:
                raise RuntimeError("OpenRouter vision returned no completion choices.")
            choice = choices[0]
            message = getattr(choice, "message", None)
            answer = self._extract_text_content(message) if message is not None else ""
            if not answer:
                raise RuntimeError("OpenRouter vision returned no visible text.")
            self.last_model = (
                str(getattr(response, "model", "") or "openrouter/free").strip()
            )
            self.last_error = None
            self.last_response_metadata = {
                "requested_model": "openrouter/free",
                "served_model": self.last_model,
                "fallback_used": False,
                "finish_reason": str(getattr(choice, "finish_reason", None) or "unknown"),
                "content_chars": len(answer),
                "vision": True,
            }
            return answer
        except Exception as exc:
            status_code = getattr(exc, "status_code", None)
            safe_reason = (
                f"HTTP_{status_code}"
                if isinstance(status_code, int)
                else type(exc).__name__
            )
            self.last_error = safe_reason
            raise RuntimeError(f"OpenRouter vision request failed ({safe_reason}).") from exc

    def get_status(self) -> dict:
        return {
            "provider": "OpenRouter",
            "model": self.model,
            "fallback_model": self.fallback_model,
            "last_model": self.last_model,
            "last_response": dict(self.last_response_metadata),
            "free_only": True,
            "vision_available": self.available,
            "vision_route": "openrouter/free",
            "available": self.available,
            "error": self.last_error,
        }
