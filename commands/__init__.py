
"""
BITTU AI - Commands Package
Central registry for command modules.
"""

from .command_engine import CommandEngine
from .phone_control import PhoneControl
from .app_manager import AppManager
from .reminders import ReminderManager
from .web_search import WebSearch


__version__ = "1.0.0"

COMMAND_MODULES = [
    "command_engine",
    "phone_control",
    "app_manager",
    "reminders",
    "web_search",
]

__all__ = [
    "CommandEngine",
    "PhoneControl",
    "AppManager",
    "ReminderManager",
    "WebSearch",
    "COMMAND_MODULES",
]
