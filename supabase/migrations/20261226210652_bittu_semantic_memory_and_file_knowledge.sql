-- BITTU semantic retrieval and supported file source types.
-- This is the source-controlled record of migration 20261226210652 already
-- applied to the BITTU project. It does not modify any HAPI schema or table.

alter table public.bittu_knowledge_documents
    drop constraint if exists bittu_knowledge_documents_source_type_check;

alter table public.bittu_knowledge_documents
    add constraint bittu_knowledge_documents_source_type_check
    check (source_type = any (array[
        'text'::text, 'url'::text, 'pdf'::text, 'docx'::text, 'pptx'::text,
        'xlsx'::text, 'csv'::text, 'tsv'::text, 'txt'::text, 'md'::text,
        'html'::text, 'rtf'::text, 'json'::text, 'xml'::text, 'yaml'::text,
        'log'::text, 'image'::text, 'audio'::text, 'video'::text
    ]));

create or replace function public.search_bittu_memory_items_hybrid(
    p_query text,
    p_query_embedding extensions.vector default null,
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
                   ts_rank_cd(
                       m.search_vector,
                       websearch_to_tsquery('simple', coalesce(p_query, ''))
                   ) as keyword_rank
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
    p_query_embedding extensions.vector default null,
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
                   ts_rank_cd(
                       c.search_vector,
                       websearch_to_tsquery('simple', coalesce(p_query, ''))
                   ) as keyword_rank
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
