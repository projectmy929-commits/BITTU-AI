# BITTU AI — Android Premium Dark Design System

## Product direction
BITTU is a premium personal AI command center: simple voice-first entry, ChatGPT-like conversation access, and focused workspaces. The UI is mobile-first, compact and practical rather than a wall of repetitive colored cards.

## Color tokens

| Token | Hex | Use |
|---|---|---|
| Background | #09090D | Main app canvas |
| Surface | #17171D | Cards, bottom navigation and panels |
| Field | #202027 | Text inputs and secondary controls |
| Accent | #B5122A | Primary actions and selected states, used sparingly |
| Accent tint | #E17585 | Subtle labels and highlights |
| Primary text | #EDEDF2 | Titles and body content |
| Secondary text | #9E9EA8 | Helper copy and metadata |
| Border | #2B2B33 | Low-contrast card separation |

The mascot belongs in the brand header only. Do not repeat the skull symbol on individual feature cards.

## Navigation

Persistent bottom tabs:
1. **Home** — welcome, server status, Ask Bittu composer, Live Talk and quick actions.
2. **Chat** — conversation transcript, active model shortcut, photo selection, voice input and message send.
3. **Studio** — AI Feature Studio for study, research, YouTube companion and pasted data workflows.
4. **TIYAN** — custom agent profiles, templates, save/run/remix/share.
5. **More** — Multi-AI, BhashaX, Web Search, Photo/Poster tools, Prompt Lab, Home Studio, Command Center, Voice, saved-memory shortcut, Plugin Hub, Privacy and account controls.

Workspace pages keep the bottom navigation visible.

## Home layout order

1. BITTU logo, notification and profile shortcuts.
2. Welcome copy and server status.
3. Main Ask Bittu composer with Live Talk and Ask actions.
4. Quick Actions: Translate, Generate, Research and Study.
5. Dedicated workspace shortcuts: AI Feature Studio, Multi-AI Hub, TIYAN and BhashaX.
6. Command Center and Voice shortcuts.
7. Continue-current-chat shortcut and honest availability messaging.

## Interaction rules

- Maintain a minimum 48dp tap area wherever practical.
- Keep type readable and controls comfortable on compact Android phones.
- Use restrained accent color, consistent spacing and short transitions.
- Every visible action must route to an implemented callback or show a clear status.
- Live Talk must not claim to be listening until the user starts it; keep Stop, Mute and Wake Word controls on the Voice page.
- BhashaX remains a dedicated PDF translation/OCR workspace.
- TIYAN remains a dedicated agent builder.
- Admin content must still be protected by server-side role verification.
- The local Plugin Hub launches supported apps; it does not access those apps' private messages or account data.
- Image generation, video/GIF/music generation, external OAuth account actions, full-duplex media and true non-persistent chat must remain marked **Coming Soon** until integrated and tested.
- Avoid unrelated stock photos, mountain/waterfall artwork and mock screenshots presented as real product screens.

## Validation scope

This document describes the design system and navigation structure. It does not certify the final APK, accessibility compliance, device-specific rendering, or provider availability. Those require Android CI and physical-device testing.
