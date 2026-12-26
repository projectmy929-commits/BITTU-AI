-- Momo-inspired native memory and knowledge retrieval for BITTU.
-- Additive only: current chat history and session memory remain untouched.

create table if not exists public.bittu_memory_items (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references auth.users(id) on delete cascade,
    project_tag text not null default 'default' check (char_length(project_tag) between 1 and 80),
    memory_type text not null default 'fact'
        check (memory_type in ('fact', 'preference', 'episode', 'instruction')),
    content text not null check (char_length(content) between 1 and 8000),
    importance real not null default 0.5 check (importance >= 0 and importance <= 1),
    source text not null default 'user'
        check (source in ('chat', 'user', 'document', 'url', 'import')),
    tags text[] not null default '{}',
    metadata jsonb not null default '{}'::jsonb,
    supersedes_id uuid references public.bittu_memory_items(id) on delete set null,
    is_latest boolean not null default true,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    last_accessed_at timestamptz,
    access_count integer not null default 0 check (access_count >= 0),
    search_vector tsvector generated always as (to_tsvector('simple', coalesce(content, ''))) stored
);

create index if not exists bittu_memory_items_user_project_idx
    on public.bittu_memory_items (user_id, project_tag, created_at desc);
create index if not exists bittu_memory_items_search_idx
    on public.bittu_memory_items using gin (search_vector);
create index if not exists bittu_memory_items_latest_idx
    on public.bittu_memory_items (user_id, is_latest, importance desc);

alter table public.bittu_memory_items enable row level security;
alter table public.bittu_memory_items force row level security;

drop policy if exists bittu_memory_items_select_own on public.bittu_memory_items;
create policy bittu_memory_items_select_own on public.bittu_memory_items
    for select to authenticated using (user_id = (select auth.uid()));
drop policy if exists bittu_memory_items_insert_own on public.bittu_memory_items;
create policy bittu_memory_items_insert_own on public.bittu_memory_items
    for insert to authenticated with check (user_id = (select auth.uid()));
drop policy if exists bittu_memory_items_update_own on public.bittu_memory_items;
create policy bittu_memory_items_update_own on public.bittu_memory_items
    for update to authenticated
    using (user_id = (select auth.uid()))
    with check (user_id = (select auth.uid()));
drop policy if exists bittu_memory_items_delete_own on public.bittu_memory_items;
create policy bittu_memory_items_delete_own on public.bittu_memory_items
    for delete to authenticated using (user_id = (select auth.uid()));
revoke all on table public.bittu_memory_items from anon, public;
grant select, insert, update, delete on public.bittu_memory_items to authenticated;

create table if not exists public.bittu_user_profiles (
    user_id uuid primary key references auth.users(id) on delete cascade,
    profile_text text not null default '' check (char_length(profile_text) <= 12000),
    updated_at timestamptz not null default now()
);
alter table public.bittu_user_profiles enable row level security;
alter table public.bittu_user_profiles force row level security;
drop policy if exists bittu_user_profiles_select_own on public.bittu_user_profiles;
create policy bittu_user_profiles_select_own on public.bittu_user_profiles
    for select to authenticated using (user_id = (select auth.uid()));
drop policy if exists bittu_user_profiles_insert_own on public.bittu_user_profiles;
create policy bittu_user_profiles_insert_own on public.bittu_user_profiles
    for insert to authenticated with check (user_id = (select auth.uid()));
drop policy if exists bittu_user_profiles_update_own on public.bittu_user_profiles;
create policy bittu_user_profiles_update_own on public.bittu_user_profiles
    for update to authenticated using (user_id = (select auth.uid()))
    with check (user_id = (select auth.uid()));
revoke all on table public.bittu_user_profiles from anon, public;
grant select, insert, update on public.bittu_user_profiles to authenticated;

create table if not exists public.bittu_knowledge_documents (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references auth.users(id) on delete cascade,
    project_tag text not null default 'default' check (char_length(project_tag) between 1 and 80),
    title text not null check (char_length(title) between 1 and 300),
    source_type text not null
        check (source_type in ('text', 'url', 'pdf', 'docx', 'csv', 'image', 'audio', 'video')),
    source_uri text,
    status text not null default 'queued'
        check (status in ('queued', 'processing', 'ready', 'failed')),
    metadata jsonb not null default '{}'::jsonb,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);
create index if not exists bittu_knowledge_documents_user_idx
    on public.bittu_knowledge_documents (user_id, project_tag, created_at desc);
alter table public.bittu_knowledge_documents enable row level security;
alter table public.bittu_knowledge_documents force row level security;
drop policy if exists bittu_knowledge_documents_select_own on public.bittu_knowledge_documents;
create policy bittu_knowledge_documents_select_own on public.bittu_knowledge_documents
    for select to authenticated using (user_id = (select auth.uid()));
drop policy if exists bittu_knowledge_documents_insert_own on public.bittu_knowledge_documents;
create policy bittu_knowledge_documents_insert_own on public.bittu_knowledge_documents
    for insert to authenticated with check (user_id = (select auth.uid()));
