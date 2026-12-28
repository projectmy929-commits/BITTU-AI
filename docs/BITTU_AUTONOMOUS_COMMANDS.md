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

`/bittu-beast`, `/beast-mode`, `/audit`, `/debug`, `/bhasa-x-beast`, `/brain-evolve`, `/github-hunter`, `/deep-research`, `/coding-agent`, `/self-improve`, `/compact`, `/plan`, `/goal`, `/review`, `/full-test`, `/auto-fix`, and `/verify`.

- `/audit` is read-only: it reviews repository architecture, Android, backend, AI/Bhasha-X, security, tests, CI and integrations; findings require file-level evidence and PASS/FAIL/NOT RUN status.
- `/debug` routes to the shared bounded repair loop, including reproduction, root-cause proof, minimal repair and regression re-checks.
- `/bhasa-x-beast` applies a dedicated multilingual test matrix for Hindi, English, Hinglish, Roman Hindi, Unicode, mixed-language input, translation, context preservation, semantic handling and transliteration. Accuracy is measured only against an explicit benchmark set.
- `/full-test` is read-only: it runs only checks supported by the connected runtime and labels every check PASS, FAIL or NOT RUN.
- `/auto-fix` uses the bounded five-cycle repair protocol and never claims code changes or tests without actual tool evidence.
- `/verify` is read-only and reports NOT VERIFIED when evidence is unavailable.

Delegation uses the providers and tools available to the Brain at request time. A prompt is not proof that an external tool ran. These commands require the answer to distinguish evidence, uncertainty, completed actions and blocked actions.

**External-write commands:** `/repo-integrator` and `/github-release` are registered but currently report unavailable. The Render API has no GitHub write executor. Even an administrator cannot use these commands to modify a repository, create a release, or deploy from the API runtime. They return a clear unavailable result instead of pretending to perform the action.

All response-mode shortcuts from `commands/slash_commands.py` are registered into `COMMAND_SPECS` and dispatched by the unified backend router without duplicating their prompt definitions. `/debug`, `/berserk` and `/help` use their dedicated engineering/runtime handlers; the legacy parser remains only as a compatibility fallback for unknown commands.

## Execution status

Every chat request already receives an idempotency `request_id` and is stored in the user's existing `bittu_chat_requests` row. The authenticated status endpoint is:

```http
GET /commands/status/{request_id}?session_id={session_id}
Authorization: Bearer <Supabase access token>
```

It returns only the requesting user's record, filtered by verified Supabase user ID, session ID and request ID. The response includes the current `status`, `success`, `provider` and `updated_at` fields. The chat turn itself is stored in the existing account-scoped conversation history.

This is request-state reporting, not a durable background job system. The current Brain/provider interface is synchronous and has no cancellation contract; cancelling an in-flight provider call is not implemented. The endpoint does not invent step-level progress.

## Iterative repair commands

- `/solution [problem]` and `/solution-loop [problem]` (aliases: `/repair-loop`, `/fix-loop`) delegate a bounded diagnose → reproduce → root-cause → smallest-safe-fix → focused-test → full-check → re-inspect cycle to the configured Brain.
- `/beast-mode [problem]` and `/bittu-beast [problem]` use the same iterative repair protocol for broader tasks.
- Each invocation has a maximum of 5 repair cycles. It also stops after 2 identical no-progress failures, or immediately when required credentials, permissions, tools, external infrastructure or a destructive-action approval are missing.
- A cycle may be called **SOLVED** only when the original failure is reproduced, the patch is evidenced, the original failing check passes again, relevant regression/security/build checks pass, and the result is verifiable.
- Otherwise the task must be reported as **BLOCKED** or **INCOMPLETE**, with the exact blocker and the next safe action. A failed test must never be hidden or waived just to force a green status.

**Current runtime limitation:** this command is a structured Brain prompt loop, not yet a durable worker/job engine. The current synchronous Brain/provider interface cannot repeatedly invoke GitHub writes, shell commands, CI workflows or background tasks by itself. BITTU may perform only actions exposed by its connected runtime tools. When code-write or test tools are unavailable, it must return a proposed patch and unexecuted verification steps rather than claiming a code repair happened. Each new invocation starts another bounded run; no infinite background loop is created.

## Context helpers

- `/status` reports backend runtime status. It does not expose provider context-window token consumption.
- `/compact` asks the Brain to create a compact conversation brief. It does not reduce the model's actual context window or provider-side token usage.

## Security boundary

All command dispatch occurs after Supabase authentication, session validation, rate limiting and request idempotency checks. Runtime handlers are read-only. Memory reads are scoped to the verified user's supplied session. No command accepts a client-supplied user ID or API credential. Destructive memory operations remain on their existing authenticated endpoints and are not implicitly triggered by a status command.
