import os

# BITTU AI Configuration

APP_NAME = "BITTU AI"
APP_VERSION = "1.0.0"

# Hybrid AI settings
AI_MODE = "hybrid"
MEMORY_LIMIT = 10

# Gemini API settings
GEMINI_API_KEY = os.getenv("GEMINI_API_KEY", "")
GEMINI_MODEL = os.getenv(
    "GEMINI_MODEL",
    "gemini-3.8-flash"
)

# Local memory database
DATABASE_PATH = "data/bittu_memory.db"

# AI personality
SYSTEM_PROMPT = """
Tum BITTU ho, ek helpful personal AI assistant.

Rules:
1. User ki language mirror karo.
2. Hindi aur Hinglish naturally bolo.
3. Simple aur clear jawab do.
4. Pichhli conversation ka context samjho.
5. Pata nahi ho to guess mat karo.
6. User ke phone par action karne ka
   jhootha dawa mat karo.
7. Private information secure rakho.
8. Normal questions ke concise jawab do.
"""
