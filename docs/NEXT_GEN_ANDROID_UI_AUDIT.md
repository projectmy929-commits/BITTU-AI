# BITTU AI — Next-Generation Android UI Audit

Audit date: 2026-12-25  
Target: Native Android app package com.bittu.ai on the existing main implementation.

## Screens and existing behaviour reviewed

| Screen / flow | Existing behaviour checked | Changes in this branch |
|---|---|---|
| Home | Command-center composer, quick actions, workspace links and bottom navigation | Shared tokens, elevated composer surface, assistant status/permission note, accessibility labels |
| Chat | Existing transcript view, selected free-model shortcut, photo and voice actions | Shared transcript surface, role labels, input accessibility, existing send/model callbacks preserved |
| Voice | Orb, tap-to-speak, Live Talk, wake-word and stop/mute controls | Dedicated workspace header, voice/privacy status and one-turn system-assistant entry |
| Multi-AI | Existing free OpenRouter model catalogue, selected model persistence and fallback router | Active-model status panel, catalogue refresh status and provider-limit explanation |
| TIYAN Agent Studio | Local agent creation, templates, saved profile execution, remix/share/delete | Dedicated local-library status and empty state; profile store and model handoff preserved |
| BhashaX | Hosted translator WebView, PDF picker/download bridge and external translation disclosures | Dedicated document privacy surface and styled loading state; WebView origin/download logic preserved |
| AI Feature Studio | Study, quiz, flashcards, notes, YouTube research, pasted-data analysis and provider limits | Dedicated Studio capability status; unintegrated media features remain explicitly Coming Soon |
| Home Studio | Local WhatsApp flow drafts and on-demand AI employee tasks | Reuses shared palette, panels and touch sizing; local draft storage and AI handoff preserved |
| Photo Studio | Android photo picker, vision-analysis callback and SearXNG poster search | Dedicated visual workspace/privacy state and poster-search information state; image flow preserved |
| Search | SearXNG search prompts routed into authenticated BITTU Chat | Dedicated Research page with explicit result destination |
| Command Center | Local phone command router, routines, installed-app launcher and app connections | Local-router status and consistent surface/accessibility components |
| Settings | Previously distributed between More and Privacy | New dedicated Settings workspace for device status, voice, assistant setup, profile, privacy and account controls |
| Privacy & Security | Static backend/data disclosures | Non-clickable information panels; real Privacy Policy action only |
| Admin Console | Backend role verification, admin overview and user-id copy | Status panel and server-only role messaging preserved; visibility still gated by verified admin status |
| Power Button Assistant | RoleManager assistant selection, VoiceInteractionService/session registration and Samsung setup prompt | Cold/warm assistant invocation handling, guest/offline local commands, one-turn listen, mic permission handoff and recognizer cleanup |
| More | Secondary workspaces, app connections and account shortcuts | Settings entry and grouped navigation; Plugin Hub scope remains clear (launch apps only) |

## Shared design system

The reusable Android palette is defined in BittuDesignSystem.kt:

- Background: #070A18
- Surface: #0F152B
- Elevated surface: #1A2242
- Input surface: #0C132A
- Accent: #6A5BFF
- Violet: #B05CFF
- Cyan: #41DCEE
- Primary text: #F6F8FF
- Secondary text: #A6B3D5
- Border: #303D67

The unified composer now adds camera, gallery and PDF selection on Home and Chat. Image tasks use the authenticated vision route. Text-based PDF tasks use authenticated /documents/analyze, bounded in-memory text extraction and no PDF persistence in BITTU chat memory. Scanned/image-only PDFs are referred to BhashaX OCR or page-photo analysis.

Reusable panel, elevated-panel, input and spacing helpers are used by the Dashboard and Home Studio. The app theme uses a dark Material parent and the same red accent for system controls.

## System-assistant invocation flow

1. BittuVoiceInteractionService is registered with Android using BIND_VOICE_INTERACTION.
2. The session service receives the system assistant invocation and launches MainActivity with ACTION_ASSIST plus explicit one-turn-listening extras.
3. MainActivity recognizes both cold-start and onNewIntent invocations. It restores an existing Supabase session when available; without a session it opens guest mode for supported on-device commands only.
4. BITTU navigates to the Voice workspace and requests RECORD_AUDIO if it has not already been granted.
5. Once permission is granted, Android SpeechRecognizer captures one user turn. The recognizer is destroyed after the result or terminal error. TTS/command/AI handling uses the existing code paths.
6. This system-assistant action does not start the persistent wake-word service. Background wake-word detection remains a separate, visible, opt-in control.

### Samsung setup requirement

The app can request Android's default-assistant role but cannot silently remap a hardware key. On Samsung devices, the user must map the Side key's long-press to Digital Assistant in Samsung Settings (commonly Settings → Advanced features → Side button → Long press → Digital assistant → BITTU AI). A short press remains the phone's normal screen/power action. Menu wording can vary by One UI version.

## Functionality boundaries preserved

- Authentication, Supabase account/session handling, per-user memory, model selection, server calls and local agent profiles are not replaced with mock data.
- BhashaX remains an embedded hosted WebView. The app does not claim to own or locally execute all of BhashaX's OCR/translation providers.
- The Plugin Hub launches installed apps; it does not read their private messages, email or account data.
- Image/video/music generation and external OAuth actions remain unavailable until real providers are configured.
- AI Employee and WhatsApp Bot Builder remain on-demand/local-draft features; no 24×7 automation or live WhatsApp delivery is claimed.
- Admin permissions remain server-authorized.

## Validation boundary

This is a source-level UI audit and implementation record. Automated Android compilation, unit tests and CI are required before merge. Physical testing on Samsung Galaxy M15 5G is still required to validate the Side-key mapping, first-run microphone permission prompt, Hindi speech recognition, TTS audibility, all workspace layouts and update-in-place behaviour. This document does not claim that those physical-device checks have happened.