drop policy if exists bittu_knowledge_documents_update_own on public.bittu_knowledge_documents;
create policy bittu_knowledge_documents_update_own on public.bittu_knowledge_documents
    for update to authenticated using (user_id = (select auth.uid()))
    with check (user_id = (select auth.uid()));
drop policy if exists bittu_knowledge_documents_delete_own on public.bittu_knowledge_documents;
create policy bittu_knowledge_documents_delete_own on public.bittu_knowledge_documents
    for delete to authenticated using (user_id = (select auth.uid()));
revoke all on table public.bittu_knowledge_documents from anon, public;
grant select, insert, update, delete on public.bittu_knowledge_documents to authenticated;

create table if not exists public.bittu_knowledge_chunks (
    id uuid primary key default gen_random_uuid(),
    document_id uuid not null references public.bittu_knowledge_documents(id) on delete cascade,
    user_id uuid not null references auth.users(id) on delete cascade,
    chunk_index integer not null check (chunk_index >= 0),
    content text not null check (char_length(content) between 1 and 12000),
    metadata jsonb not null default '{}'::jsonb,
    search_vector tsvector generated always as (to_tsvector('simple', coalesce(content, ''))) stored,
    created_at timestamptz not null default now(),
    unique (document_id, chunk_index)
);
create index if not exists bittu_knowledge_chunks_search_idx
    on public.bittu_knowledge_chunks using gin (search_vector);
create index if not exists bittu_knowledge_chunks_user_document_idx
    on public.bittu_knowledge_chunks (user_id, document_id);
alter table public.bittu_knowledge_chunks enable row level security;
alter table public.bittu_knowledge_chunks force row level security;
drop policy if exists bittu_knowledge_chunks_select_own on public.bittu_knowledge_chunks;
create policy bittu_knowledge_chunks_select_own on public.bittu_knowledge_chunks
    for select to authenticated using (user_id = (select auth.uid()));
drop policy if exists bittu_knowledge_chunks_insert_own on public.bittu_knowledge_chunks;
create policy bittu_knowledge_chunks_insert_own on public.bittu_knowledge_chunks
    for insert to authenticated with check (
        user_id = (select auth.uid())
        and exists (
            select 1 from public.bittu_knowledge_documents d
            where d.id = document_id and d.user_id = (select auth.uid())
        )
    );
drop policy if exists bittu_knowledge_chunks_delete_own on public.bittu_knowledge_chunks;
create policy bittu_knowledge_chunks_delete_own on public.bittu_knowledge_chunks
    for delete to authenticated using (user_id = (select auth.uid()));
revoke all on table public.bittu_knowledge_chunks from anon, public;
grant select, insert, delete on public.bittu_knowledge_chunks to authenticated;

create or replace function public.search_bittu_memory_items(
    p_query text,
    p_project_tag text default null,
    p_limit integer default 20
)
returns table (
    id uuid, project_tag text, memory_type text, content text,
    importance real, source text, tags text[], created_at timestamptz, rank real
)
language sql
stable
security invoker
set search_path = public, pg_temp
as $$
    select m.id, m.project_tag, m.memory_type, m.content, m.importance,
           m.source, m.tags, m.created_at,
           ts_rank_cd(m.search_vector, websearch_to_tsquery('simple', p_query))::real as rank
    from public.bittu_memory_items m
    where m.user_id = (select auth.uid())
      and m.is_latest
      and (p_project_tag is null or m.project_tag = p_project_tag)
      and m.search_vector @@ websearch_to_tsquery('simple', p_query)
    order by rank desc, m.importance desc, m.updated_at desc
    limit greatest(1, least(coalesce(p_limit, 20), 50));
$$;
revoke all on function public.search_bittu_memory_items(text, text, integer) from public, anon;
grant execute on function public.search_bittu_memory_items(text, text, integer) to authenticated;

create or replace function public.search_bittu_knowledge_chunks(
    p_query text,
    p_project_tag text default null,
    p_limit integer default 10
)
returns table (
    document_id uuid, document_title text, project_tag text,
    chunk_index integer, content text, rank real
)
language sql
stable
security invoker
set search_path = public, pg_temp
as $$
    select c.document_id, d.title, d.project_tag, c.chunk_index, c.content,
           ts_rank_cd(c.search_vector, websearch_to_tsquery('simple', p_query))::real as rank
    from public.bittu_knowledge_chunks c
    join public.bittu_knowledge_documents d on d.id = c.document_id
    where c.user_id = (select auth.uid())
      and d.user_id = (select auth.uid())
      and d.status = 'ready'
      and (p_project_tag is null or d.project_tag = p_project_tag)
      and c.search_vector @@ websearch_to_tsquery('simple', p_query)
    order by rank desc, d.created_at desc, c.chunk_index
    limit greatest(1, least(coalesce(p_limit, 10), 30));
$$;
revoke all on function public.search_bittu_knowledge_chunks(text, text, integer) from public, anon;
grant execute on function public.search_bittu_knowledge_chunks(text, text, integer) to authenticated;
