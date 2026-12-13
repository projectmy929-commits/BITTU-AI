
"""
BITTU AI - API Server
Main communication layer between the app and AI brain.
"""

import os
import logging
from typing import Optional

from fastapi import FastAPI, HTTPException, Header
from pydantic import BaseModel, Field

from brain.ai_router import AIRouter
from brain.ai_brain import AIBrain

# Logging
logging.basicConfig(level=logging.INFO)
logger = logging.getLogger("BITTU_API")

# Application
app = FastAPI(
    title="BITTU AI API",
    description="Hybrid AI Assistant API",
    version="1.0.0",
)

# API configuration
API_SECRET = os.getenv("BITTU_API_SECRET", "")

# AI components
router = AIRouter()
ai_brain = AIBrain()


class ChatRequest(BaseModel):
    message: str = Field(
        ...,
        min_length=1,
        max_length=10000
    )
    session_id: Optional[str] = Field(
        default="default",
        max_length=100
    )
    provider: Optional[str] = None


class ChatResponse(BaseModel):
    success: bool
    answer: str
    provider: str
    session_id: str


def verify_api_key(api_key: Optional[str]) -> None:
    """Verify API key when server authentication is enabled."""

    if API_SECRET and api_key != API_SECRET:
        raise HTTPException(
            status_code=401,
            detail="Invalid API key."
        )


@app.get("/")
async def home():
    return {
        "name": "BITTU AI",
        "status": "running",
        "version": "1.0.0"
    }


@app.get("/health")
async def health():
    return {
        "status": "healthy",
        "service": "BITTU AI API"
    }


@app.get("/providers")
async def providers(x_api_key: Optional[str] = Header(default=None)):
    verify_api_key(x_api_key)

    return {
        "providers": router.get_provider_status()
    }


@app.post("/chat", response_model=ChatResponse)
async def chat(
    request: ChatRequest,
    x_api_key: Optional[str] = Header(default=None)
):
    verify_api_key(x_api_key)

    message = request.message.strip()
    session_id = (request.session_id or "default").strip()

    if not message:
        raise HTTPException(
            status_code=400,
            detail="Message cannot be empty."
        )

    try:
        # Use the central AI brain.
        result = ai_brain.ask(message)

        if isinstance(result, dict):
            answer = result.get("answer", "")
            provider = result.get("provider", "hybrid")
        else:
            answer = str(result)
            provider = "hybrid"

        if not answer:
            raise RuntimeError("AI returned an empty answer.")

        return ChatResponse(
            success=True,
            answer=answer,
            provider=provider,
            session_id=session_id
        )

    except Exception as exc:
        logger.exception("Chat request failed")

        raise HTTPException(
            status_code=500,
            detail="BITTU AI could not process the request."
        ) from exc


@app.get("/status")
async def status():
    return {
        "application": "BITTU AI",
        "status": "online",
        "ai_mode": "hybrid",
        "version": "1.0.0"
    }


if __name__ == "__main__":
    import uvicorn

    uvicorn.run(
        "backend.api_server:app",
        host="127.0.0.1",
        port=8000,
        reload=False
    )
