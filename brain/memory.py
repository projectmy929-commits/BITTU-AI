import sqlite3
from pathlib import Path

from config import DATABASE_PATH, MEMORY_LIMIT


class Memory:

    def __init__(self):
        # Database folder automatically create hoga
        self.db_path = Path(__file__).resolve().parent.parent / DATABASE_PATH

        self.db_path.parent.mkdir(
            parents=True,
            exist_ok=True
        )

        self.setup()

    def connect(self):
        return sqlite3.connect(self.db_path)

    def setup(self):
        with self.connect() as db:
            db.execute("""
                CREATE TABLE IF NOT EXISTS messages (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    role TEXT NOT NULL,
                    content TEXT NOT NULL,
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
                )
            """)

    def save(self, role, content):
        if role not in ("user", "assistant"):
            raise ValueError("Invalid message role")

        with self.connect() as db:
            db.execute(
                """
                INSERT INTO messages (role, content)
                VALUES (?, ?)
                """,
                (role, content)
            )

            # Sirf last 10 messages rakho
            db.execute("""
                DELETE FROM messages
                WHERE id NOT IN (
                    SELECT id
                    FROM messages
                    ORDER BY id DESC
                    LIMIT ?
                )
            """, (MEMORY_LIMIT,))

    def get_history(self):
        with self.connect() as db:
            rows = db.execute("""
                SELECT role, content
                FROM messages
                ORDER BY id DESC
                LIMIT ?
            """, (MEMORY_LIMIT,)).fetchall()

        return [
            {
                "role": role,
                "content": content
            }
            for role, content in reversed(rows)
        ]

    def clear(self):
        with self.connect() as db:
            db.execute("DELETE FROM messages")

    def count(self):
        with self.connect() as db:
            result = db.execute(
                "SELECT COUNT(*) FROM messages"
            ).fetchone()

        return result[0]
