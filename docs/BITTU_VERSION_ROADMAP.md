# BITTU Product Version Roadmap

## Product boundary

- **BITTU V1 (current focus):** A standalone personal Android assistant. It owns its Android app, API, authentication, memory, voice, search, device integrations, and provider routing.
- **HAPI-1 (separate project):** Independent AI-model research and training project. It is not a runtime dependency of BITTU V1 and has its own repository, API, database, training pipeline, checkpoints, and release criteria.
- HAPI-1 may be evaluated for a future BITTU major version only after the user explicitly chooses to integrate it and it passes model-quality, latency, security, and streaming tests.

## BITTU V1 scope

1. Stable Android app identity and safe in-place update path.
2. Reliable Hindi, English, and Hinglish text and voice interaction.
3. Low-latency chat and Live Talk with first-token and first-audio telemetry.
4. Authenticated backend, user-isolated persistent memory, and secure provider secrets.
5. Search, PDF, image, and study workflows with clear capability boundaries.
6. Device-level testing on the target Samsung phone.
7. Reproducible CI, signed release, rollback plan, and release checklist.

## Later versions

Version numbers are product milestones, not a promise that all features arrive automatically.

- **V2:** Reliability, voice quality, and memory improvements based on V1 field testing.
- **V3:** More robust tools and integrations with explicit permissions.
- **V4:** Improved personalization and agent workflows.
- **V5:** Expanded multimodal workflows after privacy and performance validation.
- **V6:** Evaluate optional HAPI-1 integration if the separate model is genuinely ready.
- **V7:** Further platform and model integration based on V6 test results.

No future version should silently make BITTU dependent on HAPI-1. Integration remains an explicit, reversible architecture decision.

## V1 provider routing

- Default order: `custom,openrouter`.
- No HAPI provider adapter is packaged or registered in BITTU V1; legacy environment values that mention `hapi` are ignored.
- Existing custom and OpenRouter credentials remain server-side.
- No Android package ID, signing identity, or database ownership is changed by this separation.

## Release gates

A V1 release is ready only after:
- Python and Android CI pass.
- Authenticated chat, memory isolation, search and document routes pass.
- Voice latency is measured from user speech end to first audible response.
- Hindi, English, and Hinglish are tested on the actual target phone.
- Existing signed APK update compatibility is verified.
- A signed release artifact is generated from the main branch.
