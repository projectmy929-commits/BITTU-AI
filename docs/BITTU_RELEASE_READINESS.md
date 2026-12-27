# BITTU release-readiness scope

## Included in this rollout

- Additive hybrid retrieval for public BITTU memory and knowledge tables. Existing lexical full-text search remains the fallback.
- Semantic embedding generation is off by default (BITTU_EMBEDDINGS_ENABLED=false). It uses the existing Gemini API key and gemini-embedding-001 with 1536-dimensional normalized vectors. Confirm the key's free-tier/quota eligibility before enabling it; no paid usage is activated by this rollout.
- Knowledge Vault imports PDF, DOCX, XLSX, PPTX, TXT, MD and CSV. Uploaded binaries are processed in memory and are not stored; extracted text, chunks and safe metadata are saved. File size is limited to 10 MB; PDF is limited to 100 pages; Office ZIP archives have entry and decompression limits.
- SearXNG search requires a server-to-server shared secret, engine timeouts are reduced, and unstable upstream engines are disabled.
- Generic concept questions stay on the model path; explicit and freshness-sensitive searches keep the verified-search policy.

## Supported document formats

PDF, DOCX, XLSX, PPTX, TXT, MD and CSV. Scanned PDFs, old binary DOC, images, audio and video are not parsed by this importer. Scanned PDFs still require OCR before import.

## Required configuration

- Set the same random value in Render SearXNG BITTU_SEARCH_API_KEY and Render BITTU API SEARXNG_API_KEY.
- Keep BITTU_EMBEDDINGS_ENABLED=false until the existing GEMINI_API_KEY is confirmed to be on a suitable free quota/billing configuration. Enabling embeddings makes API calls to Gemini.
- No HAPI Render service, HAPI environment variables, hapi schema, or HAPI tables are modified.

## Release verification still required

- CI must pass on the final source commit.
- Confirm Render SearXNG and BITTU API deployments are both live and reject unauthenticated direct search.
- Run an authenticated search through BITTU and confirm source results.
- Sign in to the actual Samsung handset; update-install the signed APK over the existing com.bittu.ai app without uninstalling; verify certificate match before install.
- Test chat, typed memory save/search, document upload/search, Hindi/English voice recognition, TTS and wake word on-device. CI cannot replace physical-device testing.
