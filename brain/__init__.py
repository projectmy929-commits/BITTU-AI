"""
BITTU AI - Brain Package

Central entry point for the intelligence system.
Manages memory, offline intelligence, AI routing,
model management, answer comparison and debate engine.
"""

__version__ = "1.0.0"
__author__ = "BITTU AI"

# Package information
PACKAGE_NAME = "brain"

# Core modules
CORE_MODULES = [
    "config",
    "memory",
    "offline_brain",
    "ai_brain",
    "ai_router",
    "model_manager",
    "answer_comparator",
    "answer_merger",
    "debate_engine",
]

# AI operating modes
AI_MODES = {
    "offline": "Offline intelligence",
    "online": "Online AI intelligence",
    "hybrid": "Offline + Online intelligence",
}

DEFAULT_AI_MODE = "hybrid"

# Default intelligence settings
DEFAULT_SETTINGS = {
    "memory_enabled": True,
    "offline_enabled": True,
    "online_enabled": True,
    "multi_model_enabled": True,
    "answer_comparison": True,
    "answer_merging": True,
    "debate_mode": True,
}

__all__ = [
    "__version__",
    "__author__",
    "PACKAGE_NAME",
    "CORE_MODULES",
    "AI_MODES",
    "DEFAULT_AI_MODE",
    "DEFAULT_SETTINGS",
]
