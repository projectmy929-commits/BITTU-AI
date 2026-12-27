-- Additive BITTU-only semantic retrieval. No HAPI schema/table/function is modified.
-- The 1536-dimension embeddings and HNSW indexes already exist in public BITTU tables.

alter table public.bittu_knowledge_documents
    drop constraint if exists bittu_knowledge_documents_source_type_check;

alter table public.bittu_knowledge_documents
    add constraint bittu_knowledge_documents_source_type_check
    check (source_type in (
        'text', 'url', 'pdf', 'docx', 'csv', 'xlsx', 'pptx',
        'txt', 'md', 'image', 'audio', 'video'
    ));

create or replace function public.search_bittu_memory_items_hybrid(
    p_query text,
    p_query_embedding extensions.vector(1536),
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
    with limits as (
        select greatest(1, least(coalesce(p_limit, 20), 50)) as n
    ),
    lexical as (
        select m.id,
               row_number() over (
                   order by ts_rank_cd(
                       m.search_vector,
                       websearch_to_tsquery('simple', coalesce(p_query, ''))
                   ) desc, m.importance desc, m.updated_at desc
               ) as position
        from public.bittu_memory_items m
        where m.user_id = (select auth.uid())
          and m.is_latest
          and (p_project_tag is null or m.project_tag = p_project_tag)
          and coalesce(p_query, '') <> ''
          and m.search_vector @@ websearch_to_tsquery('simple', p_query)
        order by position
        limit (select n * 2 from limits)
    ),
    semantic as (
        select m.id,
               row_number() over (order by m.embedding <=> p_query_embedding) as position
        from public.bittu_memory_items m
        where p_query_embedding is not null
          and m.embedding is not null
          and m.user_id = (select auth.uid())
          and m.is_latest
          and (p_project_tag is null or m.project_tag = p_project_tag)
        order by m.embedding <=> p_query_embedding
        limit (select n * 2 from limits)
    ),
    fused as (
        select coalesce(l.id, s.id) as id,
               coalesce(1.0 / (60 + l.position), 0.0)
                 + coalesce(1.0 / (60 + s.position), 0.0) as fused_rank
        from lexical l
        full outer join semantic s on s.id = l.id
    )
    select m.id, m.project_tag, m.memory_type, m.content, m.importance,
           m.source, m.tags, m.created_at, f.fused_rank::real
    from fused f
    join public.bittu_memory_items m on m.id = f.id
    where m.user_id = (select auth.uid()) and m.is_latest
    order by f.fused_rank desc, m.importance desc, m.updated_at desc
    limit (select n from limits);
$$;

revoke all on function public.search_bittu_memory_items_hybrid(text, extensions.vector, text, integer)
    from public, anon;
grant execute on function public.search_bittu_memory_items_hybrid(text, extensions.vector, text, integer)
    to authenticated;

create or replace function public.search_bittu_knowledge_chunks_hybrid(
    p_query text,
    p_query_embedding extensions.vector(1536),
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
    with limits as (
        select greatest(1, least(coalesce(p_limit, 10), 30)) as n
    ),
    lexical as (
        select c.id,
               row_number() over (
                   order by ts_rank_cd(
                       c.search_vector,
                       websearch_to_tsquery('simple', coalesce(p_query, ''))
                   ) desc, d.created_at desc, c.chunk_index
               ) as position
        from public.bittu_knowledge_chunks c
        join public.bittu_knowledge_documents d on d.id = c.document_id
        where c.user_id = (select auth.uid())
          and d.user_id = (select auth.uid())
          and d.status = 'ready'
          and (p_project_tag is null or d.project_tag = p_project_tag)
          and coalesce(p_query, '') <> ''
          and c.search_vector @@ websearch_to_tsquery('simple', p_query)
        order by position
        limit (select n * 2 from limits)
    ),
    semantic as (
        select c.id,
               row_number() over (order by c.embedding <=> p_query_embedding) as position
        from public.bittu_knowledge_chunks c
        join public.bittu_knowledge_documents d on d.id = c.document_id
        where p_query_embedding is not null
          and c.embedding is not null
          and c.user_id = (select auth.uid())
          and d.user_id = (select auth.uid())
          and d.status = 'ready'
          and (p_project_tag is null or d.project_tag = p_project_tag)
        order by c.embedding <=> p_query_embedding
        limit (select n * 2 from limits)
    ),
    fused as (
        select coalesce(l.id, s.id) as id,
               coalesce(1.0 / (60 + l.position), 0.0)
                 + coalesce(1.0 / (60 + s.position), 0.0) as fused_rank
        from lexical l
        full outer join semantic s on s.id = l.id
    )
    select c.document_id, d.title, d.project_tag, c.chunk_index,
           c.content, f.fused_rank::real
    from fused f
    join public.bittu_knowledge_chunks c on c.id = f.id
    join public.bittu_knowledge_documents d on d.id = c.document_id
    where c.user_id = (select auth.uid())
      and d.user_id = (select auth.uid())
      and d.status = 'ready'
    order by f.fused_rank desc, d.created_at desc, c.chunk_index
    limit (select n from limits);
$$;

revoke all on function public.search_bittu_knowledge_chunks_hybrid(text, extensions.vector, text, integer)
    from public, anon;
grant execute on function public.search_bittu_knowledge_chunks_hybrid(text, extensions.vector, text, integer)
    to authenticated;
