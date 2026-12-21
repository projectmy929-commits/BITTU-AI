"""
BITTU AI API: authenticated chat, secure cloud memory and idempotent turns.
"""

import base64
import binascii
import logging
import os
import uuid
from typing import Optional

import requests
from fastapi import FastAPI, Header, HTTPException, Request
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel, Field

from backend.agent_engine import AgentEngine
from backend.cloud_memory import CloudMemoryStore
from backend.compute_engine import ComputeEngine
from backend.pdf_engine import PDFEngine, PDFExtractionError
from backend.security import SecurityManager
from backend.vision_engine import VisionEngine
from brain.ai_brain import AIBrain

logging.basicConfig(level=logging.INFO)
logger = logging.getLogger("BITTU_API")

app = FastAPI(
    title="BITTU AI API",
    description="Authenticated Hindi and English AI assistant API",
    version="1.2.0",
)

# Browser access is denied by default until the exact production web origin is configured.
_allowed_origins = [
    origin.strip().rstrip("/")
    for origin in os.getenv("CORS_ALLOWED_ORIGINS", "").split(",")
    if origin.strip()
]
if _allowed_origins:
    app.add_middleware(
        CORSMiddleware,
        allow_origins=_allowed_origins,
        allow_credentials=False,
        allow_methods=["GET", "POST", "PUT", "DELETE", "OPTIONS"],
        allow_headers=["Authorization", "Content-Type", "Accept"],
        max_age=600,
    )

security = SecurityManager()
# The default preserves the currently deployed OpenRouter route. A repository
# owner may switch to self_hosted through Render environment variables.
_default_ai_provider = os.getenv("AI_DEFAULT_PROVIDER", "openrouter").strip().lower()
ai_brain = AIBrain(default_provider=_default_ai_provider, ai_mode="online")
cloud_memory = CloudMemoryStore()
compute_engine = ComputeEngine()
pdf_engine = PDFEngine()
vision_engine = VisionEngine()
agent_engine = AgentEngine(web_search=ai_brain.web_search, pdf_engine=pdf_engine)


class ChatRequest(BaseModel):
    message: str = Field(..., min_length=1, max_length=10000)
    session_id: str = Field(..., min_length=40, max_length=100)
    request_id: Optional[str] = Field(default=None, min_length=36, max_length=36)
    provider: Optional[str] = Field(default=None, max_length=50)
    memory_context: Optional[str] = Field(default="", max_length=20000)


class ChatResponse(BaseModel):
    success: bool
    answer: str
    provider: str
    session_id: str
    request_id: str


class MemoryUpdateRequest(BaseModel):
    session_id: str = Field(..., min_length=40, max_length=100)
    content: str = Field(default="", max_length=20000)


class PDFExtractRequest(BaseModel):
    pdf_base64: str = Field(..., min_length=8, max_length=11_200_000)


class VisionRequest(BaseModel):
    image_base64: str = Field(..., min_length=8, max_length=5_600_000)
    prompt: str = Field(default="Describe this image in clear, useful detail.", min_length=1, max_length=2000)


class AgentPlanRequest(BaseModel):
    task: str = Field(..., min_length=1, max_length=5000)


class AgentToolRequest(BaseModel):
    tool_name: str = Field(..., min_length=1, max_length=50)
    arguments: dict = Field(default_factory=dict)


def _bearer_token(authorization: Optional[str]) -> str:
    if not authorization:
        raise HTTPException(status_code=401, detail="Sign in to BITTU to continue.")
    scheme, _, token = authorization.partition(" ")
    if scheme.lower() != "bearer" or not token.strip():
        raise HTTPException(status_code=401, detail="A valid Supabase access token is required.")
    return token.strip()


def authenticate_supabase_user(authorization: Optional[str]) -> tuple[str, str]:
    """Resolve user identity using Supabase Auth; never trust a client-supplied user_id."""
    token = _bearer_token(authorization)
    if not cloud_memory.enabled:
        raise HTTPException(status_code=503, detail="BITTU authentication service is not configured.")

    try:
        response = requests.get(
            cloud_memory.base_url + "/auth/v1/user",
            headers={
                "apikey": cloud_memory.api_key,
                "Authorization": "Bearer " + token,
                "Accept": "application/json",
            },
            timeout=6.0,
        )
    except requests.RequestException as exc:
        logger.warning("Supabase Auth user lookup failed: %s", type(exc).__name__)
        raise HTTPException(status_code=503, detail="BITTU authentication service is temporarily unavailable.")

    if response.status_code in (401, 403):
        raise HTTPException(status_code=401, detail="Your session has expired. Please sign in again.")
    if response.status_code != 200:
        logger.warning("Supabase Auth returned HTTP %s", response.status_code)
        raise HTTPException(status_code=503, detail="BITTU could not verify your account.")

    try:
        user = response.json()
        user_id = str(uuid.UUID(str(user.get("id", ""))))
    except (ValueError, TypeError, AttributeError):
        raise HTTPException(status_code=401, detail="Supabase returned an invalid user identity.")

    return user_id, token


