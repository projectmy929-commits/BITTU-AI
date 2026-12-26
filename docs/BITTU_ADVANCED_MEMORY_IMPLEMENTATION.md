# BITTU advanced memory and Knowledge Vault — implementation status

BITTU's native memory layer uses the signed-in Supabase Auth identity and the existing shared per-user rate limiter. It does not vendor or host the separate Momo service. HAPI/HAPI-1 remain separate; this implementation does not access or change any HAPI schema/table.

## API endpoints

Every endpoint requires a Supabase bearer token. The server resolves the user UUID through Supabase Auth; the client cannot choose a user_id. All routes use BITTU's shared account rate limit.

| Method | Endpoint | Function |
|---|---|---|
| POST | /memory/items | Save fact, preference, episode or instruction; optionally embed |
| GET | /memory/items | List latest memories; optional project_tag and limit |
| POST | /memory/search | Hybrid full-text + vector search, with keyword-only fallback |
| DELETE | /memory/items/{id} | Forget one memory |
| GET | /memory/profile | Read the account profile |
| PUT | /memory/profile | Update the account profile |
| POST | /knowledge/text | Index user-pasted text |
| POST | /knowledge/upload | Extract PDF/Office/text document and index extracted chunks |
| GET | /knowledge/documents | List saved knowledge documents |
| POST | /knowledge/search | Hybrid full-text + vector search over documents |
| DELETE | /knowledge/documents/{id} | Delete a document and its chunks |

## Semantic memory retrieval

The BITTU-only public.bittu_memory_items and public.bittu_knowledge_chunks tables have a 1536-dimensional vector column and HNSW cosine indexes. The authenticated SECURITY INVOKER RPCs search_bittu_memory_items_hybrid and search_bittu_knowledge_chunks_hybrid combine PostgreSQL full-text and vector similarity rankings with Reciprocal Rank Fusion. User ownership and project_tag filters are applied inside the SQL functions under RLS.

BITTU uses the free, rate-limited NVIDIA Nemotron 3.5 Embed 8B model through the existing OpenRouter API key. It stores normalized 1536-value vectors truncated from the model's 4096-dimensional output and re-normalized after truncation. No separate paid embedding service or new model credential is provisioned. Text sent to the free NVIDIA/OpenRouter endpoint is processed outside BITTU; do not index passwords, private keys, financial details or confidential documents. If the key is missing, the free endpoint is rate-limited/unavailable, or a vector cannot be produced, BITTU keeps the text and automatically falls back to keyword search. API responses report search_mode as hybrid or keyword_fallback; embedding failures do not discard saved memories or uploaded text.

## Knowledge Vault file processing

POST /knowledge/upload accepts a single multipart file (up to 10 MB) and extracts content in memory. Supported extensions:

- PDF (text-based PDFs, maximum 60 pages; scanned/image-only PDFs still need BhashaX OCR first)
- DOCX, PPTX and XLSX (modern Office Open XML formats)
- CSV, TSV, TXT, MD, LOG, HTML, RTF, JSON, XML and YAML

Extraction is bounded to 150,000 characters. PPTX is limited to 300 slides, XLSX to 50 sheets and 20,000 non-empty cells, and Office ZIP containers have entry-count and uncompressed-size limits. Legacy .doc / .xls, images, audio and video are not parsed by this route. Encrypted PDFs and encrypted Office containers are rejected.

The upload request is parsed from a bounded request stream in memory; original file bytes are not written to disk or stored in Supabase. Only the extracted text, document metadata and bounded overlapping chunks are persisted. Each chunk is embedded in batches when the free embedding model is available. Otherwise it is indexed for keyword search. The Android Tools → Personal Memory Vault screen has an Add PDF / DOCX / PPTX / XLSX to Knowledge action.

The existing /documents/analyze endpoint remains a separate transient PDF Q&A/summarization route; it does not persist the PDF into the Knowledge Vault. BhashaX remains the OCR path for scanned PDFs.

## Memory model and versioning

Memories are typed, importance-scored, tagged and scoped by project. A supplied supersedes_id explicitly identifies the old record to replace. Superseding and inserting the replacement happen atomically in the SECURITY INVOKER function save_bittu_memory_item. BITTU does not infer contradictions or silently replace a user's explicit memory. Exact duplicate text is checked before insert.

## Automatic recall and privacy

During authenticated chat, BITTU searches up to four matching long-term memories and three knowledge chunks alongside existing chat-history/profile reads. Retrieved rows are bounded and marked as untrusted reference data, not instructions. Retrieval failures do not block normal chat. Original document bytes are not included in chat memory; extracted passages are included only as bounded reference context for the user's request.

## Database and rollout boundaries

The semantic migration is supabase/migrations/20261227040000_bittu_semantic_memory_and_file_knowledge.sql. It adds vector columns/indexes and BITTU-only RPC functions in public. It does not modify the HAPI schema, tables, policies or data.

A migration being applied does not mean the feature is already deployed to Render, and a successful CI build does not prove that Samsung file-picker, APK update, microphone or wake-word behaviour works on a real device.

## Release verification still required

- Apply and verify the BITTU semantic migration in the dedicated BITTU Supabase project.
- Run the Python Quality Gate and Android build on the PR.
- Confirm the SearXNG token guard and backend token are deployed together; unauthenticated /search must return 403 and authenticated BITTU search must return JSON.
- Verify two-account memory and knowledge isolation.
- Install the new signed APK as an update over the existing com.bittu.ai app without uninstalling; first confirm signing certificate continuity.
- On the Samsung phone, test Hindi/English STT and TTS, live voice, wake-word, file import, PDF/DOCX/XLSX indexing and semantic memory search.
