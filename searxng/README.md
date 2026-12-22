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
- Bot limiter: enabled
- Valkey: Render Key Value (private connection)

Render environment variables (configured in the service, not committed here):
- `SEARXNG_SECRET`
- `SEARXNG_PORT=10000`
- `SEARXNG_BIND_ADDRESS=0.0.0.0`
- `SEARXNG_LIMITER=true`
- `SEARXNG_VALKEY_URL`
- `SEARXNG_CONTACT_URL`

The limiter configuration is based on the SearXNG upstream defaults. Only loopback networks are trusted as proxies; do not add broad or unverified proxy ranges. The missing forwarded-IP warning can occur on internal health checks that do not carry proxy headers. Real public requests must be verified through Render's proxy headers before changing trusted proxy ranges.

Do not commit secrets.
