-- BITTU-only semantic/vector retrieval and binary knowledge metadata.
-- Additive migration: does not read or modify the separate HAPI schema.

create extension if not exists vector with schema extensions;

alter table public.bittu_memory_items
    add column if not exists embedding extensions.vector(1536);

alter table public.bittu_knowledge_chunks
    add column if not exists embedding extensions.vector(1536);

create index if not exists bittu_memory_items_embedding_hnsw_idx
    on public.bittu_memory_items
    using hnsw (embedding extensions.vector_cosine_ops)
    with (m = 16, ef_construction = 64);

create index if not exists bittu_knowledge_chunks_embedding_hnsw_idx
    on public.bittu_knowledge_chunks
    using hnsw (embedding extensions.vector_cosine_ops)
    with (m = 16, ef_construction = 64);

alter table public.bittu_knowledge_documents
    drop constraint if exists bittu_knowledge_documents_source_type_check;

alter table public.bittu_knowledge_documents
    add constraint bittu_knowledge_documents_source_type_check
    check (source_type in (
        'text', 'url', 'pdf', 'docx', 'pptx', 'xlsx', 'csv', 'tsv',
        'txt', 'md', 'html', 'rtf', 'json', 'xml', 'yaml', 'log',
        'image', 'audio', 'video'
    ));

create or replace function public.search_bittu_memory_items_hybrid(
    p_query text,
    p_query_embedding extensions.vector(1536) default null,
    p_project_tag text default null,
    p_limit integer default 20
)
returns table (
    id uuid,
    project_tag text,
    memory_type text,
    content text,
    importance real,
    source text,
    tags text[],
    created_at timestamptz,
    rank real
)
language sql
stable
security invoker
set search_path = public, extensions, pg_temp
as $$
    with keyword_matches as (
        select ranked.id,
               row_number() over (
                   order by ranked.keyword_rank desc, ranked.updated_at desc
               )::integer as position
        from (
            select m.id, m.updated_at,
                   ts_rank_cd(m.search_vector, websearch_to_tsquery('simple', coalesce(p_query, ''))) as keyword_rank
            from public.bittu_memory_items m
            where m.user_id = (select auth.uid())
              and m.is_latest
              and (p_project_tag is null or m.project_tag = p_project_tag)
              and coalesce(p_query, '') <> ''
              and m.search_vector @@ websearch_to_tsquery('simple', p_query)
            order by keyword_rank desc, m.updated_at desc
            limit (greatest(1, least(coalesce(p_limit, 20), 50)) * 4)
        ) ranked
    ),
    semantic_matches as (
        select m.id,
               row_number() over (
                   order by m.embedding <=> p_query_embedding
               )::integer as position
        from public.bittu_memory_items m
        where p_query_embedding is not null
          and m.embedding is not null
          and m.user_id = (select auth.uid())
          and m.is_latest
          and (p_project_tag is null or m.project_tag = p_project_tag)
        order by m.embedding <=> p_query_embedding
        limit (greatest(1, least(coalesce(p_limit, 20), 50)) * 4)
    ),
    fused as (
        select hits.id, sum(1.0 / (60.0 + hits.position))::real as score
        from (
            select id, position from keyword_matches
            union all
            select id, position from semantic_matches
        ) hits
        group by hits.id
    )
    select m.id, m.project_tag, m.memory_type, m.content, m.importance,
           m.source, m.tags, m.created_at, fused.score as rank
    from fused
    join public.bittu_memory_items m on m.id = fused.id
    where m.user_id = (select auth.uid()) and m.is_latest
    order by fused.score desc, m.importance desc, m.updated_at desc
    limit greatest(1, least(coalesce(p_limit, 20), 50));
$$;

revoke all on function public.search_bittu_memory_items_hybrid(text, extensions.vector, text, integer)
    from public, anon;
grant execute on function public.search_bittu_memory_items_hybrid(text, extensions.vector, text, integer)
    to authenticated;

create or replace function public.search_bittu_knowledge_chunks_hybrid(
    p_query text,
    p_query_embedding extensions.vector(1536) default null,
    p_project_tag text default null,
    p_limit integer default 10
)
returns table (
    document_id uuid,
    document_title text,
    project_tag text,
    chunk_index integer,
    content text,
    rank real
)
language sql
stable
security invoker
set search_path = public, extensions, pg_temp
as $$
    with keyword_matches as (
        select ranked.id,
               row_number() over (
                   order by ranked.keyword_rank desc, ranked.created_at desc
               )::integer as position
        from (
            select c.id, c.created_at,
                   ts_rank_cd(c.search_vector, websearch_to_tsquery('simple', coalesce(p_query, ''))) as keyword_rank
            from public.bittu_knowledge_chunks c
            join public.bittu_knowledge_documents d on d.id = c.document_id
            where c.user_id = (select auth.uid())
              and d.user_id = (select auth.uid())
              and d.status = 'ready'
              and (p_project_tag is null or d.project_tag = p_project_tag)
              and coalesce(p_query, '') <> ''
              and c.search_vector @@ websearch_to_tsquery('simple', p_query)
            order by keyword_rank desc, c.created_at desc
            limit (greatest(1, least(coalesce(p_limit, 10), 30)) * 4)
        ) ranked
    ),
    semantic_matches as (
        select c.id,
               row_number() over (
                   order by c.embedding <=> p_query_embedding
               )::integer as position
        from public.bittu_knowledge_chunks c
        join public.bittu_knowledge_documents d on d.id = c.document_id
        where p_query_embedding is not null
          and c.embedding is not null
          and c.user_id = (select auth.uid())
          and d.user_id = (select auth.uid())
          and d.status = 'ready'
          and (p_project_tag is null or d.project_tag = p_project_tag)
        order by c.embedding <=> p_query_embedding
        limit (greatest(1, least(coalesce(p_limit, 10), 30)) * 4)
    ),
    fused as (
        select hits.id, sum(1.0 / (60.0 + hits.position))::real as score
        from (
            select id, position from keyword_matches
            union all
            select id, position from semantic_matches
        ) hits
        group by hits.id
    )
    select c.document_id, d.title, d.project_tag, c.chunk_index, c.content,
           fused.score as rank
    from fused
    join public.bittu_knowledge_chunks c on c.id = fused.id
    join public.bittu_knowledge_documents d on d.id = c.document_id
    where c.user_id = (select auth.uid())
      and d.user_id = (select auth.uid())
      and d.status = 'ready'
    order by fused.score desc, d.created_at desc, c.chunk_index
    limit greatest(1, least(coalesce(p_limit, 10), 30));
$$;

revoke all on function public.search_bittu_knowledge_chunks_hybrid(text, extensions.vector, text, integer)
    from public, anon;
grant execute on function public.search_bittu_knowledge_chunks_hybrid(text, extensions.vector, text, integer)
    to authenticated;

-- Keep extension access limited to the authenticated BITTU clients that invoke
-- the SECURITY INVOKER search functions; no HAPI schema objects are modified.
grant usage on schema extensions to authenticated;

-- Refresh the PostgREST schema cache so new vector columns and RPC functions
-- are visible immediately after the migration completes.
notify pgrst, 'reload schema';
