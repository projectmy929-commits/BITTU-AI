-- BITTU authenticated data isolation and idempotent chat requests.
-- Apply only to the dedicated BITTU-AI-Memory Supabase project.

alter table public.bittu_messages
  add column if not exists user_id uuid references auth.users(id) on delete cascade;
alter table public.bittu_messages
  add column if not exists request_id uuid;
alter table public.bittu_session_memories
  add column if not exists user_id uuid references auth.users(id) on delete cascade;

alter table public.bittu_messages alter column user_id set not null;
alter table public.bittu_session_memories alter column user_id set not null;

create index if not exists bittu_messages_user_session_id_idx
  on public.bittu_messages (user_id, session_id, id desc);
create unique index if not exists bittu_messages_user_request_role_uidx
  on public.bittu_messages (user_id, request_id, role)
  where request_id is not null;
create index if not exists bittu_memories_user_session_idx
  on public.bittu_session_memories (user_id, session_id);

create table if not exists public.bittu_chat_requests (
  user_id uuid not null references auth.users(id) on delete cascade,
  request_id uuid not null,
  session_id text not null,
  status text not null default 'processing'
    check (status in ('processing', 'completed', 'failed')),
  answer text,
  provider text,
  success boolean,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  primary key (user_id, request_id),
  constraint bittu_chat_requests_session_id_check
    check (session_id ~ '^bittu-v2-[A-Za-z0-9_-]{1,32}-[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$'::text)
);

create index if not exists bittu_chat_requests_user_session_idx
  on public.bittu_chat_requests (user_id, session_id, created_at desc);

alter table public.bittu_messages enable row level security;
alter table public.bittu_session_memories enable row level security;
alter table public.bittu_chat_requests enable row level security;

drop policy if exists bittu_messages_select_own_session on public.bittu_messages;
drop policy if exists bittu_messages_insert_own_session on public.bittu_messages;
drop policy if exists bittu_messages_delete_own_session on public.bittu_messages;
drop policy if exists bittu_memories_select_own_session on public.bittu_session_memories;
drop policy if exists bittu_memories_insert_own_session on public.bittu_session_memories;
drop policy if exists bittu_memories_update_own_session on public.bittu_session_memories;
drop policy if exists bittu_memories_delete_own_session on public.bittu_session_memories;

drop policy if exists bittu_messages_select_own_user_session on public.bittu_messages;
drop policy if exists bittu_messages_insert_own_user_session on public.bittu_messages;
drop policy if exists bittu_messages_delete_own_user_session on public.bittu_messages;
drop policy if exists bittu_memories_select_own_user_session on public.bittu_session_memories;
drop policy if exists bittu_memories_insert_own_user_session on public.bittu_session_memories;
drop policy if exists bittu_memories_update_own_user_session on public.bittu_session_memories;
drop policy if exists bittu_memories_delete_own_user_session on public.bittu_session_memories;
drop policy if exists bittu_chat_requests_select_own_user_session on public.bittu_chat_requests;
drop policy if exists bittu_chat_requests_insert_own_user_session on public.bittu_chat_requests;
drop policy if exists bittu_chat_requests_update_own_user_session on public.bittu_chat_requests;

create policy bittu_messages_select_own_user_session
on public.bittu_messages for select to authenticated
using (
  user_id = (select auth.uid())
  and session_id = coalesce(
    ((select current_setting('request.headers', true))::jsonb ->> 'x-bittu-session'), ''
  )
);
create policy bittu_messages_insert_own_user_session
on public.bittu_messages for insert to authenticated
with check (
  user_id = (select auth.uid())
  and session_id = coalesce(
    ((select current_setting('request.headers', true))::jsonb ->> 'x-bittu-session'), ''
  )
);
create policy bittu_messages_delete_own_user_session
on public.bittu_messages for delete to authenticated
using (
  user_id = (select auth.uid())
  and session_id = coalesce(
    ((select current_setting('request.headers', true))::jsonb ->> 'x-bittu-session'), ''
  )
);

create policy bittu_memories_select_own_user_session
on public.bittu_session_memories for select to authenticated
using (
  user_id = (select auth.uid())
  and session_id = coalesce(
    ((select current_setting('request.headers', true))::jsonb ->> 'x-bittu-session'), ''
  )
);
create policy bittu_memories_insert_own_user_session
on public.bittu_session_memories for insert to authenticated
with check (
  user_id = (select auth.uid())
  and session_id = coalesce(
    ((select current_setting('request.headers', true))::jsonb ->> 'x-bittu-session'), ''
  )
);
create policy bittu_memories_update_own_user_session
on public.bittu_session_memories for update to authenticated
using (
  user_id = (select auth.uid())
  and session_id = coalesce(
    ((select current_setting('request.headers', true))::jsonb ->> 'x-bittu-session'), ''
  )
)
with check (
  user_id = (select auth.uid())
  and session_id = coalesce(
    ((select current_setting('request.headers', true))::jsonb ->> 'x-bittu-session'), ''
  )
);
create policy bittu_memories_delete_own_user_session
on public.bittu_session_memories for delete to authenticated
using (
  user_id = (select auth.uid())
  and session_id = coalesce(
    ((select current_setting('request.headers', true))::jsonb ->> 'x-bittu-session'), ''
  )
);

create policy bittu_chat_requests_select_own_user_session
on public.bittu_chat_requests for select to authenticated
using (
  user_id = (select auth.uid())
  and session_id = coalesce(
    ((select current_setting('request.headers', true))::jsonb ->> 'x-bittu-session'), ''
  )
);
create policy bittu_chat_requests_insert_own_user_session
on public.bittu_chat_requests for insert to authenticated
with check (
  user_id = (select auth.uid())
  and session_id = coalesce(
    ((select current_setting('request.headers', true))::jsonb ->> 'x-bittu-session'), ''
  )
);
create policy bittu_chat_requests_update_own_user_session
on public.bittu_chat_requests for update to authenticated
using (
  user_id = (select auth.uid())
  and session_id = coalesce(
    ((select current_setting('request.headers', true))::jsonb ->> 'x-bittu-session'), ''
  )
)
with check (
  user_id = (select auth.uid())
  and session_id = coalesce(
    ((select current_setting('request.headers', true))::jsonb ->> 'x-bittu-session'), ''
  )
);

revoke all on table public.bittu_messages from anon, public;
revoke all on table public.bittu_session_memories from anon, public;
revoke all on table public.bittu_chat_requests from anon, public;

grant select, insert, delete on table public.bittu_messages to authenticated;
grant select, insert, update, delete on table public.bittu_session_memories to authenticated;
grant select, insert, update on table public.bittu_chat_requests to authenticated;
grant usage, select on sequence public.bittu_messages_id_seq to authenticated;
