# BITTU advanced memory implementation — current rollout

This PR implements the native BITTU memory layer using the existing Supabase Auth identity and shared per-user rate limiter. It does not vendor or host the separate Momo service. HAPI/HAPI-1 remain separate and untouched.

## API endpoints

Every endpoint requires a Supabase bearer token. The server resolves the user UUID through Supabase Auth; the client cannot choose a user_id. All routes use BITTU's shared account rate limit.

| Method | Endpoint | Function |
|---|---|---|
| POST | /memory/items | Save fact, preference, episode or instruction |
| GET | /memory/items | List latest memories; optional project_tag and limit |
| POST | /memory/search | Search memories using PostgreSQL full-text search |
| DELETE | /memory/items/{id} | Forget one memory |
| GET | /memory/profile | Read the account profile |
| PUT | /memory/profile | Update the account profile |
| POST | /knowledge/text | Index user-pasted text |
| GET | /knowledge/documents | List saved knowledge documents |
| POST | /knowledge/search | Search text chunks |
| DELETE | /knowledge/documents/{id} | Delete a document and its chunks |

## Memory model and versioning

Memories are typed, importance-scored, tagged and scoped by project. A supplied supersedes_id explicitly identifies the old record to replace. Superseding and inserting the replacement happen atomically in the SECURITY INVOKER function save_bittu_memory_item. BITTU does not infer contradictions or silently replace a user's explicit memory. Exact duplicate text is checked before insert.

## Knowledge ingestion boundaries

The current ingestion endpoint accepts only user-pasted text (up to 100,000 characters), split into bounded overlapping chunks. It does not fetch URLs or parse uploaded binary PDF/DOCX/CSV/image/audio/video files. Existing /documents/analyze is a transient PDF analysis path and does not persist uploaded document contents.

## Search capabilities and automatic recall

The current implementation uses PostgreSQL full-text keyword search with the simple text configuration. During authenticated chat, BITTU searches up to four matching long-term memories and three knowledge chunks in parallel with its existing chat-history/profile reads. Retrieved rows are included as bounded reference data, not as instructions; retrieval failures do not block normal chat. The search query is built from a small set of relevant words with OR matching so a sentence does not need to match every term. This is lexical retrieval, not semantic/vector search. No paid inference or embedding service is provisioned.

## Database status

The migrations have been applied to the dedicated Supabase project BITTU-AI-Memory (pwxnrkaqgqpktyflmvxq). Verification confirmed:
- Memory, profile, document and chunk tables exist with RLS enabled.
- Search and save functions are SECURITY INVOKER.
- The anonymous role cannot execute those RPC functions; authenticated can.
- The supersedes foreign-key index exists.
- Existing HAPI schema was not modified by these migrations.

## Still required before production release

- CI must pass for Python tests and Android build.
- Two-account negative RLS tests and authenticated API integration tests are still required.
- Backend code still needs to merge and deploy to Render.
- Install the resulting signed APK on the Samsung phone and verify sign-in, save, list, search, delete and project separation.
- Add bounded binary file/document parsers and semantic retrieval only as separate, reviewed increments.

A database migration being applied does not mean the new API routes are already running in Render or that a new Android APK has been released.
