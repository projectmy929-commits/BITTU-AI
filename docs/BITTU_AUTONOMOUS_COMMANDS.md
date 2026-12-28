# BITTU Autonomous Slash Commands

The backend command registry is implemented in `commands/autonomous_commands.py` and is called by both authenticated `POST /chat` and `POST /chat/stream`.

## Execution classes

**Read-only runtime commands** inspect live backend state and return data from the existing API services:

- `/status`, `/status-report`: provider readiness, routing, cloud-memory configuration, embedding state, search configuration and rate-limiter status.
- `/multi-ai`: registered provider readiness and the saved routing order.
- `/infinite-memory`, `/memory-manager`: account/session-scoped profile and memory-management capability.
- `/security-shield`: configured rate limiting and shared-store state.
- `/performance-boost`: the performance-related configuration currently exposed by the API.
- `/vision-studio`, `/voice-master`: backend route and Android integration boundaries.
- `/agent-swarm`: specialist profile capabilities. These profiles use the configured BITTU Brain; they are not separately trained foundation models.
- `/tool-master`: authenticated API capabilities and operations intentionally not exposed.
- `/quality-gate`: backend runtime snapshot only. It does not query GitHub Actions and must not be read as a passing CI result.

**Brain-delegated commands** build a bounded task prompt and send it through the already configured BITTU Brain:

`/bittu-beast`, `/beast-mode`, `/brain-evolve`, `/github-hunter`, `/deep-research`, `/coding-agent`, `/self-improve`, `/compact`, `/plan`, `/goal`, and `/review`.

Delegation uses the providers and tools available to the Brain at request time. A prompt is not proof that an external tool ran. These commands require the answer to distinguish evidence, uncertainty, completed actions and blocked actions.

**External-write commands:** `/repo-integrator` and `/github-release` are registered but currently report unavailable. The Render API has no GitHub write executor. Even an administrator cannot use these commands to modify a repository, create a release, or deploy from the API runtime. They return a clear unavailable result instead of pretending to perform the action.

Legacy response shortcuts such as `/research`, `/explain`, `/debug`, `/berserk` and `/help` continue to use `commands/slash_commands.py`.

## Execution status

Every chat request already receives an idempotency `request_id` and is stored in the user's existing `bittu_chat_requests` row. The authenticated status endpoint is:

```http
GET /commands/status/{request_id}?session_id={session_id}
Authorization: Bearer <Supabase access token>
```

It returns only the requesting user's record, filtered by verified Supabase user ID, session ID and request ID. The response includes the current `status`, `success`, `provider` and `updated_at` fields. The chat turn itself is stored in the existing account-scoped conversation history.

This is request-state reporting, not a durable background job system. The current Brain/provider interface is synchronous and has no cancellation contract; cancelling an in-flight provider call is not implemented. The endpoint does not invent step-level progress.

## Context helpers

- `/status` reports backend runtime status. It does not expose provider context-window token consumption.
- `/compact` asks the Brain to create a compact conversation brief. It does not reduce the model's actual context window or provider-side token usage.

## Security boundary

All command dispatch occurs after Supabase authentication, session validation, rate limiting and request idempotency checks. Runtime handlers are read-only. Memory reads are scoped to the verified user's supplied session. No command accepts a client-supplied user ID or API credential. Destructive memory operations remain on their existing authenticated endpoints and are not implicitly triggered by a status command.
