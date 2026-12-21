# BITTU AI

BITTU AI is the existing Kotlin Android assistant with a Python FastAPI backend. It supports Hindi, Hinglish and English text/voice workflows, local phone commands, and authenticated online AI chat.

## Architecture

- **Android:** Kotlin, Android SDK 35, min SDK 23, Gradle 8.11.1, Java/Kotlin 17.
- **Backend:** FastAPI on Render at `https://bittu-ai.onrender.com`.
- **AI:** A single-provider router with server-side credentials. The default remains Tencent Hy4 Flash through OpenRouter; owners can explicitly select the new self-hosted OpenAI-compatible model adapter. Chat does not silently switch to another provider.
- **Authentication:** Supabase Auth email/password. The Android client stores access/refresh tokens encrypted with AES-GCM using Android Keystore.
- **Cloud data:** Supabase PostgreSQL. `bittu_messages`, `bittu_session_memories`, and `bittu_chat_requests` use user-scoped Row Level Security; the app's authenticated JWT is required.
- **Local storage:** app-private preferences, separate by account and selected local profile.

## Features

- Text chat with conversation history loaded from the authenticated user's cloud session.
- Optional self-hosted model connection through an OpenAI-compatible endpoint (for example, a private Ollama server).
- Read-only CPU/GPU compute diagnostics through authenticated `GET /compute` and the `/status` payload.
- Bounded local PDF text extraction at authenticated `POST /pdf/extract` (no OCR; scanned PDFs return little or no text).
- Optional Cloudflare-hosted image analysis at authenticated `POST /vision/analyze` (requires accepting the model license and Cloudflare Workers AI credentials).
- A guarded task planner at `POST /agent/plan` and allowlisted tools at `POST /agent/tool` (calculator, configured web search, PDF extraction; no shell or arbitrary code execution).
- Freshness-aware web search: current-information questions use Tavily when configured; answers include validated source links. Broad educational questions about films/movies do not trigger a live-search dependency.
- If live search is not configured or fails, BITTU clearly says it cannot verify current facts instead of presenting stale model knowledge as live information.
- Account registration, sign-in, token refresh, and sign-out.
- Profile memory restore, update, and explicit clear across app reinstalls.
- Idempotent chat request IDs to prevent duplicate turns when a client retries.
- Hindi speech recognition and Hindi/English text-to-speech using Android speech services when available.
- One bounded retry for speech no-match / speech-timeout errors and network/API transient errors.
- Existing local actions: flashlight, contacts/dialer handoff, maps, notifications, floating bubble, accessibility screen reading, and optional on-device wake-word service.
- Guest/offline mode for supported local commands. Cloud AI chat is available only after signing in.

## Supabase schema

The reproducible migration is `supabase/migrations/20261221080000_secure_bittu_memory_with_auth_and_idempotency.sql`.

The migration adds authenticated ownership (`user_id` referencing `auth.users`), chat request IDs, an idempotency table, and `authenticated`-only RLS. Never expose a Supabase service-role key in Android or this repository.

## Required server environment

| Variable | Purpose |
|---|---|
| `OPENROUTER_API_KEY` | OpenRouter credential; server-side only |
| `OPENROUTER_MODEL` | Defaults to `tencent/hy4-flash:free` |
| `AI_DEFAULT_PROVIDER` | `openrouter` (default), `self_hosted`, or `cloudflare` |
| `AI_FREE_ONLY` | Defaults to `true`; allows only OpenRouter free or the self-hosted provider |
| `AI_SINGLE_PROVIDER_ONLY` | Defaults to `true`; disables silent provider fallback |
| `SELF_HOSTED_AI_BASE_URL` | Self-hosted OpenAI-compatible endpoint ending in `/v1` |
| `SELF_HOSTED_AI_MODEL` | Model name served by that endpoint; defaults to `qwen2.5:1.5b` |
| `SELF_HOSTED_AI_API_KEY` | Required for remote self-hosted endpoints; server-side only |
| `CLOUDFLARE_ACCOUNT_ID` | Cloudflare account ID for the Workers AI free allocation |
| `CLOUDFLARE_API_TOKEN` | Cloudflare token with Workers AI permissions; server-side only |
| `CLOUDFLARE_AI_MODEL` | Defaults to `@cf/meta/llama-3.2-3b-instruct` |
| `GEMINI_API_KEY` | Optional legacy provider credential; server-side only |
| `GEMINI_MODEL` | Optional legacy Gemini model selection |
| `BITTU_SUPABASE_URL` | Dedicated BITTU Supabase project URL |
| `BITTU_SUPABASE_PUBLISHABLE_KEY` | Supabase publishable key for PostgREST |

