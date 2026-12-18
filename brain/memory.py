
"""
BITTU AI - ADVANCED MEMORY SYSTEM v2
Persistent conversation memory using SQLite.

Features:
- Last 40 messages
- Conversation history
- Important facts
- Memory search
- Conversation summaries
- Memory statistics
- Backup and JSON export
- Clear and delete controls
"""

import sqlite3
import json
import shutil

from pathlib import Path
from datetime import datetime, timezone

from .config import DATABASE_PATH, MEMORY_LIMIT


class Memory:

    def __init__(self, limit=None, db_path=None):

        # 4x memory capacity: minimum 40 messages
        self.limit = max(40, limit or MEMORY_LIMIT)

        # Resolve database path from project root
        project_root = Path(__file__).resolve().parent.parent

        # Allow callers and tests to inject an isolated SQLite file.
        # Production keeps using the configured project database by default.
        configured_path = (
            Path(db_path).expanduser()
            if db_path is not None
            else Path(DATABASE_PATH).expanduser()
        )

        if configured_path.is_absolute():
            self.db_path = configured_path
        else:
            self.db_path = project_root / configured_path

        self.db_path.parent.mkdir(
            parents=True,
            exist_ok=True
        )

        self.setup()

    # --------------------------------
    # DATABASE CONNECTION
    # --------------------------------

    def connect(self):

        db = sqlite3.connect(
            self.db_path,
            timeout=15
        )

        db.row_factory = sqlite3.Row

        db.execute("PRAGMA foreign_keys = ON")

        return db

    def setup(self):

        with self.connect() as db:

            # Conversation messages
            db.execute("""
                CREATE TABLE IF NOT EXISTS messages (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    role TEXT NOT NULL,
                    content TEXT NOT NULL,
                    created_at TEXT NOT NULL
                )
            """)

            # Important saved information
            db.execute("""
                CREATE TABLE IF NOT EXISTS facts (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    category TEXT NOT NULL,
                    fact_key TEXT NOT NULL,
                    fact_value TEXT NOT NULL,
                    created_at TEXT NOT NULL,
                    updated_at TEXT NOT NULL,
                    UNIQUE(category, fact_key)
                )
            """)

            # Conversation summary
            db.execute("""
                CREATE TABLE IF NOT EXISTS summaries (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    content TEXT NOT NULL,
                    updated_at TEXT NOT NULL
                )
            """)

            db.execute("""
                CREATE INDEX IF NOT EXISTS idx_messages_role
                ON messages(role)
            """)

            db.execute("""
                CREATE INDEX IF NOT EXISTS idx_facts_category
                ON facts(category)
            """)

    # --------------------------------
    # MESSAGE MEMORY
    # --------------------------------

    def save(self, role, content):

        if role not in ("user", "assistant"):
            raise ValueError("Invalid message role")

        if not isinstance(content, str):
            raise TypeError("Message must be text")

        content = content.strip()

        if not content:
            return False

        now = datetime.now(timezone.utc).isoformat()

        with self.connect() as db:

            db.execute("""
                INSERT INTO messages (
                    role,
                    content,
                    created_at
                )
                VALUES (?, ?, ?)
            """, (role, content, now))

            # Keep latest messages only
            db.execute("""
                DELETE FROM messages
                WHERE id NOT IN (
                    SELECT id
                    FROM messages
                    ORDER BY id DESC
                    LIMIT ?
                )
            """, (self.limit,))

        return True

    def get_history(self, limit=None):

        count = limit or self.limit

        with self.connect() as db:

            rows = db.execute("""
                SELECT role, content, created_at
                FROM messages
                ORDER BY id DESC
                LIMIT ?
            """, (count,)).fetchall()

        return [
            {
                "role": row["role"],
                "content": row["content"]
            }
            for row in reversed(rows)
        ]

    def get_recent(self, count=10):

        return self.get_history(limit=count)

    def get_last_message(self):

        with self.connect() as db:

            row = db.execute("""
                SELECT role, content, created_at
                FROM messages
                ORDER BY id DESC
                LIMIT 1
            """).fetchone()

        if not row:
            return None

        return dict(row)

    # --------------------------------
    # SEARCH MEMORY
    # --------------------------------

    def search(self, keyword, limit=20):

        keyword = keyword.strip()

        if not keyword:
            return []

        with self.connect() as db:

            rows = db.execute("""
                SELECT id, role, content, created_at
                FROM messages
                WHERE content LIKE ?
                ORDER BY id DESC
                LIMIT ?
            """, (f"%{keyword}%", limit)).fetchall()

        return [dict(row) for row in rows]

    # --------------------------------
    # IMPORTANT FACT MEMORY
    # --------------------------------

    def save_fact(self, category, key, value):

        category = category.strip()
        key = key.strip()
        value = value.strip()

        if not category or not key or not value:
            raise ValueError(
                "Category, key and value are required"
            )

        now = datetime.now(timezone.utc).isoformat()

        with self.connect() as db:

            db.execute("""
                INSERT INTO facts (
                    category,
                    fact_key,
                    fact_value,
                    created_at,
                    updated_at
                )
                VALUES (?, ?, ?, ?, ?)

                ON CONFLICT(category, fact_key)
                DO UPDATE SET
                    fact_value = excluded.fact_value,
                    updated_at = excluded.updated_at
            """, (category, key, value, now, now))

        return True

    def get_facts(self, category=None):

        with self.connect() as db:

            if category:

                rows = db.execute("""
                    SELECT *
                    FROM facts
                    WHERE category = ?
                    ORDER BY id DESC
                """, (category,)).fetchall()

            else:

                rows = db.execute("""
                    SELECT *
                    FROM facts
                    ORDER BY id DESC
                """).fetchall()

        return [dict(row) for row in rows]

    def get_fact(self, category, key):

        with self.connect() as db:

            row = db.execute("""
                SELECT *
                FROM facts
                WHERE category = ?
                AND fact_key = ?
            """, (category, key)).fetchone()

        return dict(row) if row else None

    def delete_fact(self, category, key):

        with self.connect() as db:

            cursor = db.execute("""
                DELETE FROM facts
                WHERE category = ?
                AND fact_key = ?
            """, (category, key))

        return cursor.rowcount > 0

    # --------------------------------
    # CONVERSATION SUMMARY
    # --------------------------------

    def save_summary(self, summary):

        summary = summary.strip()

        if not summary:
            return False

        now = datetime.now(timezone.utc).isoformat()

        with self.connect() as db:

            db.execute("""
                DELETE FROM summaries
            """)

            db.execute("""
                INSERT INTO summaries (
                    content,
                    updated_at
                )
                VALUES (?, ?)
            """, (summary, now))

        return True

    def get_summary(self):

        with self.connect() as db:

            row = db.execute("""
                SELECT content
                FROM summaries
                ORDER BY id DESC
                LIMIT 1
            """).fetchone()

        return row["content"] if row else None

    # --------------------------------
    # MEMORY STATISTICS
    # --------------------------------

    def count(self):

        with self.connect() as db:

            result = db.execute("""
                SELECT COUNT(*)
                FROM messages
            """).fetchone()

        return result[0]

    def get_stats(self):

        with self.connect() as db:

            messages = db.execute("""
                SELECT COUNT(*)
                FROM messages
            """).fetchone()[0]

            facts = db.execute("""
                SELECT COUNT(*)
                FROM facts
            """).fetchone()[0]

            summaries = db.execute("""
                SELECT COUNT(*)
                FROM summaries
            """).fetchone()[0]

        return {
            "messages": messages,
            "facts": facts,
            "summaries": summaries,
            "message_limit": self.limit,
            "database": str(self.db_path)
        }

    # --------------------------------
    # DELETE CONTROLS
    # --------------------------------

    def clear_conversation(self):

        with self.connect() as db:

            db.execute("""
                DELETE FROM messages
            """)

        return True

    def clear_facts(self):

        with self.connect() as db:

            db.execute("""
                DELETE FROM facts
            """)

        return True

    def clear(self):

        # Compatibility with existing AIBrain
        # Clear all stored memory
        with self.connect() as db:

            db.execute("DELETE FROM messages")
            db.execute("DELETE FROM facts")
            db.execute("DELETE FROM summaries")

        return True

    # --------------------------------
    # JSON EXPORT
    # --------------------------------

    def export_json(self, output_path=None):

        data = {
            "app": "BITTU AI",
            "exported_at": datetime.now(
                timezone.utc
            ).isoformat(),
            "messages": self.get_history(
                limit=self.limit
            ),
            "facts": self.get_facts(),
            "summary": self.get_summary()
        }

        if output_path is None:

            output_path = (
                self.db_path.parent / "bittu_memory_export.json"
            )

        output_path = Path(output_path)

        output_path.parent.mkdir(
            parents=True,
            exist_ok=True
        )

        with open(
            output_path,
            "w",
            encoding="utf-8"
        ) as file:

            json.dump(
                data,
                file,
                ensure_ascii=False,
                indent=4
            )

        return str(output_path)

    # --------------------------------
    # DATABASE BACKUP
    # --------------------------------

    def backup(self, output_path=None):

        if output_path is None:

            timestamp = datetime.now(
                timezone.utc
            ).strftime("%Y%m%d_%H%M%S")

            output_path = (
                self.db_path.parent /
                f"bittu_backup_{timestamp}.db"
            )

        output_path = Path(output_path)

        output_path.parent.mkdir(
            parents=True,
            exist_ok=True
        )

        with self.connect() as source:

            with sqlite3.connect(output_path) as destination:

                source.backup(destination)

        return str(output_path)