def _new_request_brain() -> AIBrain:
    """Create per-request result state while reusing stateless/shared services."""
    return AIBrain(
        memory=ai_brain.memory,
        offline_brain=ai_brain.offline,
        ai_router=ai_brain.router,
        web_search=ai_brain.web_search,
        default_provider=ai_brain.router.default_provider,
        ai_mode=ai_brain.get_mode(),
    )


def get_client_id(request: Request) -> str:
    return request.client.host if request.client else "unknown"


def _merge_memory(existing: str, incoming: str) -> str:
    """Merge profile notes case-insensitively without dropping existing cloud facts."""
    lines: list[str] = []
    seen: set[str] = set()
    for source in (existing or "", incoming or ""):
        for raw in source.splitlines():
            item = raw.strip()
            key = item.casefold()
            if item and key not in seen:
                seen.add(key)
                lines.append(item)
    return "\n".join(lines)[-20000:]


@app.get("/")
async def home():
    return {"name": "BITTU AI", "status": "running", "version": "1.2.0"}


@app.get("/health")
async def health():
    return {"status": "healthy", "service": "BITTU AI API"}


@app.get("/providers")
def providers(authorization: Optional[str] = Header(default=None)):
    authenticate_supabase_user(authorization)
    return {"providers": ai_brain.router.get_provider_status()}


@app.get("/compute")
def compute_status(authorization: Optional[str] = Header(default=None)):
    """Show CPU/GPU resources visible to this process; does not provision hardware."""
    authenticate_supabase_user(authorization)
    return compute_engine.get_status(ai_brain.router.get_provider_status())


@app.post("/pdf/extract")
def extract_pdf(
    request: PDFExtractRequest,
    authorization: Optional[str] = Header(default=None),
):
    """Extract selectable text locally; scanned PDFs need a separate OCR engine."""
    authenticate_supabase_user(authorization)
    try:
        raw = base64.b64decode(request.pdf_base64, validate=True)
        return pdf_engine.extract(raw)
    except (binascii.Error, ValueError, PDFExtractionError) as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc


@app.post("/vision/analyze")
def analyze_image(
    request: VisionRequest,
    authorization: Optional[str] = Header(default=None),
):
    """Optional hosted open-model vision; Cloudflare credentials and license acceptance required."""
    authenticate_supabase_user(authorization)
    try:
        return vision_engine.analyze(request.image_base64, request.prompt)
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    except RuntimeError as exc:
        raise HTTPException(status_code=503, detail=str(exc)) from exc


@app.post("/agent/plan")
def plan_agent_task(
    request: AgentPlanRequest,
    authorization: Optional[str] = Header(default=None),
):
    authenticate_supabase_user(authorization)
    try:
        return agent_engine.plan(request.task)
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc


@app.post("/agent/tool")
def run_agent_tool(
    request: AgentToolRequest,
    authorization: Optional[str] = Header(default=None),
):
    """Execute one allowlisted tool; arbitrary shell/code execution is not exposed."""
    authenticate_supabase_user(authorization)
    try:
        return agent_engine.execute_tool(request.tool_name, request.arguments)
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    except RuntimeError as exc:
        raise HTTPException(status_code=503, detail=str(exc)) from exc


@app.post("/chat", response_model=ChatResponse)
def chat(
    request: ChatRequest,
    http_request: Request,
    authorization: Optional[str] = Header(default=None),
):
    message = request.message.strip()
    session_id = request.session_id.strip()

    if not security.validate_input(message):
        raise HTTPException(status_code=400, detail="Invalid message.")
    if not security.validate_session_id(session_id):
        raise HTTPException(status_code=400, detail="Invalid session ID.")

    try:
        request_id = str(uuid.UUID(request.request_id)) if request.request_id else str(uuid.uuid4())
    except (ValueError, TypeError, AttributeError):
        raise HTTPException(status_code=400, detail="Invalid request ID.")

    user_id, access_token = authenticate_supabase_user(authorization)
    client_id = f"{user_id}:{get_client_id(http_request)}"
    if security.is_rate_limited(client_id):
        raise HTTPException(
            status_code=429,
            detail="Too many requests. Please try again shortly.",
            headers={"Retry-After": "60"},
        )

    try:
        claim = cloud_memory.claim_request(
            user_id, session_id, request_id, access_token
        )
        claim_status = claim.get("status")

        if claim_status == "completed":
            return ChatResponse(
                success=bool(claim.get("success")),
                answer=claim.get("answer") or "",
                provider=claim.get("provider") or "unknown",
                session_id=session_id,
                request_id=request_id,
            )
        if claim_status == "processing":
            raise HTTPException(
                status_code=409,
                detail="This message is already being processed. Retry the same request ID.",
                headers={"Retry-After": "2"},
            )

        conversation_history = cloud_memory.get_history(
            user_id, session_id, access_token, limit=12
        )
        cloud_profile_memory = cloud_memory.get_memory(
            user_id, session_id, access_token
        )
        merged_memory = _merge_memory(
            cloud_profile_memory, request.memory_context or ""
        )
        if merged_memory and merged_memory != cloud_profile_memory:
            cloud_memory.save_memory(
                user_id, session_id, access_token, merged_memory
            )

        request_brain = _new_request_brain()
        answer = request_brain.ask(
            message,
            provider=request.provider,
            memory_context=merged_memory,
            conversation_history=conversation_history,
            persist_memory=False,
        )
        if not isinstance(answer, str) or not answer.strip():
            raise RuntimeError("AI returned an empty answer.")

        last_result = request_brain.last_result or {}
        provider_name = last_result.get("provider") or "offline"
        success = bool(last_result.get("success", False))

        # Both rows are inserted together so a partial chat turn is not stored.
        cloud_memory.append_turn(
            user_id,
            session_id,
            request_id,
            access_token,
            message,
            answer,
        )
        cloud_memory.complete_request(
            user_id,
            session_id,
            request_id,
            access_token,
            answer,
            provider_name,
            success,
        )

        return ChatResponse(
            success=success,
            answer=answer,
            provider=provider_name,
            session_id=session_id,
            request_id=request_id,
        )

    except HTTPException:
        raise
    except requests.RequestException as exc:
        logger.exception("Supabase cloud memory operation failed")
        try:
            cloud_memory.fail_request(
                user_id, session_id, request_id, access_token
            )
        except Exception:
            logger.exception("Could not mark failed chat request")
        raise HTTPException(
            status_code=503,
            detail="BITTU could not safely save this conversation. Please retry.",
        ) from exc
    except Exception as exc:
        logger.exception("Chat request failed")
        try:
            cloud_memory.fail_request(
                user_id, session_id, request_id, access_token
            )
        except Exception:
            logger.exception("Could not mark failed chat request")
        raise HTTPException(
            status_code=500,
            detail="BITTU AI could not process the request.",
        ) from exc


