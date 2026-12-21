"""
BITTU AI - API Server
Main communication layer between the app and AI brain.
"""

import os
import logging
import requests
from typing import Optional

from fastapi import FastAPI, HTTPException, Header, Request
from pydantic import BaseModel, Field

from brain.ai_brain import AIBrain
from backend.security import SecurityManager
from backend.session_manager import SessionManager
from backend.cloud_memory import CloudMemoryStore

logging.basicConfig(level=logging.INFO)
logger = logging.getLogger("BITTU_API")

app = FastAPI(
    title="BITTU AI API",
    description="Hybrid AI Assistant API",
    version="1.1.0",
)

API_SECRET = os.getenv("BITTU_API_SECRET", "")

security = SecurityManager()
ai_brain = AIBrain()
session_manager = SessionManager()
cloud_memory = CloudMemoryStore()


class ChatRequest(BaseModel):
    message: str = Field(..., min_length=1, max_length=10000)
    # Required: the app must send its profile-scoped random UUID session ID.
    session_id: str = Field(..., min_length=40, max_length=100)
    provider: Optional[str] = Field(default=None, max_length=50)
    memory_context: Optional[str] = Field(default="", max_length=4000)


class ChatResponse(BaseModel):
    success: bool
    answer: str
    provider: str
    session_id: str


def verify_api_key(api_key: Optional[str]) -> None:
    """Verify API key if authentication is configured."""

    if API_SECRET:
        try:
            security.validate_api_key(api_key)
        except PermissionError:
            raise HTTPException(
                status_code=401,
                detail="Invalid or missing API key."
            )


def get_client_id(request: Request) -> str:
    """Use the direct client address for rate limiting."""

    if request.client:
        return request.client.host

    return "unknown"


@app.get("/")
async def home():
    return {
        "name": "BITTU AI",
        "status": "running",
        "version": "1.1.0",
    }


@app.get("/health")
async def health():
    return {
        "status": "healthy",
        "service": "BITTU AI API",
    }


@app.get("/providers")
async def providers(
    x_api_key: Optional[str] = Header(default=None),
):
    verify_api_key(x_api_key)

    return {
        "providers": ai_brain.router.get_provider_status()
    }


@app.post("/chat", response_model=ChatResponse)
async def chat(
    request: ChatRequest,
    http_request: Request,
    x_api_key: Optional[str] = Header(default=None),
):
    # /chat is the public mobile-app endpoint. Never require a static secret
    # embedded in an APK because secrets inside Android packages are extractable.
    # Protect this endpoint with request validation and per-client rate limiting.
    client_id = get_client_id(http_request)

    if security.is_rate_limited(client_id):
        raise HTTPException(
            status_code=429,
            detail="Too many requests. Please try again later.",
        )

    message = request.message.strip()
    session_id = request.session_id.strip()

    if not security.validate_input(message):
        raise HTTPException(
            status_code=400,
            detail="Invalid message.",
        )

    if not security.validate_session_id(session_id):
        raise HTTPException(
            status_code=400,
            detail="Invalid session ID.",
        )

    try:
        if cloud_memory.enabled:
            try:
                conversation_history = cloud_memory.get_history(session_id, limit=12)
                incoming_memory = (request.memory_context or "").strip()
                if incoming_memory:
                    # Sync the app's profile-scoped local memory to cloud storage.
                    cloud_memory.save_memory(session_id, incoming_memory)
                    cloud_profile_memory = incoming_memory
                else:
                    # Restore cloud memory when the device has no local copy.
                    cloud_profile_memory = cloud_memory.get_memory(session_id)
            except requests.RequestException:
                logger.exception("Cloud memory read/write failed")
                raise HTTPException(status_code=503, detail="BITTU cloud memory is temporarily unavailable.")
        else:
            if session_manager.get_session(session_id) is None:
                session_manager.create_session(session_id=session_id)
            conversation_history = session_manager.get_history(session_id, limit=12)
            cloud_profile_memory = request.memory_context or ""

        merged_memory = cloud_profile_memory
        answer = ai_brain.ask(
            message,
            provider=request.provider,
            memory_context=merged_memory,
            conversation_history=conversation_history,
            persist_memory=False,
        )

        if not isinstance(answer, str) or not answer.strip():
            raise RuntimeError("AI returned an empty answer.")

        if cloud_memory.enabled:
            try:
                cloud_memory.append_message(session_id, "user", message)
                cloud_memory.append_message(session_id, "assistant", answer)
            except requests.RequestException:
                logger.exception("Cloud memory write failed")
                raise HTTPException(status_code=503, detail="BITTU could not save this conversation.")
        else:
            user_saved = session_manager.add_message(session_id, "user", message)
            assistant_saved = session_manager.add_message(session_id, "assistant", answer)
            if not user_saved or not assistant_saved:
                raise RuntimeError("Conversation history could not be saved.")

        last_result = ai_brain.last_result
        provider_name = last_result.get("provider") or "offline"

        return ChatResponse(
            success=bool(last_result.get("success", True)),
            answer=answer,
            provider=provider_name,
            session_id=session_id,
        )

    except HTTPException:
        raise

    except Exception:
        logger.exception("Chat request failed")
        raise HTTPException(
            status_code=500,
            detail="BITTU AI could not process the request.",
        )


@app.get("/status")
async def status(
    x_api_key: Optional[str] = Header(default=None),
):
    verify_api_key(x_api_key)

    return {
        "application": "BITTU AI",
        "status": "online",
        "version": "1.1.0",
        "ai": ai_brain.get_status(),
        "security": security.get_security_status(),
        "sessions": session_manager.get_status(),
        "cloud_memory": {"enabled": cloud_memory.enabled, "provider": "supabase" if cloud_memory.enabled else "in_memory_fallback"},
    }


if __name__ == "__main__":
    import uvicorn

    uvicorn.run(
        "backend.api_server:app",
        host="127.0.0.1",
        port=8000,
        reload=False,
    )
