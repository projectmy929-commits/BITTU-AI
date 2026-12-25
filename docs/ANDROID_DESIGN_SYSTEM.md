# BITTU AI — Nebula Design System

## Brand direction

BITTU is a friendly, capable Hindi-first personal AI assistant. The interface uses a quiet dark navy foundation, electric indigo actions, violet highlights and cyan guidance accents. The ghost mascot is the only primary brand character; feature screens use simple labels and icons instead of repeated mascots.

## Shared color tokens

| Token | Hex | Use |
|---|---|---|
| Background | #070A18 | Main app canvas |
| Surface | #0F152B | Cards, navigation and panels |
| Elevated surface | #1A2242 | Emphasis panels |
| Input | #0C132A | Composer and fields |
| Primary accent | #6A5BFF | Main actions and selected states |
| Violet | #B05CFF | Secondary highlights |
| Cyan | #41DCEE | Status, focus and assistant details |
| Primary text | #F6F8FF | Headings and body text |
| Secondary text | #A6B3D5 | Helper text and metadata |
| Border | #303D67 | Subtle separation |
| Success | #47CF97 | Confirmed healthy/complete states |
| Warning | #FFBE52 | Caution and pending states |

Tokens live in `BittuDesignSystem.kt`. Native Dashboard, Chat, Voice, More, Home Studio and supporting workspace surfaces must use these shared tokens rather than introduce local palette values.

## Navigation

The five persistent tabs are:
1. **Home** — one clear question composer, camera/gallery/PDF actions, voice entry and a few popular features.
2. **Chat** — conversation history, question input, attachment actions and send.
3. **Voice** — Live Talk, Hey Bittu, stop, mute and assistant setup.
4. **Tools** — phone commands and routines.
5. **More** — all remaining workspaces, profile, settings, privacy and account actions.

Workspace-specific controls stay inside their own pages. The Admin Console remains a separate route exposed only after server-side role verification.

## Unified question composer

The Home and Chat composers expose three attachment actions beside the question field:
- **Camera:** capture a new photo and ask BITTU to describe it, read visible text, translate visible text or answer a custom question.
- **Gallery:** choose an existing image and use the same actions.
- **PDF:** choose a PDF and summarize, translate to Hindi, extract key points or ask a custom question.

Photos are sent to the authenticated `/vision/analyze` endpoint. Text-based PDFs are sent to authenticated `/documents/analyze`, which extracts a bounded amount of selectable text in memory, calls the configured AI route, and does not store the uploaded PDF in BITTU chat memory. PDF uploads are limited to 5 MB and analysis processes up to 20 pages / 30,000 extracted characters. Scanned/image-only PDFs need BhashaX OCR or page photos; the PDF text route does not claim OCR.

## Interaction rules

- Keep important touch targets at least 48dp high.
- Use short Hindi labels where they clarify actions.
- Show a real loading state while selected content is being processed.
- Explain when an attachment will be sent to an external AI provider; do not upload until the user chooses an action.
- Do not persist the source image/PDF to BITTU cloud memory.
- Preserve clear empty, success and error states.
- Every visible action must open a working route or clearly disclose that the integration is not yet available.
- Preserve all Admin backend authorization and account separation.

## Validation scope

This document describes the intended shared visual system and composer contract. Android CI and on-device Samsung testing are still required to validate camera intents, gallery URI access, PDF picker behaviour, Hindi rendering, accessibility and real provider responses.
