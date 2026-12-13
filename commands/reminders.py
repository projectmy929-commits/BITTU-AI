
"""
BITTU AI - Reminder Manager
Creates, stores and manages reminders.
"""

import json
import logging
import os
import threading
import uuid

from datetime import datetime, timedelta
from typing import Optional, Dict, Any


logger = logging.getLogger("BITTU.REMINDERS")


class ReminderManager:

    def __init__(self, storage_path="data/reminders.json"):
        self.storage_path = storage_path
        self.reminders = []
        self._lock = threading.Lock()

        self._load()

    def _ensure_directory(self):
        directory = os.path.dirname(self.storage_path)

        if directory:
            os.makedirs(directory, exist_ok=True)

    def _load(self):
        """Load saved reminders."""

        try:
            self._ensure_directory()

            if not os.path.exists(self.storage_path):
                return

            with open(self.storage_path, "r", encoding="utf-8") as file:
                data = json.load(file)

            if isinstance(data, list):
                self.reminders = data

        except Exception as exc:
            logger.error("Reminder loading failed: %s", exc)
            self.reminders = []

    def _save(self):
        """Save reminders safely."""

        try:
            self._ensure_directory()

            temporary_path = self.storage_path + ".tmp"

            with open(temporary_path, "w", encoding="utf-8") as file:
                json.dump(
                    self.reminders,
                    file,
                    ensure_ascii=False,
                    indent=4
                )

            os.replace(temporary_path, self.storage_path)
            return True

        except Exception as exc:
            logger.error("Reminder saving failed: %s", exc)
            return False

    def add_reminder(
        self,
        message: str,
        reminder_time: str
    ) -> Dict[str, Any]:
        """Create a reminder using ISO datetime."""

        if not isinstance(message, str) or not message.strip():
            return {
                "success": False,
                "error": "Reminder message is required."
            }

        try:
            parsed_time = datetime.fromisoformat(reminder_time)

        except (ValueError, TypeError):
            return {
                "success": False,
                "error": "Invalid date/time. Use ISO format."
            }

        if parsed_time <= datetime.now():
            return {
                "success": False,
                "error": "Reminder time must be in the future."
            }

        reminder = {
            "id": str(uuid.uuid4()),
            "message": message.strip(),
            "time": parsed_time.isoformat(),
            "created_at": datetime.now().isoformat(),
            "completed": False,
            "active": True
        }

        with self._lock:
            self.reminders.append(reminder)

            if not self._save():
                self.reminders.remove(reminder)

                return {
                    "success": False,
                    "error": "Could not save reminder."
                }

        return {
            "success": True,
            "reminder": reminder
        }

    def add_after(
        self,
        message: str,
        minutes: int
    ) -> Dict[str, Any]:
        """Create a reminder after a number of minutes."""

        try:
            minutes = int(minutes)

            if minutes <= 0:
                raise ValueError

        except (ValueError, TypeError):
            return {
                "success": False,
                "error": "Minutes must be a positive number."
            }

        reminder_time = datetime.now() + timedelta(minutes=minutes)

        return self.add_reminder(
            message,
            reminder_time.isoformat()
        )

    def get_reminders(self, include_completed=False):
        """Return saved reminders."""

        with self._lock:
            return [
                reminder.copy()
                for reminder in self.reminders
                if include_completed or not reminder["completed"]
            ]

    def get_due_reminders(self):
        """Find reminders whose time has arrived."""

        now = datetime.now()

        with self._lock:
            return [
                reminder.copy()
                for reminder in self.reminders
                if (
                    reminder["active"]
                    and not reminder["completed"]
                    and datetime.fromisoformat(reminder["time"]) <= now
                )
            ]

    def complete_reminder(self, reminder_id: str):
        """Mark a reminder as completed."""

        with self._lock:
            for reminder in self.reminders:
                if reminder["id"] == reminder_id:
                    reminder["completed"] = True
                    reminder["active"] = False

                    if self._save():
                        return True

                    reminder["completed"] = False
                    reminder["active"] = True
                    return False

        return False

    def delete_reminder(self, reminder_id: str):
        """Delete a reminder."""

        with self._lock:
            original = self.reminders.copy()

            self.reminders = [
                reminder for reminder in self.reminders
                if reminder["id"] != reminder_id
            ]

            if len(original) == len(self.reminders):
                return False

            if self._save():
                return True

            self.reminders = original
            return False

    def clear_completed(self):
        """Remove completed reminders."""

        with self._lock:
            original = self.reminders.copy()

            self.reminders = [
                reminder for reminder in self.reminders
                if not reminder["completed"]
            ]

            if self._save():
                return True

            self.reminders = original
            return False

    def get_status(self):
        with self._lock:
            return {
                "total": len(self.reminders),
                "pending": sum(
                    1 for r in self.reminders
                    if not r["completed"]
                ),
                "completed": sum(
                    1 for r in self.reminders
                    if r["completed"]
                )
            }
