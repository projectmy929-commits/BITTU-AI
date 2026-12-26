# BITTU AI — Samsung device release checklist

Run this checklist on the actual Samsung phone after installing the candidate APK. CI success is not proof of device compatibility.

## Before testing

- [ ] Confirm Android app ID is \`com.bittu.ai\`.
- [ ] Install as an update over the existing BITTU app; do not uninstall the previous app.
- [ ] Confirm the signing certificate matches the installed release before updating.
- [ ] Confirm release versionCode is the single value in \`android/version.properties\`.
- [ ] Confirm microphone permission is granted only after the Android prompt.
- [ ] Confirm Android Speech Services has Hindi (India) and English (India) recognition data installed; test the selected speech provider explicitly.
- [ ] Confirm a Hindi and an English TextToSpeech voice are installed.

## Side-button and wake-word

- [ ] In Samsung Settings → Advanced features → Side button, assign long press to Digital assistant where supported.
- [ ] Select BITTU AI as the Android digital assistant.
- [ ] Test one side-button invocation from a locked/idle state and one while the app is open.
- [ ] Test the on-device wake-word service with the screen on and after screen-off; record battery restrictions or OEM process stops.
- [ ] Confirm the visible microphone foreground-service notification appears and Stop listening releases the microphone.

## Live Talk

- [ ] Test Hindi, Hinglish and English recognition separately.
- [ ] Confirm the listening status appears while speech is being captured.
- [ ] Ask one short question and record mic end → first API token → first audible TTS timings from \`BITTU_VOICE\` logs.
- [ ] Confirm BITTU starts speaking before the entire answer finishes arriving.
- [ ] Confirm the next turn is not recognized over BITTU's speaking audio.
- [ ] Test Stop speaking and Stop listening separately.
- [ ] Test one provider-timeout and one model-not-configured response; verify Hindi error messages.

## Network matrix

- [ ] Repeat the same short chat over Wi-Fi.
- [ ] Repeat over mobile data with Wi-Fi disabled.
- [ ] Record first-token and first-audio latency separately; do not combine them.
- [ ] Confirm no duplicate chat messages after retry or reconnect.
- [ ] Confirm local commands such as time, battery, flashlight and timer work without the model host.

## Knowledge Vault and semantic retrieval

- [ ] Add one text-based PDF (under 10 MB and 60 pages) from Tools → Personal Memory Vault.
- [ ] Add a DOCX containing paragraphs and a table; verify both are searchable.
- [ ] Add a PPTX with multiple slides and an XLSX with multiple sheets; verify extracted content.
- [ ] Add a CSV/TSV/TXT file and confirm text chunks are indexed.
- [ ] Confirm a legacy .doc/.xls or unsupported file is rejected with a clear message.
- [ ] Confirm a scanned/image-only PDF asks the user to run BhashaX OCR first.
- [ ] Search using paraphrased Hindi/English wording and verify relevant memory/document chunks are returned.
- [ ] Verify that when free embeddings are unavailable the API reports keyword_fallback and stored text remains searchable.
- [ ] Sign in as a second test account and confirm the first account's memories/documents are not visible.
- [ ] Confirm original files are not stored; only extracted text chunks and metadata appear in the Knowledge Vault.

## Documents, search and YouTube

- [ ] Confirm a PDF under 5 MB and no more than 20 pages can be analyzed.
- [ ] Confirm a PDF over 5 MB or over 20 pages is rejected on-device before upload.
- [ ] Confirm scanned/image-only PDFs show the existing OCR limitation clearly.
- [ ] Test a search-sensitive question while SearXNG is unavailable and confirm BITTU says live search is unavailable instead of guessing.
- [ ] Share a YouTube link, paste captions, and confirm a valid summary.
- [ ] Leave the transcript empty and confirm the UI tells the user to paste captions; no URL scraping should occur.

## Security and memory

- [ ] Confirm normal API requests use the authenticated Supabase bearer token.
- [ ] Confirm two accounts never see each other's stored memory.
- [ ] Confirm user rate limits are stored in Valkey; inspect \`/health\` for \`rate_limiter=valkey\`.
- [ ] If Valkey is unavailable, confirm health reports degraded/local fallback rather than claiming distributed protection.
- [ ] Confirm admin routes remain UUID-allowlist-only.

## Sign-off

Record device model, Android/One UI version, speech provider, network type, test date, first-token median/p95, first-audio median/p95, and every failed case. Do not publish a latency target until these repeatable device measurements pass.
