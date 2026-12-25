# Archived: HAPI-1 is not part of BITTU V1

> This document is retained only as historical context. **Do not apply its old
> BITTU Render environment-variable instructions.** Those instructions are
> obsolete and would re-couple the two projects.

## Current architecture

- BITTU V1 is an independent Android assistant with its own API, auth, memory,
  search, voice, and provider routing.
- HAPI-1 is a separate model-training project with its own repository and
  service lifecycle.
- The BITTU V1 provider registry does not ship a HAPI adapter. HAPI keys and
  endpoints are not needed by BITTU and must remain in the HAPI project.
- BITTU V1 routing defaults to `custom,openrouter`; HAPI cannot be selected
  through `AI_PROVIDER_ORDER` or `AI_DEFAULT_PROVIDER`.

## Future evaluation

HAPI-1 can be evaluated for an optional integration in a later BITTU major
version only after a trained checkpoint, repeatable Hindi/English quality
results, persistent storage, streaming support, security review, and latency
measurements are available. Integration requires an explicit architecture
decision and dedicated tests. No current BITTU deployment should be configured
with `HAPI_BASE_URL`, `HAPI_API_KEY`, or `AI_DEFAULT_PROVIDER=hapi`.

See [BITTU V1–V7 roadmap](BITTU_VERSION_ROADMAP.md) for the current product
boundary and release criteria.
