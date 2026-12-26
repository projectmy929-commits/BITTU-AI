# BITTU Advanced Memory (Momo-inspired)

This is a native BITTU feature set. It does not deploy the separate Momo server and does not add another account/login system.

## Implemented API surface

All endpoints require Authorization: Bearer <Supabase access token>. The server resolves the account from Supabase Auth and applies the shared per-account Valkey rate limiter. The client cannot supply a user_id.

| Method | Endpoint | Purpose |
|---|---|---|
| POST | /memory/items | Save a fact, preference, episode, or instruction |
| GET | /memory/items | List latest saved memory items; optional project_tag and limit |
| POST | /memory/search | Search saved memory using PostgreSQL full-text search |
| DELETE | /memory/items/{id} | Forget one saved memory item |
| GET | /memory/profile | Read the account's profile summary |
| PUT | /memory/profile | Replace the account's profile summary |
| POST | /knowledge/text | Store user-pasted text as overlapping searchable chunks |
| GET | /knowledge/documents | List the account's knowledge documents |
| POST | /knowledge/search | Search indexed knowledge chunks |
| DELETE | /knowledge/documents/{id} | Delete a document and its chunks |

### Memory item example

```json
{
  "content": "Explain mechanical engineering topics in simple Hindi.",
  "project_tag": "polytechnic",
  "memory_type": "preference",
  "importance": 0.9,
  "source": "user",
  "tags": ["language", "study"]
}
```

### Knowledge text example

```json
{
  "title": "Workshop Technology Notes",
  "project_tag": "polytechnic",
  "text": "Paste the notes or extracted text here..."
}
```

The text endpoint accepts at most 100,000 characters and stores chunks of about 3,500 characters with overlap. It does not fetch URLs, upload binary files, or claim to parse PDF/DOCX/image/audio/video files. Those ingestion adapters remain future work. The existing /documents/analyze endpoint still processes PDFs transiently and does not persist their contents.

## Search and memory behaviour

The first release uses PostgreSQL full-text search with the simple text configuration. It is keyless and works without an external embedding API. It is not vector/semantic retrieval yet. Exact duplicate memory text is not stored again when found in the search candidates. Contradictory memories are never inferred from model output; callers must explicitly identify the prior memory through supersedes_id when replacing it.

## Database rollout

Migration: supabase/migrations/20261227020000_bittu_advanced_memory.sql.

The migration creates the new memory, profile, document and chunk tables; enables and forces RLS; grants authenticated access; and adds two SECURITY INVOKER search functions. Every query is additionally scoped to the Supabase-authenticated user. Applying the migration is a separate deployment step and must be followed by cross-account negative tests. The source change alone does not make the feature live on Render/Supabase.

## Remaining production work

- Add Android and Studio screens for adding, inspecting, searching and deleting memories and knowledge.
- Add true PDF/DOCX/CSV/URL/OCR/transcript ingestion with bounded parsers and explicit source metadata.
- Add optional local or hosted embeddings for semantic/hybrid retrieval, after choosing and evaluating a model.
- Run Python tests and CI, apply the migration to the dedicated BITTU Supabase project, verify RLS with two accounts, deploy the backend, and test on the Samsung device.