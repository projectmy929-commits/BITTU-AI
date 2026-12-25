# BITTU AI — Personal Assistant Phase 1

This phase upgrades the existing Android/Kotlin, FastAPI, Supabase and AI-router architecture. The Android application ID and namespace remain \`com.bittu.ai\`.

## Implemented in the current development branch

- Authenticated \`POST /chat/stream\` streams text deltas to Android as Server-Sent Events while the final conversation turn is stored in the existing Supabase memory path.
- Android queues sentence-sized text chunks to TextToSpeech as they arrive. The notification includes a Stop speaking action. The JSON \`/chat\` route remains available for normal chat.
- Live voice requests identify themselves with \`voice_mode=true\`. The AI prompt requests natural Hindi/Hinglish (or the user's language), a short spoken first answer, and no unnecessary markdown or long preamble.
- The AI router streams from the configured owner-hosted custom provider first and the configured OpenRouter free route according to the existing provider order. It only falls back before any visible token, avoiding mixed answers after speech has started.
- Android 12+ prefers its on-device speech recognizer when available. A non-silence failure (such as a missing Hindi offline language pack) switches once to the normal system recognizer. Partial results update the listening status; phone actions wait for final recognition.
- Voice network work uses a small worker pool so session restore and memory sync are less likely to block a live turn.
- Local time, date and battery responses bypass AI APIs. Brightness can be adjusted after the user grants Android's special Modify system settings permission. Existing Torch, volume, app launch, timer/alarm, Wi-Fi/Bluetooth settings, contact-picker and SMS composer flows remain.

## Privacy, permissions and confirmation

- API keys and Supabase credentials remain server-side; no secret values are added to Android.
- No Render secret values are read or printed by this change.
- Brightness permission is requested through Android Settings and is never silently enabled.
- Torch requires camera permission.
- Calls and SMS open the existing contact picker/dialer/composer; BITTU does not silently place a call or send a message.
- Wi-Fi/Bluetooth commands open Android settings rather than attempting restricted background toggles.
- Screen-reader/accessibility permissions remain user-controlled.

## Latency expectations

The stream endpoint reduces time-to-first-audible-output by speaking sentence-sized chunks before the whole answer is complete. It does not guarantee a fixed end-to-end delay. Supabase authentication, memory reads, Render cold starts, network quality, provider queues, free-tier rate limits, ASR finalization and the handset's TTS engine still contribute.

A 390–630 ms first-audio result is a target only. Do not claim it is achieved until repeated Samsung Galaxy M15 5G tests measure median and p95 for Hindi, Hinglish and English on both Wi-Fi and mobile data. Keep ASR-finalization, server-first-token, Android-first-audio and full-answer-complete timings separate.

## Not yet claimed as complete

This branch does not yet provide guaranteed always-on listening, automatic barge-in by speaking over BITTU, universal cross-app automation, unrestricted background Wi-Fi/Bluetooth toggles, or a signed production APK. These require separate Android lifecycle/permission work, real-device tests and the original protected release-signing credentials.

## Release gates

1. Python tests and dependency checks.
2. Android unit tests and debug APK build.
3. Samsung Galaxy M15 5G tests for Hindi/Hinglish recognition, on-device fallback, TTS chunk order, wake-word lifecycle, Stop speaking, brightness permission, Torch permission and app launching.
4. Verify the installed APK's application ID, signing certificate and current version code before update.
5. Build a signed update only with the original protected keystore and signing secrets. Never generate a new key for an update.
