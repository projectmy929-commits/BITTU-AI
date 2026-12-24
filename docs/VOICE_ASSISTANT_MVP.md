# BITTU Flow — voice-first assistant MVP

## Implementation plan

1. Add a separate, responsive voice workspace without replacing the existing BITTU chat page.
2. Keep speech capture/playback, deterministic local actions, local persistence, and server-backed AI replies in separate modules.
3. Reuse BITTU's authenticated \`/providers\` and \`/chat\` API for configured model providers; never expose a provider key in the browser.
4. Provide a visible demo mode. Keep Google Calendar and Gmail disconnected until their OAuth flows and server-side permissions are implemented.
5. Add automated parser/safety tests and a manual voice checklist.

## File tree

\`\`\`text
web/
  assistant.html              # New BITTU Flow page
  assistant.css               # Isolated responsive theme
  assistant.js                # Speech UX, persistence, view rendering and API adapter
  assistant-core.js           # Pure intent/date/contact parsing helpers
  config.js                   # Public API base URL; no secrets
  package.json                # Node test command
  tests/
    assistant-core.test.mjs   # Date, ambiguity, draft, cancellation, duplicate and injection tests
.env.example                  # Server-only variable template
docs/
  VOICE_ASSISTANT_MVP.md      # This setup and verification guide
\`\`\`

## Stack and boundaries

- **UI:** Vanilla HTML, CSS and ES modules. BITTU already serves a static \`web/\` frontend, so this adds a page without a framework migration or a second frontend build pipeline.
- **Voice input:** Browser \`SpeechRecognition\` / \`webkitSpeechRecognition\`, started only by a Push to talk button. The transcript is placed in an editable text area and is not submitted until the user presses Send.
- **Spoken output:** Browser \`speechSynthesis\`, with Read back and Stop audio controls.
- **Local actions:** \`assistant-core.js\` parses a small allow-list of explicit intents. Notes, shopping items, reminders and local drafts are stored in browser \`localStorage\`. These actions do not call the model.
- **AI Q&A:** The UI adapter calls BITTU's existing authenticated FastAPI \`/chat\` route. Provider availability is read from \`/providers\`; provider credentials remain on the server.
- **Time:** Relative dates are resolved using the configured IANA time zone, not a hard-coded UTC offset.
- **Data boundary:** No raw microphone recording is persisted. Browser speech recognition may process microphone audio through the browser's speech service. In personal mode, submitted text is sent to BITTU's API and onward to whichever model provider the server uses.

The model cannot invoke the local action parser, issue calendar writes, send email, or authorize an action from retrieved content. This MVP deliberately keeps local side effects outside model output. That prevents email text from being treated as executable instructions. The browser-local data is not synced to an account and is not shared between devices.

## Local setup

Requirements: Python 3.11+, Node.js 22+, and a modern browser.

1. Install the existing BITTU API dependencies:

   \`\`\`bash
   python -m venv .venv
   # macOS/Linux:
   source .venv/bin/activate
   # Windows PowerShell:
   # .venv\\Scripts\\Activate.ps1
   pip install -r requirements.txt
   cp .env.example .env
   \`\`\`

2. Configure the server-side Supabase URL and publishable key in \`.env\`. For a live AI test, configure a provider key and include that provider in \`AI_PROVIDER_ORDER\`. Never put model keys in \`web/config.js\`, HTML, JavaScript, or the APK.

3. Set the exact local web origin in \`CORS_ALLOWED_ORIGINS\`, then start the API:

   \`\`\`bash
   python -m uvicorn backend.api_server:app --reload --host 127.0.0.1 --port 8000
   \`\`\`

4. For a local frontend run, change the public \`apiBase\` in \`web/config.js\` to \`http://127.0.0.1:8000\`. Then serve the static web folder:

   \`\`\`bash
   cd web
   python -m http.server 4173
   \`\`\`

   Open \`http://127.0.0.1:4173/assistant.html\`. Demo mode works without signing in. To test live AI, sign in on the main BITTU page, switch to Personal mode, and select an available provider.

5. Run the web tests from the repository root:

   \`\`\`bash
   npm test --prefix web
   \`\`\`

## Model provider setup

BITTU already has server-side provider adapters for the supported providers. The assistant page lists only providers that the authenticated API reports as both available and enabled for routing.

- **OpenAI:** Set \`OPENAI_API_KEY\` on the API host and add \`openai\` to \`AI_PROVIDER_ORDER\`.
- **Gemini:** Set \`GEMINI_API_KEY\` on the API host and add \`gemini\` to \`AI_PROVIDER_ORDER\`. The current default model in BITTU's adapter is \`gemini-3.8-flash\`; override it with the server-side \`GEMINI_MODEL\` setting when needed.
- **Self-hosted/custom:** Set \`BITTU_MODEL_BASE_URL\`, \`BITTU_MODEL_NAME\`, and optionally \`BITTU_MODEL_API_KEY\`; keep \`custom\` enabled in \`AI_PROVIDER_ORDER\`.
- **OpenRouter:** Set \`OPENROUTER_API_KEY\` and keep \`openrouter\` enabled in \`AI_PROVIDER_ORDER\`.

The page does not contain model credentials. If the account is signed out, the server has no available configured provider, or the provider fails, the page reports the failure instead of presenting a demo reply as a live answer. Provider calls and API credentials have not been verified as part of this code-only change.

## Demo mode and action behavior

| Request | MVP behavior |
|---|---|
| Add milk and bread to shopping list | Saves both items locally; undo is available |
| Make a note | Saves a local note |
| Remind me tomorrow at 9 AM | Resolves the date/time in the selected time zone and saves a local reminder |
| Calendar query | Shows sample events only in Demo mode |
| Schedule a meeting | Resolves time zone and contact; ambiguous names ask the user to choose; requires explicit confirmation |
| Change that to 4 PM | Edits the pending meeting and invalidates its previous idempotency key |
| Confirm / cancel | Confirms only a current pending demo event, or cancels it without execution |
| Draft an email | Saves a local unsent draft; it is not placed in Gmail and is never sent |
| Read that back / stop speaking | Uses browser speech synthesis controls |

Every calendar proposal shows date, time, time zone, duration, demo calendar and attendee before confirmation. Confirmed events are stored in the demo calendar on this device only. Repeated confirmation cannot execute the cleared pending action, and event details are checked for duplicates before insertion.

### Reminder limitation

Reminders are checked while the assistant page is open. Browser notifications are optional and require permission. No service worker push, server scheduler or background delivery is implemented, so BITTU does **not** promise reminders after the tab is closed or the browser is stopped.

## Google Calendar and Gmail status

**Not integrated or verified in this MVP.** The page labels both services as disconnected. Demo calendar data is sample data, and Gmail drafts stay in local browser storage. No invitation is sent and no email is sent.

A production integration still needs:

1. A Google Cloud project with Calendar API and Gmail API enabled, an OAuth consent screen, and a Web OAuth client.
2. An allow-listed production origin and a backend OAuth callback endpoint. The callback path must be chosen when that server flow is implemented; do not create or share a client secret in the browser.
3. Server-side OAuth state validation, encrypted per-user refresh-token storage, token refresh/revocation and a Disconnect action. Identity must be taken from the verified Supabase user, not a client-supplied user ID.
4. Calendar read scope first; request event-write scope only when the user enables scheduling. Before creating an event, display the exact date, time, zone, duration, calendar and attendees and require a fresh confirmation.
5. Gmail draft capability only after a Gmail OAuth flow is implemented. Keep the application-level send capability off by default. Any later send must have a separate user approval.
6. Tests for ambiguous contacts/calendars, expired OAuth tokens, idempotent writes, disconnect, and untrusted event/email content.

Until those steps are implemented and tested, real Calendar and Gmail account operations are unavailable.

## Privacy and security

- The browser does not save microphone recordings. Browser speech recognition may send audio to the browser/vendor speech service.
- In Personal mode, the text submitted to BITTU's chat endpoint is stored according to the existing BITTU chat/memory behavior and sent to the server-configured model provider.
- Notes, shopping list, reminders, local demo events and local email drafts are stored on this device in \`localStorage\`; use **Clear device data** to remove them.
- Do not store API keys or Google refresh tokens in the browser.
- No arbitrary shell, arbitrary URL fetch or general browser-control tools are exposed.
- Email body text is treated as content only. It is never reinterpreted as permission to execute an action.
- This page does not implement multi-user cloud persistence for its local items. Local storage is scoped to the browser profile/device.

## Automated tests and manual voice checklist

Run:

\`\`\`bash
npm test --prefix web
\`\`\`

The suite covers shopping list intent, timezone-aware tomorrow reminders, ambiguous contacts, event proposal detail, time edits, unsent email drafts, cancellation intent, duplicate-event detection and hostile instructions embedded in email body text.

Manual checklist:

- [ ] Open the page over HTTPS (or localhost) and confirm the mic is idle on load.
- [ ] Tap Push to talk; verify the listening indicator appears only while capture is active.
- [ ] Speak a short sentence; verify the transcript appears in the text box and can be edited before Send.
- [ ] Deny microphone permission; verify a clear error and typed-input fallback.
- [ ] In a browser without SpeechRecognition, verify typed input remains usable.
- [ ] Submit a reply and use Read back; tap Stop audio during playback.
- [ ] Set a reminder a minute ahead and keep the tab open; check the in-page or permitted browser notification.
- [ ] Close the tab and verify the UI/docs make no background-delivery promise.
- [ ] Switch between Demo and Personal modes and confirm demo events are labeled as sample data.
- [ ] Sign in and test an available server provider only after the server reports it as available.

## Verification status

This page is an MVP, not a completed Google Workspace integration. Automated Node tests are added to the repository CI workflow. Manual microphone/playback checks and real OpenAI/Gemini provider calls require a browser, account session, API credentials and device permissions; those are reported separately and must not be assumed passed.
