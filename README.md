# BITTU AI

BITTU AI is the existing Kotlin Android assistant with a Python FastAPI backend. It supports Hindi, Hinglish and English text/voice workflows, local phone commands, and authenticated online AI chat.

## Architecture

- **Android:** Kotlin, Android SDK 35, min SDK 23, Gradle 8.11.1, Java/Kotlin 17.
- **Backend:** FastAPI on Render at `https://bittu-ai.onrender.com`.
- **AI:** Provider router with server-side credentials. The free-only profile uses OpenRouter with Tencent Hy4 Flash as primary and OpenRouter's free-model router as backup; legacy Gemini and other provider adapters remain available when free-only mode is disabled.
- **Authentication:** Supabase Auth email/password. The Android client stores access/refresh tokens encrypted with AES-GCM using Android Keystore.
- **Cloud data:** Supabase PostgreSQL. `bittu_messages`, `bittu_session_memories`, and `bittu_chat_requests` use user-scoped Row Level Security; the app's authenticated JWT is required.
- **Local storage:** app-private preferences, separate by account and selected local profile.

## Features

- Text chat with conversation history loaded from the authenticated user's cloud session.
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
| `OPENROUTER_BACKUP_MODEL` | Defaults to `openrouter/free`; paid model IDs are rejected |
| `AI_DEFAULT_PROVIDER` | Set to `openrouter` to select the free model route |
| `AI_FREE_ONLY` | Set to `true` to prevent fallback to any non-OpenRouter provider |
| `GEMINI_API_KEY` | Optional legacy provider credential; server-side only |
| `GEMINI_MODEL` | Optional legacy Gemini model selection |
| `BITTU_SUPABASE_URL` | Dedicated BITTU Supabase project URL |
| `BITTU_SUPABASE_PUBLISHABLE_KEY` | Supabase publishable key for PostgREST |

Optional AI provider keys are consumed only by the backend. `TAVILY_API_KEY` is needed to enable live web search; web search is not available when that key is absent. Current-fact questions fail closed with a clear explanation rather than silently using stale model knowledge. Never add provider secrets to the APK or GitHub source.

## GitHub Actions and APKs

- `BITTU AI Quality Gate` runs Python dependency checks, syntax checks, automated tests, and Android build verification.
- `BITTU AI Android APK` always builds a debug APK. On a trusted push/dispatch to `main`, it also builds a release APK signed with the stable app keystore.
- Configure these repository Actions secrets for a stable signed release: `BITTU_KEYSTORE_BASE64`, `BITTU_KEYSTORE_PASSWORD`, `BITTU_KEY_ALIAS`, and `BITTU_KEY_PASSWORD`.
- Pull-request builds do not receive signing secrets and are build-validation artifacts only. Do not distribute those debug APKs as production releases.

## Current deployment

- Render service: `https://bittu-ai.onrender.com`.
- Health endpoint: `GET /health` (public).
- Authenticated diagnostics: `GET /status` and `GET /providers` require a Supabase bearer access token.
- Only Gemini was verified as configured in the last deployment audit. Other providers and Tavily search require their own server-side credentials.

## Voice and device limitations

- Speech-to-text uses the Android speech-recognition service and depends on the installed recognition provider, language packs, microphone permission, and device/network conditions.
- Text-to-speech depends on available Hindi/English voice data in Android settings.
- The foreground voice and wake-word services display a persistent notification and can be stopped by the user. Android/OEM battery and background-execution policies can still affect them.
- Tavily result URLs are validated and de-duplicated under a **Sources** section. Android voice output skips that section so it does not read URLs aloud.
- Synchronous Supabase/Gemini work runs through FastAPI's worker-thread route handling; each chat request owns its result metadata, and `/status` never exposes another user's last answer.
- The wake-word feature must be tested on the target device; CI compilation does not prove microphone recognition accuracy.
- No physical-device installation, account signup using a real user email, or on-device voice test is implied by a successful CI build.


### Free-only OpenRouter profile

For a no-model-charge deployment, add these variables in Render's environment settings:

```env
OPENROUTER_API_KEY=<your OpenRouter API key>
OPENROUTER_MODEL=tencent/hy4-flash:free
OPENROUTER_BACKUP_MODEL=openrouter/free
AI_DEFAULT_PROVIDER=openrouter
AI_FREE_ONLY=true
```

The provider sends Hy4 Flash first and uses OpenRouter's ordered model-fallback mechanism to try `openrouter/free` if the primary cannot serve the request. The fallback router selects from currently available free models. The provider rejects model IDs that are not free variants, and `AI_FREE_ONLY=true` blocks the backend router from trying configured paid providers. If both online routes fail, Hybrid mode can still handle the existing offline calculator; other offline knowledge capabilities are limited.

OpenRouter free endpoints have shared rate limits and availability can change. Without a qualifying credit purchase, OpenRouter documents a limit of 20 requests per minute and 50 requests per day for `:free` variants. This profile is intended for low-volume testing, not guaranteed production capacity. A free model can also return a different model on fallback; check the `model` field in provider diagnostics. Web search remains separate and needs its own configured search provider key.

The Render environment must be updated manually by an account owner. Do not commit API keys to GitHub or put them in the Android APK. The repository changes do not alter the live Render service until deployment and environment configuration are completed.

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