Optional AI provider keys are consumed only by the backend. `TAVILY_API_KEY` is needed to enable live web search; web search is not available when that key is absent. Tavily's Researcher Free plan currently includes 1,000 API credits per month without a credit card. Keep the account on the Free plan; when credits are exhausted, search requests stop until reset unless the account owner upgrades. Current-fact questions fail closed with a clear explanation rather than silently using stale model knowledge. Never add provider secrets to the APK or GitHub source.

## GitHub Actions and APKs

- `BITTU AI Quality Gate` runs Python dependency checks, syntax checks, automated tests, and Android build verification.
- `BITTU AI Android APK` always builds a debug APK. On a trusted push/dispatch to `main`, it also builds a release APK signed with the stable app keystore.
- Configure these repository Actions secrets for a stable signed release: `BITTU_KEYSTORE_BASE64`, `BITTU_KEYSTORE_PASSWORD`, `BITTU_KEY_ALIAS`, and `BITTU_KEY_PASSWORD`.
- Pull-request builds do not receive signing secrets and are build-validation artifacts only. Do not distribute those debug APKs as production releases.

## Current deployment

- Render service: `https://bittu-ai.onrender.com`.
- Health endpoint: `GET /health` (public).
- Authenticated diagnostics: `GET /status`, `GET /providers`, and `GET /compute` require a Supabase bearer access token.
- The repository default remains OpenRouter. This repository cannot verify the current Render secret values or change the live service configuration; that must be done by the account owner.

## Voice and device limitations

- Speech-to-text uses the Android speech-recognition service and depends on the installed recognition provider, language packs, microphone permission, and device/network conditions.
- Text-to-speech depends on available Hindi/English voice data in Android settings.
- The foreground voice and wake-word services display a persistent notification and can be stopped by the user. Android/OEM battery and background-execution policies can still affect them.
- Tavily result URLs are validated and de-duplicated under a **Sources** section. Android voice output skips that section so it does not read URLs aloud.
- Synchronous Supabase/Gemini work runs through FastAPI's worker-thread route handling; each chat request owns its result metadata, and `/status` never exposes another user's last answer.
- The wake-word feature must be tested on the target device; CI compilation does not prove microphone recognition accuracy.
- No physical-device installation, account signup using a real user email, or on-device voice test is implied by a successful CI build.


### One online AI brain: OpenRouter or self-hosted

BITTU routes a chat request to one configured provider only. The default configuration preserves the existing OpenRouter Hy4 Flash route. To use a model on infrastructure you control, select `self_hosted`. To use a no-cost-when-within-quota managed open-model option, select `cloudflare`.

Self-hosted environment variables:

```env
AI_DEFAULT_PROVIDER=self_hosted
AI_FREE_ONLY=true
AI_SINGLE_PROVIDER_ONLY=true
SELF_HOSTED_AI_BASE_URL=https://YOUR-PRIVATE-ENDPOINT/v1
SELF_HOSTED_AI_MODEL=qwen2.5:1.5b
SELF_HOSTED_AI_API_KEY=<server-side-secret>
```

