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
