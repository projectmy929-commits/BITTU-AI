# BITTU Search (SearXNG)

This directory contains the self-hosted search service used by BITTU AI.

## Render configuration

- Runtime: Docker
- Root directory: `searxng`
- Plan: Free
- Region: Singapore
- Port: `10000`
- JSON search: enabled
- Safe Search: level 1

The initial free test instance has the SearXNG limiter disabled because a Valkey connection URL has not yet been connected to the service. Do not treat this as production-secure. Enable the limiter after configuring `SEARXNG_VALKEY_URL`.

Do not commit secrets. Configure `SEARXNG_SECRET` in Render.
