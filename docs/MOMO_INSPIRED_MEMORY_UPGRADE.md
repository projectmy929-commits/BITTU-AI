# Momo-inspired memory upgrade for BITTU

This is a native BITTU implementation plan, not a deployment of the separate Momo server. Existing BITTU authentication, Supabase account isolation, chat history, request idempotency, and session memory remain authoritative.

## Included in this first source change

- A separate long-term memory table with types (fact, preference, episode, instruction), importance, tags, project scope, access metadata, and supersession links for version history.
- PostgreSQL full-text search indexes for memory and document chunks. This is a keyless baseline; semantic/vector search is a later phase because it requires selecting and deploying an embedding model and managing vector dimensions.
- Per-user profile storage.
- Document registry and chunk storage for future searchable PDF, DOCX, CSV, URL, image/OCR, and audio/video-transcript ingestion.
- RLS on every new table; users can only read and mutate their own rows. Existing chat tables are not changed.

## Required next implementation steps

1. Add authenticated API routes for memory create/list/search/forget/profile and document ingestion/status/search.
2. Add deterministic duplicate detection and contradiction/supersession handling. LLM-assisted inference must remain optional and must never silently overwrite a user's explicit memory.
3. Add bounded document extraction/chunking and background processing with file-size/type limits.
4. Add optional local or hosted embeddings and hybrid ranking only after a model/provider is selected.
5. Add Android and Studio UI for memory controls, sources, and per-project scopes.
6. Run migration on the dedicated BITTU Supabase project, then cross-account RLS tests, API tests, CI, and Samsung device checks.

## Deployment safety

The SQL migration is committed as source only. It has NOT been applied to Supabase, and no Render environment variable, database, production service, API key, or Android release was changed by this PR. Do not describe the advanced memory feature as live until the migration and API/UI phases are deployed and verified.
