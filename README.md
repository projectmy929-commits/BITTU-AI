# BITTU AI

## Download BITTU AI (Free Beta)

**Android APK:** [Download BITTU AI v1.0.292](https://github.com/projectmy929-commits/BITTU-AI/releases/download/v1.0.292/app-release.apk)

**Play Store bundle (AAB):** [Download AAB](https://github.com/projectmy929-commits/BITTU-AI/releases/download/v1.0.292/app-release.aab)

[Release notes and checks](https://github.com/projectmy929-commits/BITTU-AI/releases/tag/v1.0.292) · [Project website](https://bittu-ai-web.onrender.com/)

This is a free beta. Internet-based AI, voice, OCR and translation features depend on service availability. Real-device testing is still in progress. Before updating an older installation, confirm signing compatibility; do not uninstall or clear app data as a troubleshooting step.

BITTU AI is a Hindi/Hinglish personal Android assistant with its own authenticated API, cloud memory, configurable online model routing, offline commands, voice integration, and automated APK and signed Play Store AAB builds.

## Architecture

- **Android app:** Kotlin, Android SDK 36, min SDK 23, Gradle 8.11.1, Java/Kotlin 17.
- **BITTU API:** FastAPI on Render. Typed chat uses authenticated JSON `/chat`; Live Talk uses authenticated SSE `/chat/stream` for incremental text delivery. External clients can use `/v1/chat/completions`.
- **BITTU V1 online brain:** BITTU routes through registered server-side provider adapters (custom, OpenRouter, Gemini, OpenAI, Claude, DeepSeek, Grok and Groq). Only providers enabled by the verified administrator and configured with server-side credentials are eligible. Automatic routing prefers enabled providers reporting ready and falls back in the saved order when a request fails.
- **Offline brain:** Local command handling and supported offline responses remain available.
- **Authentication:** Supabase Auth email/password. Android stores access/refresh tokens encrypted with AES-GCM using Android Keystore.
- **Cloud memory:** Supabase PostgreSQL. User-scoped Row Level Security protects `bittu_messages`, `bittu_session_memories`, and `bittu_chat_requests`.
- **Search:** Self-hosted SearXNG JSON endpoint first; Tavily is an optional managed fallback when a server-side key is configured. Actual upstream engines vary by deployment and may be unavailable or rate-limited; each result records the engines that returned it.
- **Voice:** Android speech recognition and text-to-speech services, subject to device language packs and permissions. Tap-to-speak supports Hindi/English language switching on Android 14+ when the selected speech provider supports it. **Live Talk** starts a visible microphone foreground service that listens, sends each spoken turn to the authenticated BITTU API, speaks the reply, then listens again until the user says “Bittu band” or taps Stop. This is turn-by-turn voice conversation, not simultaneous full-duplex streaming. Persistent wake-word mode remains on-device and foreground-notified.

## Autonomous slash commands

BITTU's authenticated chat and Live Talk backend include a bounded slash-command registry for runtime status, provider routing, memory, security, performance, vision, voice, specialist profiles and Brain-delegated tasks. The `/solution` and `/beast-mode` commands add a bounded five-cycle diagnose/reproduce/fix/test/re-check protocol; they report blockers instead of spinning or fabricating tool execution. Execution classes and current limitations are documented in [BITTU Autonomous Slash Commands](docs/BITTU_AUTONOMOUS_COMMANDS.md). GitHub repository writes and releases are deliberately unavailable from the API runtime until an approved server-side GitHub executor is configured.

## Online model routing

The BITTU V1 default provider order is:

1. `custom` — optional owner-controlled OpenAI-compatible model endpoint (for example, an HTTPS endpoint backed by Ollama or vLLM).
2. `openrouter` — configured free OpenRouter model (`tencent/hy4-flash:free`).

Only adapters present in BITTU's provider registry can be enabled. Unknown provider names are ignored during environment-based initialization and rejected in saved routing changes.

The router tries the next enabled provider when the current one is unavailable or returns an error. A verified administrator can enable or disable an already-configured provider through a direct chat or Live Talk command; saved routing preferences override the initial environment defaults. Unconfigured providers cannot be enabled by chat.

OpenRouter remains a bounded free-model fallback; no paid GPU or inference service is silently provisioned.

## Live Talk and device testing

1. Install the signed APK and sign in.
2. Open Voice → **Start Live Talk · Continuous Conversation**.
3. Grant microphone and notification permissions when Android asks.
4. Wait for the visible “BITTU voice session active” notification, then speak a short question.
5. Let BITTU finish speaking, then ask the next question. The service automatically starts listening again.
6. Say “Bittu band” or press **Stop listening** to end the session and release the microphone.
7. Test on Wi-Fi and mobile data separately. Speech recognition availability and TTS voice quality depend on the phone's selected speech services and installed language data.

Live Talk uses Android speech recognition, authenticated `/chat/stream` SSE and Android TextToSpeech. It starts speaking sentence-sized chunks as the server emits them, before the complete answer has arrived. It remains turn-by-turn speech, not simultaneous full-duplex audio.

## Tiyan, Multi-AI and Admin workspaces

- **Tiyan AI:** Reuses the account-scoped local Agent Studio. Saved profiles and templates run through the selected BITTU model; these are prompt profiles, not separately trained models.
- **BhashaX:** First-party PDF/OCR/translation module served from the BITTU web origin at `/bhashax/`; Android keeps its native PDF picker and chunked Downloads export bridge.
- **Multi-AI Hub:** Lists OpenRouter's live free-model catalogue and lets users select an available free model for BITTU chat/voice. Free models are rate-limited and can be unavailable; this is not unlimited inference. A server-side `OPENROUTER_API_KEY` is required.
- **Semester Study Solver:** A dedicated study workspace for step-by-step solutions, concept explanations, checking a student's attempted answer, and exam-ready notes/practice. Camera, Gallery and PDF attachment actions include academic question solving.
- **YouTube Video Study:** Share a YouTube link from the YouTube app to BITTU. The user pastes the video's available transcript/captions, then asks for a Hindi summary, translation, key points or questions. BITTU does not claim to watch a URL by itself, scrape YouTube, or retrieve private/unlisted videos automatically; transcript text is processed in memory and not stored.
- **Prompt Lab:** Provides one-tap Study, Writing, Code Review, Research and Idea prompts.
- **Home Studio:** A separate Android workspace for locally saved WhatsApp bot flow drafts (welcome/menu/handoff, preview, and BITTU-assisted flow improvement) plus on-demand AI Employee tasks for research, content, data analysis and workflow planning. Live WhatsApp delivery, OAuth account actions, and unattended 24/7 automation are not connected until their official APIs and secure backend workflows are configured.
- **Unified attachments:** Home and Chat expose Camera, Gallery and PDF controls beside the question composer. Selected images can be described, summarized, read or translated with the authenticated vision route. Text-based PDFs can be summarized, translated or queried through authenticated `POST /documents/analyze`; uploads are limited to 5 MB, extraction is bounded to 20 pages / 30,000 characters, and the PDF is not stored in BITTU chat memory. Scanned/image-only PDFs still need BhashaX OCR or page photos.
- **Admin Console:** Shows the signed-in account's role and exposes non-sensitive provider/service diagnostics only after the backend verifies the user ID in `BITTU_ADMIN_USER_IDS`. The Android app cannot grant itself Admin access.

## Render environment variables

Configure these on the existing `BITTU-AI` web service. Keep all credentials in Render; never commit them or place them in the Android APK.

| Variable | Required | Purpose |
|---|---:|---|
| `AI_DEFAULT_PROVIDER` | Recommended | Defaults to `custom` for BITTU V1. |
| `AI_PROVIDER_ORDER` | Recommended | Initial default is `custom,openrouter`; only registered providers are accepted. Saved Admin routing settings in Valkey take precedence. |
| `BITTU_AUTO_ROUTING` | Optional | Defaults to `true`; prefers enabled providers reporting ready, then falls back in saved order. |
| `AI_MODE` | Optional | Defaults to `online` for the API service. |
| `BITTU_MODEL_BASE_URL` | For custom brain | HTTPS base URL ending in `/v1` for the owner-hosted OpenAI-compatible model service. |
| `BITTU_MODEL_NAME` | For custom brain | Exact model identifier accepted by that service. |
| `BITTU_MODEL_API_KEY` | When required by host | Server-side credential for the custom model service. May be omitted for a secured endpoint that does not require one. |
| `BITTU_MODEL_VISION_ENABLED` | Optional | Defaults to `false`. Set `true` only when the configured custom model endpoint genuinely accepts image inputs; then BITTU can use it for photo analysis without OpenRouter. |
| `BITTU_MODEL_TIMEOUT` | Optional | Primary-model request timeout in seconds; defaults to 18 and is capped at 20. |
| `REDIS_URL` | Render internal connection | Supplied by the attached Valkey service for shared per-user rate limiting; never place this URL in Android. |
| `BITTU_OPENROUTER_TIMEOUT` | Optional fallback | OpenRouter request timeout in seconds; defaults to 18. |
| `OPENROUTER_API_KEY` | Optional fallback | Server-side OpenRouter key. |
| `OPENROUTER_MODEL` | Optional fallback | Defaults to `tencent/hy4-flash:free`. The provider rejects paid model IDs. |
| `SEARXNG_BASE_URL` | For self-hosted search | HTTPS base URL of the BITTU SearXNG service with JSON format enabled. |
| `SEARXNG_API_KEY` | Required for SearXNG | Server-side shared key. Must match `BITTU_SEARCH_API_KEY` on the SearXNG service. Never put it in Android or public web code. |
| `TAVILY_API_KEY` | Optional search fallback | Used only if SearXNG is unavailable or not configured. |
| `BITTU_SUPABASE_URL` | Required | Dedicated BITTU Supabase project URL. |
| `BITTU_SUPABASE_PUBLISHABLE_KEY` | Required | Supabase publishable key for Auth/PostgREST. |
| `CORS_ALLOWED_ORIGINS` | Optional | Exact allowed web origins, comma-separated. |
| `BITTU_ADMIN_USER_IDS` | Optional | Comma-separated Supabase Auth user UUIDs that receive Admin role; never put emails or user-controlled values here. |

Recommended routing values:

```env
AI_DEFAULT_PROVIDER=custom
AI_PROVIDER_ORDER=custom,openrouter
AI_MODE=online
```

To use a hosted custom model, also set `BITTU_MODEL_BASE_URL`, `BITTU_MODEL_NAME`, and (only when required) `BITTU_MODEL_API_KEY`. The custom model URL must use HTTPS; HTTP is permitted only for localhost development.

To authorize the project administrator, copy the signed-in Supabase user UUID from BITTU's Admin Console and set that exact UUID in Render as `BITTU_ADMIN_USER_IDS`. For multiple administrators use a comma-separated UUID allowlist. Do not grant Admin by display name, email, or a client-side flag. Keep customer UUIDs out of public source code.

To use only your own model and never use OpenRouter, set:

```env
AI_PROVIDER_ORDER=custom
```

A separate provider may incur charges depending on its host and usage. Do not add a paid provider to the routing order unless you have checked its pricing and limits.

## Admin provider routing commands

The signed-in account must be included in the server-side `BITTU_ADMIN_USER_IDS` allowlist. Commands work in typed chat and Live Talk:

- `Bittu provider status batao` — list registered providers, readiness, enabled state, default and routing mode.
- `Bittu auto routing on kar do` — prefer enabled providers reporting ready and fall back in saved order.
- `Bittu Gemini enable karo` — enable an already-configured provider.
- `Bittu default provider OpenRouter kar do` — set the preferred provider.
- `Bittu Gemini disable karo` — remove a provider from routing without deleting its credentials.

The saved configuration is stored under `bittu:ai:routing:v1` in the existing shared Valkey/Redis service and restored on API startup. If Valkey is unavailable, BITTU does not claim a change was saved or applied. At least one registered provider must remain enabled.

**Cost and credential boundary:** enabling a provider does not create its API key or pay its bill. Some providers may charge for requests or exceed free quotas. Check the provider's current terms and usage limits before enabling it. The default order remains `custom,openrouter`; BITTU does not automatically turn on paid providers.

## Personal API

Base URL: `https://bittu-ai.onrender.com`

- `GET /v1/models` — authenticated list of the `bittu-auto` model alias.
- `GET /v1/free-models` — authenticated OpenRouter free-only model catalogue.
- `GET /v1/admin/status` — authenticated current-account role check.
- `GET /v1/admin/overview` — diagnostics reserved for server-allowlisted Admin accounts.
- `POST /v1/chat/completions` — OpenAI-compatible non-streaming chat endpoint.
- `POST /chat` — existing Android app endpoint.
- `POST /vision/analyze` — authenticated, bounded JPEG image analysis through the enabled OpenRouter free vision route. Image bytes are not added to chat memory.
- `POST /documents/analyze` — authenticated text-based PDF summarization, translation and Q&A; size and extraction limits are enforced, and the PDF is not stored.
- `POST /video/youtube/analyze` — authenticated analysis of a user-pasted public YouTube transcript/captions with the selected BITTU free model. The link is validated as a reference; the video is not downloaded or scraped.
- `POST /search/images` — authenticated HTTPS-only image search results from self-hosted SearXNG for the poster gallery.
- `GET /health` — public service health check.

The personal API uses the signed-in user's Supabase access token:

```http
Authorization: Bearer <SUPABASE_ACCESS_TOKEN>
Content-Type: application/json
```

Example body:

```json
{
  "model": "bittu-auto",
  "session_id": "bittu-v2-api-123e4567-e89b-12d3-a456-426614174000",
  "messages": [
    { "role": "user", "content": "Namaste BITTU" }
  ],
  "stream": false
}
```

Keep the same `session_id` for a conversation to restore its Supabase chat history. Session IDs must follow `bittu-v2-{client-label}-{UUID}`; the label can contain 1-32 letters, numbers, underscores or hyphens. If omitted, the API creates a secure API-scoped UUID session. Live Talk uses authenticated `POST /chat/stream` (SSE); typed chat keeps the JSON `POST /chat` contract. API access requires an authenticated Supabase user; the app must not contain a shared server secret.

## Search setup

SearXNG is the self-hosted search service. It must be deployed separately, reachable over HTTPS and expose the `json` response format. Search requests are protected by a shared server-side key: set the same random value in Render on the SearXNG service as `BITTU_SEARCH_API_KEY` and on the BITTU API as `SEARXNG_API_KEY`. Direct search requests without the header are rejected. Keep the key out of Android, websites, GitHub and logs. The API also bounds request timeouts and disables repeatedly failing upstream engines. Tavily remains an optional managed fallback only when explicitly enabled; paid fallback stays off by default.

BITTU searches the web for explicit search requests, freshness-sensitive questions, and common factual lookups (for example, Who is ... or PM name). If an explicit/current search fails, BITTU says so instead of inventing live facts. A stable lookup may still receive a clearly labelled, unverified general-knowledge answer. Search status means configured, not that every upstream engine is currently healthy. Free Render services can sleep and cause a cold-start delay; this is a hosting limitation, not an Android microphone fault.

## Knowledge Vault and semantic retrieval

The authenticated Knowledge Vault imports PDF, DOCX, XLSX, PPTX, TXT, MD and CSV. Original binaries are processed in memory and are not stored; only extracted text chunks and safe file metadata are persisted under the signed-in user. Uploads are capped at 10 MB, PDF at 100 pages, and Office archives have decompression limits. Scanned PDFs need OCR first; legacy DOC, image, audio and video ingestion are not included in this importer.

Hybrid memory/knowledge retrieval combines PostgreSQL full-text ranking with pgvector cosine similarity. Semantic vectors are generated locally on the API host with FastEmbed and the MIT-licensed `intfloat/multilingual-e5-small` ONNX model (384 dimensions, 512-token limit, multilingual). No Gemini/OpenAI embedding API key is required and embedding calls do not incur per-request provider charges. The vectors are normalized and zero-padded to 1536 dimensions to retain the existing Supabase `vector(1536)` columns and RPC contracts; appending zeros preserves cosine similarity. The E5 model receives `query: ` prefixes for searches and `passage: ` prefixes for saved content, as required by its retrieval format. It is loaded lazily on first semantic request and cached on the running service. On the Render free instance the first model load can be slower and memory use must be monitored; lexical full-text retrieval remains the fallback if local model initialization fails. Local embeddings remain disabled until the dedicated Hindi/English smoke test and live Render memory check pass. Then set `BITTU_EMBEDDINGS_ENABLED=true` on the BITTU API service; set it back to `false` for an immediate lexical-only rollback. No paid embedding API key is used. No HAPI tables or schemas are part of this feature.

## Chat reliability diagnostics

The Android client suppresses duplicate submissions while the same normalized prompt is in flight. The OpenRouter adapter accepts both plain text and structured text-block completion content. When a provider returns no visible text, the API includes a safe `error_code` (for example, empty completion, rate limit, authentication failure, timeout, or missing configuration) rather than incorrectly labelling the failure as an internet outage. OpenRouter requests use low reasoning effort and a bounded output budget to reduce cases where reasoning consumes the entire completion-token limit.

## Assistant and search behaviour

- Say "Search the web for ..." or "Internet par ... khojo" for an explicit web search.
- Factual lookups such as "Who is ...", "official website of ...", and "Indian PM name" are routed through search when available.
- Greetings, supported offline phone commands, and broad concept explanations stay on their normal assistant path.
- For explicit or freshness-sensitive searches, if live search is unavailable BITTU reports the outage instead of guessing. Stable lookups may fall back to general model knowledge with an explicit unverified note.
- Search responses preserve the source URL and the upstream engine names returned by SearXNG. Queries are routed to relevant news, weather, currency, science, developer, image, or video categories when appropriate. A configured SearXNG instance does not mean every upstream engine is healthy or returns results.

## Supabase schema and security

The migration is `supabase/migrations/20261221080000_secure_bittu_memory_with_auth_and_idempotency.sql`.

It adds authenticated ownership (`user_id` referencing `auth.users`), request IDs, an idempotency table, and authenticated-only RLS. Never expose a Supabase service-role key in Android or this repository. Enable leaked-password protection in Supabase Auth.

## Android workspace pages

The Android UI follows the BITTU Premium Dark design system: #09090D background, #17171D surfaces, restrained #B5122A accent, and #EDEDF2 primary text. Home contains a chat composer, Live Talk, Translate/Generate/Research/Study quick actions and dedicated AI Feature Studio, Multi-AI, TIYAN and BhashaX workspaces. The five existing bottom tabs are Home, Chat, Voice, Tools and More. Their renderers now live in `BittuDashboardHomeTab.kt`, `BittuDashboardChatTab.kt`, `BittuDashboardVoiceTab.kt`, `BittuDashboardToolsTab.kt` and `BittuDashboardMoreTab.kt`; `BittuDashboard.kt` retains navigation, shared state and reusable workspace composition. Studio and TIYAN remain nested workspaces, not new bottom tabs. More groups Command Center, voice, search/photo tools, Prompt Lab, Home Studio, saved-memory shortcut, Plugin Hub, privacy and account controls. Image generation is marked Coming Soon until its provider is integrated. See docs/ANDROID_DESIGN_SYSTEM.md and docs/NEXT_GEN_ANDROID_UI_AUDIT.md.

- **BITTU Agent Studio:** create and save up to 30 custom agent profiles, add 8 built-in specialist templates, run saved agents through the current BITTU model, remix profiles, share their instructions through Android's share sheet, and delete profiles. Profiles are stored locally in private app storage and namespaced by the signed-in account. This is a reusable prompt-profile system, not a separate autonomous model runtime. It has no public marketplace, cloud sync, creator-payout or earnings feature.
- **Floating Ghost:** the overlay UI/service and `SYSTEM_ALERT_WINDOW` permission have been removed. The Home mascot remains only as static branding.
- **Photo & Poster Studio:** source code now includes an Android photo picker, a consent warning, a bounded JPEG encoder, and an authenticated `POST /vision/analyze` endpoint. The endpoint uses the enabled OpenRouter free vision route, rate-limits authenticated requests, and does not persist the uploaded image to BITTU chat memory. The external provider's processing policy still applies. Source code also includes authenticated `POST /search/images` and an HTTPS-only in-app poster thumbnail gallery backed by SearXNG image results. These flows still require a successful CI build, live SearXNG image-result verification, provider response testing, and physical Android phone testing before release.
- **Power Button Assistant:** Android VoiceInteractionService is registered as the system assistant. System `ACTION_ASSIST` and explicit session invocations open the dedicated Voice workspace and request one microphone turn; cold-start and warm `onNewIntent` paths are handled. The recognizer is released after the result/error, and this system-assistant path does not start persistent wake-word listening. Guest mode can still run supported local phone commands; cloud AI and cloud memory still require sign-in. The user must select BITTU as the default Android assistant and map Samsung Settings → Advanced features → Side button → Long press → Digital assistant → BITTU AI; the app cannot force OEM hardware-key mapping. First-run microphone permission is requested visibly.

## BhashaX Document Studio — first-party BITTU module

BhashaX V4 is included in this repository at `web/bhashax/` and is served from the BITTU web origin at `/bhashax/`. Android opens that same BITTU-hosted path in a restricted HTTPS WebView after an explicit privacy acknowledgement. The native Android PDF picker supplies files, and the existing size-limited chunked export bridge saves TXT/PDF files to Downloads/BITTU (Android 10+) or the app-specific Downloads folder on older Android versions. A browser-open fallback uses the same BITTU-hosted URL.

The module retains PDF.js text extraction, Tesseract.js OCR for scanned pages, page-by-page review, UTF-8-safe translation chunks, retry/error reporting, TXT export and Hindi / Original + Hindi PDF export. Regression tests now run in the BITTU GitHub Actions workflow.

**Privacy and limits:** MyMemory still receives extracted text for Hindi translation; OCR model/libraries are fetched from their configured CDNs. The service may apply quotas, rate limits or become unavailable. Do not upload confidential, personal, financial, medical, identity or password documents. This is not offline translation. Android's embedded WebView PDF picker, OCR, translation and export still require a real-device verification pass after the new APK is installed.


## BITTU Studio — AI Super Platform

BITTU Studio is the separate web workspace at `/studio.html`. It uses the existing BITTU Supabase web session and links to BITTU chat and the embedded BhashaX module. BITTU remains the shared assistant/orchestration layer; Studio is the product surface around its tools, not a second AI brain or separate identity system. The Studio page deliberately labels future automation, app/website builder, creator pipelines and marketplace as planned rather than live.

See `docs/AI_SUPER_PLATFORM_ARCHITECTURE.md` for component boundaries, privacy rules and rollout status.

## Security model and limits

CSS and visual styling are not security controls. BITTU's security must be enforced by the Android platform and backend. The current code includes Supabase bearer-token authentication for protected API routes, user-scoped database RLS, request/session input validation, request rate limiting, exact-origin CORS allow-listing when configured, HTTPS-only app network traffic, and server-side provider secrets. Never put model/API secrets or Supabase service-role credentials in Android code, CSS, JavaScript bundles, or the public repository.

Authenticated API rate limits are keyed by the verified Supabase user UUID and stored atomically in the provisioned Render Valkey service through the `REDIS_URL` internal connection. If Valkey is temporarily unreachable, the API degrades to a bounded in-process limiter and `/health` reports that state; this fallback is not distributed protection. RLS and bearer-token authentication remain unchanged. No application can be guaranteed “unhackable”; these controls reduce risk but do not replace updates, monitoring, and authorized security testing.

## BITTU Command Center and local plugins

- **Command Mode:** a dedicated Tools tab with Hindi/Hinglish/English command entry and one-tap native phone actions.
- **Smart Routines:** Study Sprint (volume down + 25-minute timer) and Quick Break (5-minute timer). Android Clock asks the user to review/confirm timer actions.
- **Personal Memory Vault:** save and view notes through the existing local/cloud memory path.
- **Device Status:** quick battery percentage and current network transport.
- **On-device Plugin Hub:** user-enabled launch connectors for installed apps. A connector only launches the chosen app; it does not read private messages, email, files, or app account data. Real cloud-account integrations require separate OAuth/API scopes, provider approval, and explicit user consent.

## Android voice and device controls

Run the Samsung release checklist in `docs/DEVICE_TEST_CHECKLIST.md` before distributing an APK. It covers Hindi STT language packs, microphone permissions, side-button assignment, wake-word lifecycle, Wi-Fi and mobile-data tests, first-token/first-audio measurement, PDF page/size checks, YouTube captions and Valkey health.


- Speech-to-text depends on the Android speech recognition provider, language packs, microphone permission, and device/network conditions.
- Text-to-speech depends on Hindi/English voice data being installed in Android settings.
- Wake-word and foreground voice services require user permission and can be affected by Android/OEM background and battery policies.
- Local controls (such as flashlight, dialer handoff, maps, notifications, accessibility screen reading, and supported timers/alarms) must be verified on the actual phone. A successful CI build does not prove device behavior.

## GitHub Actions and release artifacts

- **BITTU AI Quality Gate** runs Python checks/tests and Android build verification.
- **BITTU AI Android APK** builds a debug APK on pull requests. Only pushes or manual dispatches targeting `main` can create the signed release APK and Play Store AAB when signing secrets are configured.
- Required release secrets: `BITTU_KEYSTORE_BASE64`, `BITTU_KEYSTORE_PASSWORD`, `BITTU_KEY_ALIAS`, and `BITTU_KEY_PASSWORD`.
- Pull-request and non-main workflow builds never consume release signing secrets and never create a signed APK/AAB. Only `main` creates distributable signed artifacts. Do not distribute a debug APK as a production release.
- Android application ID remains `com.bittu.ai`. `android/version.properties` is the single source of truth for Play Console `versionCode`; the previous signed build was 279 and the next release is set to 280. Increment this property once for each new Play Console release.

## Development

Run Python tests:

```bash
python -m pip install -r requirements.txt
python -m unittest discover -s tests -v
```

Build the Android debug APK:

```bash
gradle -p android assembleDebug
```

Build the Play Store AAB (requires the stable release signing keystore):

```bash
gradle -p android bundleRelease
```

Repository: https://github.com/projectmy929-commits/BITTU-AI


## AI Feature Studio

The Android Home screen and Command Center expose an AI Feature Studio for:
- Simple-Hindi topic explanations, one-question-at-a-time quiz prompts, revision notes and flashcard generation through the currently configured chat model.
- YouTube URL discussion prompts. Full video understanding is not guaranteed: when public transcript/captions are unavailable, the user is asked to provide the transcript instead of receiving invented content.
- Pasted CSV/table/JSON/text analysis through the current chat model, bounded to 6,000 characters per submission.

The Feature Studio also provides shortcuts to the existing Voice, Search, Multi-AI, Tiyan, Bhasha-X, Photo Studio and Power Button workspaces. It labels image generation/editing, video/music generation, Google OAuth account access, live camera/screen sharing, temporary non-persistent chat, and direct PDF/XLSX analytics as not yet connected. The Plugin Hub currently launches installed apps; it does not access Gmail/Calendar/Drive account data. Android `versionCode` is maintained only in `android/version.properties`.


### BhashaX large-document processing (v292)
BhashaX now reads PDFs in selectable 20-page ranges instead of rejecting every document above 100 pages. PDF.js reads the actual document page count before validating the requested range; each TXT/PDF export contains only the current range, so export each batch before selecting the next. The 35 MiB file limit remains. Scanned-page OCR loads both English and Hindi Tesseract traineddata on demand. If OCR models fail to load, selectable-text extraction continues and the page shows a warning. The service-check action loads both OCR models and sends a short "Hello" sample to MyMemory to verify a real translation response. Browser online status is not treated as proof that a CDN or translation service is available. MyMemory's published anonymous usage limit is 5,000 characters/day; large translation jobs can still exhaust the free quota.
