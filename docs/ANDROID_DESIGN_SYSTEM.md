# BITTU AI — Android Premium Dark Design System

## Product direction
BITTU is a premium personal AI command center: Google Assistant-like clarity, ChatGPT-like conversational access, and distinct workspaces for each tool. The UI is mobile-first, compact and functional. It is not a grid of repetitive red/black cards.

## Color tokens

| Token | Hex | Use |
|---|---|---|
| Background | #09090D | Main app canvas |
| Surface | #17171D | Cards, bottom navigation and panels |
| Field | #202027 | Text inputs and secondary controls |
| Accent | #B5122A | Primary actions, selected states and small emphasis |
| Accent tint | #E17585 | Labels and subtle highlights |
| Primary text | #EDEDF2 | Titles and body content |
| Secondary text | #9E9EA8 | Helper copy and metadata |
| Border | #2B2B33 | Low-contrast card/input separation |

Use the red accent sparingly. Do not color every card red. The mascot/skull identity belongs in the logo, not repeated on every feature card.

## Navigation

Persistent bottom tabs:
1. **Home** — assistant status, composer, Live Talk, quick actions and key workspaces.
2. **Chat** — conversation transcript, model selector, photo attachment, voice input and send.
3. **Studio** — AI Feature Studio study/research/data workflows.
4. **TIYAN** — custom agent profiles, templates, save/run/remix/share.
5. **More** — Multi-AI, BhashaX, web search, photo tools, Prompt Lab, Home Studio, Command Center, Voice, saved-memory shortcut, Plugin Hub, Privacy and account controls.

Each workspace opens its own focused page while the bottom navigation remains available.

## Home composition order

1. Brand header, notifications and profile shortcuts.
2. Welcome message and assistant/server status.
3. Main “Ask Bittu” composer with Live Talk and Ask actions.
4. Quick Actions: Translate, Generate, Research and Study.
5. Dedicated workspaces: AI Feature Studio, Multi-AI Hub, TIYAN AI and BhashaX.
6. More tools and a shortcut to the current conversation.
7. Keep the content vertically scrollable for compact Android phones.

## Interaction and content rules

- Keep tap targets at least 48dp high where practical.
- Maintain readable text, comfortable spacing and strong contrast.
- Use short transitions only; avoid decorative motion that delays interaction.
- Feature cards are navigational shortcuts, not fake buttons.
- Chat uses the existing authenticated BITTU request pipeline; selecting a model updates the current model preference.
- Live Talk must not claim to be listening until the user starts it. Keep Stop, Mute and Wake Word controls on the Voice page.
- BhashaX remains a dedicated translation/PDF workspace.
- TIYAN remains a dedicated agent builder.
- Admin content remains protected by server-side role verification.
- Gmail/Calendar/Drive private-data access is not available merely because an app is installed; local Plugin Hub only launches supported apps.
- Image generation, video/GIF/music generation, external OAuth account actions, live camera streaming and true non-persistent chat must be marked **Coming Soon** until their providers and permissions are implemented and tested.
- Do not use unrelated stock photos, mountain/waterfall artwork or placeholder screenshots as app content.

## Validation scope

This document records the implemented design direction. It does not certify the final APK, Android accessibility compliance, real-device rendering, or provider availability. Those require Android CI plus physical-device testing.
