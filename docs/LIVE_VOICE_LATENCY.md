# BITTU Live Voice: latency measurement

## Runtime flow

Live Talk uses Android SpeechRecognizer for input, the authenticated
`POST /chat/stream` endpoint for server-side token streaming, and Android
TextToSpeech for incremental spoken output.

The server emits Server-Sent Events (`meta`, `token`, `done`, or `error`).
Custom OpenAI-compatible endpoints, Gemini, and OpenRouter free models stream
text deltas when the selected provider supports streaming. Automatic routing
tries the configured order (custom, Gemini, then OpenRouter by default). The
router only changes provider before the first visible token; after speech has
begun it fails the turn instead of mixing two different model answers.

## Instrumentation

On the Android device, capture:

```sh
adb logcat -c
adb logcat -s BITTU_VOICE:I
```

Each cloud voice turn records:
- `first_token_ms`: elapsed time from request setup to the first server text delta
  received by Android.
- `first_audio_started_ms`: elapsed time until Android TextToSpeech reports the
  first streamed utterance as started.

Backend logs record `voice_stream_first_token_ms` and
`voice_stream_complete` for server generation timings. These measurements
are intentionally separate: first text is not the same as audible output.

## Performance target and acceptance

The 390–630 ms figure is a target for first audio, not an achieved benchmark.
Do not advertise it until repeated real-device tests show the median and
p95 on both Wi-Fi and mobile data. Test natural Hindi, Hinglish, English,
short commands, long questions, noisy rooms, model fallback, and interrupted
speech. Record ASR end-of-speech to first audio separately from total answer
duration.

Streaming reduces the wait for the full answer, but actual first audio still
depends on Android speech recognition, Supabase authentication/memory, Render
wake-up, network, model queue time, token cadence, and the phone's TTS engine.
Automatic barge-in (speaking over BITTU to interrupt it) remains separate from
the notification's Stop speaking control.

## Device-side responsiveness and controls

Live Talk creates one SpeechRecognizer and installs one listener for the
foreground service lifetime. After each final result or recoverable error it
starts a new recognition request on that same object; it does not destroy and
recreate the recognizer after each turn. The object is destroyed when the
session ends or hands microphone ownership back to the wake-word service.
The app's manual Listen flow similarly reuses one recognizer for the Activity
lifetime. A single one-time engine switch is permitted only when the on-device
recognizer reports that a requested language model is unavailable.

On Android 14+ BITTU requests automatic language detection and switching without
restricting Android to a two-language allow-list. The actual languages still
depend on models supported and installed by the phone's RecognitionService.
Spoken output selects a matching script/locale and uses the detected BCP-47
language tag for Latin-script languages; pronunciation quality depends on
voices installed in the selected Android TTS engine. Partial transcripts update
the visible listening state, but phone actions run only after final recognition
to avoid acting on a guess.

Simple time, date and battery questions are resolved locally before the AI
server. Screen brightness is also local after the user grants Android's
special \`Modify system settings\` permission. Torch still requires camera
permission. Calls and SMS keep their picker/composer confirmation flows.

The streaming request sets a short spoken-response style and retains the
configured provider order. Gemini API availability and pricing depend on the
configured Google project and its quota/billing settings; OpenRouter free
routing is constrained to free model IDs. Set `BITTU_FREE_ONLY=true` on the
backend to restrict all router paths to OpenRouter's free route.
