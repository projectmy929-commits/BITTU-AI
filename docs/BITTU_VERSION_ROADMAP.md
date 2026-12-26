# BITTU Product Version Roadmap

## Product boundary

- **BITTU V1:** A standalone personal Android assistant. It owns its Android app, API, authentication, memory, voice, search, device integrations and provider routing.
- BITTU is built and released independently. Its runtime uses only provider adapters registered inside this repository and configured on the BITTU server.

## BITTU V1 scope

1. Stable Android app identity and safe in-place update path.
2. Reliable Hindi, English and Hinglish text and voice interaction.
3. Low-latency chat and Live Talk with first-token and first-audio telemetry.
4. Authenticated backend, user-isolated persistent memory and secure provider secrets.
5. Search, PDF, image and study workflows with clear capability boundaries.
6. Device-level testing on the target Samsung phone.
7. Reproducible CI, signed release, rollback plan and release checklist.

## Later versions

Version numbers are product milestones, not a promise that all features arrive automatically.

- **V2:** Reliability, voice quality and memory improvements based on V1 field testing.
- **V3:** More robust tools and integrations with explicit permissions.
- **V4:** Improved personalization and agent workflows.
- **V5:** Expanded multimodal workflows after privacy and performance validation.
- **V6:** Improve model-provider selection, routing observability and response quality.
- **V7:** Further platform capabilities based on measurable user needs and release tests.

## V1 provider routing

- Default order: `custom,openrouter`.
- Only provider adapters registered in BITTU's provider registry can be loaded or enabled.
- Environment defaults and saved routing changes are validated against that registry.
- Provider credentials remain server-side.

## Release gates

A V1 release is ready only after:
- Python and Android CI pass.
- Authenticated chat, memory isolation, search and document routes pass.
- Voice latency is measured from user speech end to first audible response.
- Hindi, English and Hinglish are tested on the actual target phone.
- Existing signed APK update compatibility is verified.
- A signed release artifact is generated from the main branch.
