# HAPI-1 Hybrid Integration

BITTU's default online route is HAPI-1, followed by the optional custom model endpoint and OpenRouter's configured free model:

`hapi → custom → openrouter`

This is a hybrid migration: BITTU keeps its existing authenticated Android API, Supabase chat memory, SearXNG search, and offline commands. The HAPI API is a model provider behind BITTU's server-side router; the Android app never receives the HAPI key.

## Current readiness

The HAPI API is deployed at `https://hapi-ai-api.onrender.com` on Render's Free plan. Its health endpoint reports database status and whether the Scratch Brain checkpoint file exists. The repository's current status says no trained checkpoint is deployed, so `GET /health/ready` returns 503 and BITTU must skip HAPI and continue to the next configured provider.

A checkpoint file alone is not proof of useful inference. Before promoting HAPI-1, run a real authenticated chat smoke test and verify that the model loads, produces non-empty Hindi and English responses, and meets acceptable latency. Do not describe the foundation model as trained or ChatGPT-level before evaluation supports that claim.

## Provision the HAPI client key

1. Keep `HAPI_ADMIN_TOKEN` only in the HAPI Render service environment.
2. Use the HAPI admin dashboard or `POST /admin/keys` with the server-only `X-HAPI-Admin` header to create a client key.
3. Copy the returned `hapi_live_...` value once. HAPI stores only its hash and cannot reveal the key again.
4. Never put the admin token or client key in the Android app, GitHub source, issue comments, or screenshots.

## Configure BITTU on Render

On the existing `BITTU-AI` web service, set these server-side variables:

| Variable | Value |
|---|---|
| `AI_DEFAULT_PROVIDER` | `hapi` |
| `AI_PROVIDER_ORDER` | `hapi,custom,openrouter` |
| `HAPI_BASE_URL` | `https://hapi-ai-api.onrender.com` |
| `HAPI_API_KEY` | The HAPI client key created above |
| `HAPI_MODEL_NAME` | `hapi-scratch-v0` |
| `HAPI_TIMEOUT` | `45` (optional) |

Keep the existing `OPENROUTER_API_KEY` and custom-model variables unchanged. The adapter sends the HAPI key using `X-HAPI-Key`; it never sends it to the Android client. The provider checks `/health/ready` on demand, so an initially sleeping or unready HAPI service is retried on later chat turns rather than being permanently disabled at BITTU startup.

Do not add a paid GPU host or change Render service plans without reviewing the price and getting explicit approval.

## Routing and limitations

- Typed chat can use HAPI when readiness is true and the HAPI client key is valid.
- If HAPI is asleep, unready, times out, or errors, the router tries the next configured provider.
- HAPI v0.3 currently rejects `stream=true`. BITTU's streaming router skips providers without a streaming method, so Live Talk continues through the next streaming-capable provider until HAPI SSE support is implemented.
- HAPI's current readiness check confirms database/checkpoint presence, not model quality. A successful real chat request is required before calling the brain operational.
- HAPI's Render Free service may sleep, and SQLite storage can be lost on restart/redeploy. Persistent database and checkpoint storage remain separate deployment work.

## Acceptance checklist

- [ ] HAPI-1 checkpoint trained from a curated, licensed Hindi/English corpus.
- [ ] Checkpoint stored on persistent storage and loaded by the HAPI API.
- [ ] `/health/ready` returns 200 only when the runtime is usable.
- [ ] Authenticated HAPI chat returns non-empty Hindi and English answers.
- [ ] BITTU provider status reports HAPI available without exposing credentials.
- [ ] Typed BITTU chat identifies HAPI as the serving provider.
- [ ] HAPI failure correctly falls back to custom and then OpenRouter.
- [ ] Live Talk streaming behavior is tested separately; HAPI is not used for streaming until SSE exists.
- [ ] Latency, quality, context retention, and failure rates are evaluated before changing the default route in production.