The adapter is compatible with OpenAI-style chat-completions endpoints, including Ollama's local `/v1` interface. For a local development machine running Ollama, use `http://127.0.0.1:11434/v1` and `SELF_HOSTED_AI_MODEL=qwen2.5:1.5b`; the backend and Ollama must run on the same machine for that loopback URL to work. Remote endpoints must use HTTPS and an API key. Never expose a keyless Ollama port to the public internet.

This change adds the connection layer; it does not create a GPU, host model weights, or provision a cloud server. A self-hosted model is only live after the owner deploys a reachable model runtime and configures the variables above. If the endpoint is absent or unavailable, online chat returns an error instead of silently using another provider. The Compute Engine reports resources visible to the backend process; it does not rent or turn on GPUs.

### Free online inference option (Cloudflare Workers AI)

For a strict ₹0 experiment, the owner can use the Cloudflare Workers Free plan:

```env
AI_DEFAULT_PROVIDER=cloudflare
AI_FREE_ONLY=true
AI_SINGLE_PROVIDER_ONLY=true
CLOUDFLARE_ACCOUNT_ID=<account-id>
CLOUDFLARE_API_TOKEN=<workers-ai-token>
CLOUDFLARE_AI_MODEL=@cf/meta/llama-3.2-3b-instruct
```

Cloudflare documents a 10,000-Neuron daily free allocation on Workers Free. When the daily allocation is exceeded, requests fail on the Free plan; this adapter does not try another provider or upgrade the account. Do not change the account to a Paid Workers plan or enable paid billing. The selected Llama model is a hosted open model; Cloudflare runs the inference, so this is **not self-hosting**. It lets BITTU own its API, router, security, memory, app, and tool orchestration while using a third-party free inference quota. Quotas and service availability can change.

Use Cloudflare's OpenAI-compatible endpoint and create an API token with Workers AI permissions. Keep the token only in Render's server-side environment. No credential belongs in GitHub or the APK.

### PDF, Vision, and Agent endpoints

The backend exposes the following authenticated endpoints:

- `POST /pdf/extract`: JSON body `{"pdf_base64":"..." }`. Files are limited to 8 MB and 100 pages. Text extraction is local with pypdf; this does not include OCR for scanned pages.
- `POST /vision/analyze`: JSON body `{"image_base64":"data:image/png;base64,...","prompt":"..." }`. Supports JPEG, PNG, and WEBP up to 4 MB. It calls Cloudflare's Llama 3.2 11B Vision model and therefore uses the same Workers AI quota. The model requires the owner to accept Meta's license before first use; BITTU does not accept it automatically.
- `POST /agent/plan`: produces a task plan without running tools.
- `POST /agent/tool`: runs one allowlisted tool only: calculator, configured web search, or PDF extraction. It never exposes shell commands, eval, or arbitrary Python execution.

These are backend APIs; the current Android UI does not yet have upload/picker screens for PDF and images. End-to-end mobile integration remains a separate QA step.

### Free-tier boundary

GitHub source code and open model weights can be free. That does not make an always-on online model server free. Free hosting may sleep, restrict compute, or remove local files after a restart; GPU hosting is normally metered. Keep the service on a free tier until a suitable no-cost runtime is confirmed. No paid resources are automatically provisioned.

### Not yet complete

Multimodal vision, PDF extraction, a full tool/agent planner, and phone-side end-to-end testing still need separate implementations and verification. Existing Android voice, memory, phone commands and search integrations are already in the repository, but actual device/runtime availability must be tested. A successful CI build does not prove live model hosting or real-device operation.

The Render environment must be updated manually by an account owner. Repository changes do not alter the live service until merged, deployed, and configured.

## Development

Run Python tests locally:

```bash
python -m pip install -r requirements.txt
python -m unittest discover -s tests -v
```

Build the debug Android APK:

```bash
gradle -p android assembleDebug
```

Build a signed release APK only after the stable keystore environment variables are configured:

```bash
gradle -p android assembleRelease
```

The project is actively maintained; check the latest GitHub Actions run for verified build/test status rather than relying on a static status label.

## Repository

https://github.com/projectmy929-commits/BITTU-AI
