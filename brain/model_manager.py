
"""
BITTU AI - Model Manager
Version: 1.0.0

Responsibilities:
- Manage AI models
- Register multiple models
- Select active models
- Provider-based model selection
- Model availability tracking
- Automatic fallback selection
- Model configuration
- Runtime model switching
"""

import logging
from threading import RLock
from typing import Optional, Dict, Any


logger = logging.getLogger("BITTU.ModelManager")


class ModelManager:
    """Central manager for all AI models."""

    def __init__(self):

        self.models: Dict[str, Dict[str, Any]] = {}

        self.active_model: Optional[str] = None

        self.default_model: Optional[str] = None

        self.lock = RLock()

        self.settings = {
            "auto_fallback": True,
            "prefer_enabled_models": True,
            "max_output_tokens": 2048,
            "temperature": 0.7,
        }

        logger.info("BITTU Model Manager initialized.")

    # ----------------------------------
    # MODEL REGISTRATION
    # ----------------------------------

    def register_model(
        self,
        model_id: str,
        provider: str,
        display_name: Optional[str] = None,
        enabled: bool = True,
        **metadata
    ) -> bool:

        model_id = model_id.strip()
        provider = provider.strip().lower()

        if not model_id or not provider:
            return False

        with self.lock:

            self.models[model_id] = {
                "model_id": model_id,
                "provider": provider,
                "display_name": (
                    display_name or model_id
                ),
                "enabled": bool(enabled),
                "available": bool(enabled),
                "metadata": metadata,
            }

            if self.default_model is None:
                self.default_model = model_id

            if self.active_model is None and enabled:
                self.active_model = model_id

        logger.info("Model registered: %s", model_id)

        return True

    def unregister_model(self, model_id: str) -> bool:

        with self.lock:

            if model_id not in self.models:
                return False

            del self.models[model_id]

            if self.active_model == model_id:
                self.active_model = None

            if self.default_model == model_id:
                self.default_model = next(
                    iter(self.models), None
                )

        return True

    # ----------------------------------
    # MODEL SELECTION
    # ----------------------------------

    def set_active_model(self, model_id: str) -> bool:

        with self.lock:

            model = self.models.get(model_id)

            if not model:
                return False

            if not model["enabled"] or not model["available"]:
                return False

            self.active_model = model_id

        logger.info("Active model: %s", model_id)

        return True

    def set_default_model(self, model_id: str) -> bool:

        with self.lock:

            model = self.models.get(model_id)

            if not model:
                return False

            if not model["enabled"] or not model["available"]:
                return False

            self.default_model = model_id

        return True

    def get_active_model(self):

        with self.lock:

            if self.active_model:
                return self.models.get(self.active_model)

            return None

    def get_default_model(self):

        with self.lock:

            if self.default_model:
                return self.models.get(self.default_model)

            return None

    # ----------------------------------
    # PROVIDER MANAGEMENT
    # ----------------------------------

    def get_models_by_provider(self, provider: str):

        provider = provider.lower().strip()

        with self.lock:

            return [
                model.copy()
                for model in self.models.values()
                if model["provider"] == provider
            ]

    def get_available_models(self):

        with self.lock:

            return [
                model.copy()
                for model in self.models.values()
                if model["enabled"] and model["available"]
            ]

    def get_enabled_models(self):

        with self.lock:

            return [
                model.copy()
                for model in self.models.values()
                if model["enabled"]
            ]

    # ----------------------------------
    # AVAILABILITY
    # ----------------------------------

    def set_model_availability(
        self,
        model_id: str,
        available: bool
    ) -> bool:

        with self.lock:

            model = self.models.get(model_id)

            if not model:
                return False

            model["available"] = bool(available)

            if not available and self.active_model == model_id:
                self.active_model = None

        return True

    def enable_model(self, model_id: str) -> bool:

        with self.lock:

            model = self.models.get(model_id)

            if not model:
                return False

            model["enabled"] = True
            model["available"] = True

        return True

    def disable_model(self, model_id: str) -> bool:

        with self.lock:

            model = self.models.get(model_id)

            if not model:
                return False

            model["enabled"] = False
            model["available"] = False

            if self.active_model == model_id:
                self.active_model = None

        return True

    # ----------------------------------
    # AUTOMATIC FALLBACK
    # ----------------------------------

    def get_fallback_model(
        self,
        exclude=None
    ):

        exclude = set(exclude or [])

        with self.lock:

            for model_id, model in self.models.items():

                if model_id in exclude:
                    continue

                if model["enabled"] and model["available"]:
                    return model.copy()

        return None

    def select_model(
        self,
        provider: Optional[str] = None
    ):

        with self.lock:

            # Preferred provider
            if provider:

                provider = provider.lower().strip()

                for model in self.models.values():

                    if (
                        model["provider"] == provider
                        and model["enabled"]
                        and model["available"]
                    ):
                        return model.copy()

            # Active model
            if self.active_model:

                model = self.models.get(self.active_model)

                if model and model["enabled"] and model["available"]:
                    return model.copy()

            # Default model
            if self.default_model:

                model = self.models.get(self.default_model)

                if model and model["enabled"] and model["available"]:
                    return model.copy()

            # Automatic fallback
            if self.settings["auto_fallback"]:

                for model in self.models.values():

                    if model["enabled"] and model["available"]:
                        return model.copy()

        return None

    # ----------------------------------
    # MODEL SETTINGS
    # ----------------------------------

    def update_settings(self, **kwargs):

        allowed = {
            "auto_fallback",
            "prefer_enabled_models",
            "max_output_tokens",
            "temperature",
        }

        with self.lock:

            for key, value in kwargs.items():

                if key not in allowed:
                    continue

                if key in {
                    "auto_fallback",
                    "prefer_enabled_models",
                }:
                    if not isinstance(value, bool):
                        continue

                elif key == "max_output_tokens":

                    if (
                        not isinstance(value, int)
                        or isinstance(value, bool)
                        or value < 1
                    ):
                        continue

                elif key == "temperature":

                    if (
                        not isinstance(value, (int, float))
                        or isinstance(value, bool)
                        or not 0 <= value <= 2
                    ):
                        continue

                self.settings[key] = value

        return self.settings.copy()

    def get_settings(self):

        with self.lock:
            return self.settings.copy()

    # ----------------------------------
    # MODEL INFORMATION
    # ----------------------------------

    def get_model(self, model_id: str):

        with self.lock:

            model = self.models.get(model_id)

            return model.copy() if model else None

    def get_status(self):

        with self.lock:

            return {
                "total_models": len(self.models),
                "active_model": self.active_model,
                "default_model": self.default_model,
                "available_models": len([
                    m for m in self.models.values()
                    if m["enabled"] and m["available"]
                ]),
                "models": [
                    model.copy()
                    for model in self.models.values()
                ],
                "settings": self.settings.copy(),
            }

    def clear_models(self):

        with self.lock:

            self.models.clear()
            self.active_model = None
            self.default_model = None

        return True


# --------------------------------------
# STANDALONE TEST
# --------------------------------------

if __name__ == "__main__":

    logging.basicConfig(level=logging.INFO)

    manager = ModelManager()

    # Example model registrations
    manager.register_model(
        "gemini",
        "gemini",
        "Google Gemini"
    )

    manager.register_model(
        "chatgpt",
        "openai",
        "OpenAI ChatGPT"
    )

    manager.register_model(
        "deepseek",
        "deepseek",
        "DeepSeek"
    )

    print("\n===== BITTU MODEL MANAGER =====")

    print("Available models:")

    for model in manager.get_available_models():
        print(
            model["display_name"],
            "-",
            model["provider"]
        )

    print("\nActive model:")
    print(manager.get_active_model())

    print("\nSystem status:")
    print(manager.get_status())
