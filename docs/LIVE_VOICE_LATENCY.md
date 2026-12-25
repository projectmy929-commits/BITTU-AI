# BITTU Live Voice: latency measurement

## Runtime flow

Live Talk uses Android SpeechRecognizer for input, the authenticated
`POST /chat/stream` endpoint for server-side token streaming, and Android
TextToSpeech for incremental spoken output.

The server emits Server-Sent Events (`meta`, `token`, `done`, or `error`).
Custom OpenAI-compatible endpoints and OpenRouter free models stream deltas.
The router only changes provider before the first visible token; after speech
has begun it fails the turn instead of mixing two different model answers.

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

On Android 12+ the service uses the on-device speech recognizer when the
handset reports it is available. If that recognizer fails with a non-silence
error (for example, a missing Hindi offline model), the service switches once
to the system recognizer. Partial transcripts update the visible listening
state, but phone actions run only after final recognition to avoid acting on
a guess.

Simple time, date and battery questions are resolved locally before the AI
server. Screen brightness is also local after the user grants Android's
special \`Modify system settings\` permission. Torch still requires camera
permission. Calls and SMS keep their picker/composer confirmation flows.

The streaming request sets a short spoken-response style but retains the
existing configured provider order. It does not silently select a paid model.