@app.get("/memory")
def get_memory(
    session_id: str,
    authorization: Optional[str] = Header(default=None),
):
    if not security.validate_session_id(session_id):
        raise HTTPException(status_code=400, detail="Invalid session ID.")
    user_id, access_token = authenticate_supabase_user(authorization)
    try:
        content = cloud_memory.get_memory(user_id, session_id, access_token)
        return {"content": content, "session_id": session_id}
    except requests.RequestException as exc:
        logger.exception("Cloud memory restore failed")
        raise HTTPException(status_code=503, detail="BITTU could not restore cloud memory.") from exc


@app.put("/memory")
def update_memory(
    request: MemoryUpdateRequest,
    authorization: Optional[str] = Header(default=None),
):
    if not security.validate_session_id(request.session_id):
        raise HTTPException(status_code=400, detail="Invalid session ID.")
    user_id, access_token = authenticate_supabase_user(authorization)
    try:
        content = request.content.strip()
        if content:
            cloud_memory.save_memory(user_id, request.session_id, access_token, content)
        else:
            cloud_memory.delete_memory(user_id, request.session_id, access_token)
        return {"success": True, "session_id": request.session_id}
    except requests.RequestException as exc:
        logger.exception("Cloud memory update failed")
        raise HTTPException(status_code=503, detail="BITTU could not update cloud memory.") from exc


@app.delete("/memory")
def clear_memory(
    session_id: str,
    authorization: Optional[str] = Header(default=None),
):
    if not security.validate_session_id(session_id):
        raise HTTPException(status_code=400, detail="Invalid session ID.")
    user_id, access_token = authenticate_supabase_user(authorization)
    try:
        cloud_memory.delete_memory(user_id, session_id, access_token)
        return {"success": True, "session_id": session_id}
    except requests.RequestException as exc:
        logger.exception("Cloud memory deletion failed")
        raise HTTPException(status_code=503, detail="BITTU could not delete cloud memory.") from exc


@app.get("/status")
def status(authorization: Optional[str] = Header(default=None)):
    authenticate_supabase_user(authorization)
    ai_status = ai_brain.get_status()
    # Chat answers are request-scoped; never expose one user's last answer through
    # the shared diagnostics endpoint.
    ai_status.pop("last_result", None)
    memory_status = ai_status.get("memory", {})
    # Do not disclose Render filesystem paths or local database locations.
    ai_status["memory"] = {
        key: value
        for key, value in memory_status.items()
        if key != "database"
    }
    return {
        "application": "BITTU AI",
        "status": "online",
        "version": "1.2.0",
        "ai": ai_status,
        "authentication": {"provider": "supabase", "required": True},
        "cloud_memory": {
            "enabled": cloud_memory.enabled,
            "provider": "supabase" if cloud_memory.enabled else "unavailable",
        },
        "compute": compute_engine.get_status(ai_brain.router.get_provider_status()),
        "engines": {
            "pdf_extraction": {"enabled": True, "ocr": False, "max_file_bytes": pdf_engine.MAX_BYTES},
            "vision": {"configured": bool(vision_engine.account_id and vision_engine.api_token), "provider": "cloudflare_workers_ai"},
            "agent": {"enabled": True, "tools": ["calculator", "web_search", "pdf_extract"]},
        },
    }


if __name__ == "__main__":
    import uvicorn

    uvicorn.run("backend.api_server:app", host="127.0.0.1", port=8000, reload=False)
