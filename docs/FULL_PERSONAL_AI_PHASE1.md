# BITTU AI — Personal Assistant Phase 1

This implementation is a backward-compatible upgrade on top of the existing Android/Kotlin, FastAPI, Supabase and AI-router architecture. It keeps the Android application ID/namespace as \`com.bittu.ai\`.

## Implemented in this phase

- Android voice input prefers the platform on-device speech recognizer on Android 12+ when the device reports it is available. If the device's on-device language pack fails, BITTU falls back once to the normal Android speech recognizer.
- Partial speech results update the chat status so the user can see that BITTU is listening; actions still wait for the final recognition result.
- Voice requests are sent with an explicit \`voice_mode\` flag. The AI brain is instructed to answer in the user's language using short, natural spoken sentences instead of verbose chat formatting.
- Voice requests use a dedicated worker in a small pool so a cloud-memory restore/sync job is less likely to block a live conversation.
- The voice API accepts an optional server-side \`BITTU_VOICE_FAST_MODEL\`, but only when it matches the existing free-only OpenRouter model-ID policy. It is intentionally unset by this code change: the deployed model/provider configuration and its data terms must be reviewed before selecting a public free endpoint for personal conversations. If it is unset, the existing configured provider order is preserved.
- The local phone command router answers time/date/battery questions without a model API call.
- Screen brightness can be adjusted locally after the user explicitly grants Android's special "Modify system settings" permission.
- Existing Torch permission, app-launch, volume, alarm/timer, Wi-Fi/Bluetooth settings, call picker and SMS composer flows are preserved.

## Privacy and confirmation boundaries

- No provider secret or Supabase service-role key is shipped to Android.
- This change does not read or print Render secret values.
- Brightness permission is requested through Android Settings and is not silently enabled.
- Calls and SMS still open a picker/dialer/composer. BITTU does not silently place a call or send a message.
- Wi-Fi and Bluetooth commands open Android settings rather than attempting restricted background toggles.
- Screen-reading and accessibility protections already present in the app remain in force.

## Latency expectations

The production API's existing timing logs show that request latency is not only speech recognition: Supabase authentication, the selected model, fallback, and conversation persistence all contribute. One observed request on 25 December 2026 took about 4.6 seconds server-side; historical outliers were longer. On-device recognition and local commands remove some network work, while concise voice prompts reduce unnecessarily long answers. Neither can guarantee a fixed end-to-end latency: network quality, provider queueing, free-tier rate limits, Android language-pack availability and Render cold starts remain external variables.

Do not promise sub-second full conversations unless physical Samsung measurements establish it. A first partial acknowledgement and a fast local command are separate measurements from the completed AI response.

## Not claimed as complete

This phase does not yet deliver true full-duplex streaming speech-to-speech, universal cross-app control, guaranteed always-on listening, arbitrary unattended automation, or a signed production APK. These require separate Android lifecycle/permission work, real-device validation and protected release-signing credentials.

## Validation and release gates

1. Python unit tests and quality checks.
2. Android unit tests and debug APK build.
3. Manual Samsung Galaxy M15 5G tests for Hindi/Hinglish dictation, offline-recognizer fallback, TTS, wake-word lifecycle, brightness permission, Torch permission, and app-launch commands.
4. Confirm the release \`applicationId\`, signing certificate, and \`versionCode\` against the currently installed APK.
5. Build the signed update only with the original protected signing keystore/secrets. Do not regenerate or replace the signing key.
