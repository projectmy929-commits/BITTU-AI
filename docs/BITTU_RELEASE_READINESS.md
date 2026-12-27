# BITTU release-readiness scope

## Included in this rollout

- Additive hybrid retrieval for public BITTU memory and knowledge tables. Existing lexical full-text search remains the fallback.
- Semantic embedding generation uses local FastEmbed CPU inference with the MIT-licensed multilingual E5-small ONNX model (384-d normalized vectors, 512-token maximum, query/passage prefixes). The normalized vectors are zero-padded to 1536 dimensions to keep the existing pgvector(1536) schema/RPCs intact; cosine distance is unchanged by the added zero dimensions. No paid embedding API is called. E5 query and passage prefixes are applied separately; model loading is lazy and the Render free service's RAM/first-request latency must be monitored.
- Knowledge Vault imports PDF, DOCX, XLSX, PPTX, TXT, MD and CSV. Uploaded binaries are processed in memory and are not stored; extracted text, chunks and safe metadata are saved. File size is limited to 10 MB; PDF is limited to 100 pages; Office ZIP archives have entry and decompression limits.
- SearXNG search requires a server-to-server shared secret, engine timeouts are reduced, and unstable upstream engines are disabled.
- Generic concept questions stay on the model path; explicit and freshness-sensitive searches keep the verified-search policy.

## Supported document formats

PDF, DOCX, XLSX, PPTX, TXT, MD and CSV. Scanned PDFs, old binary DOC, images, audio and video are not parsed by this importer. Scanned PDFs still require OCR before import.

## Required configuration

- Set the same random value in Render SearXNG BITTU_SEARCH_API_KEY and Render BITTU API SEARXNG_API_KEY.
- Keep BITTU_EMBEDDINGS_ENABLED=false until the dedicated Hindi/English model smoke test passes and Render free-instance RAM/latency are checked. Then enable BITTU_EMBEDDINGS_ENABLED=true on the BITTU API service. Roll back to false to use lexical-only retrieval. This setting does not enable Gemini or any paid API.
- No HAPI Render service, HAPI environment variables, hapi schema, or HAPI tables are modified.

## Release verification still required

- CI must pass on the final source commit.
- Confirm Render SearXNG and BITTU API deployments are both live and reject unauthenticated direct search.
- Run an authenticated search through BITTU and confirm source results.
- Sign in to the actual Samsung handset; update-install the signed APK over the existing com.bittu.ai app without uninstalling; verify certificate match before install.
- Test chat, typed memory save/search, document upload/search, Hindi/English voice recognition, TTS and wake word on-device. CI cannot replace physical-device testing.
