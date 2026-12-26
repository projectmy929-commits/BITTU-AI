-- Allow a signed-in user to delete only their own request-log rows.
grant delete on table public.bittu_chat_requests to authenticated;

drop policy if exists bittu_chat_requests_delete_own_user_session
on public.bittu_chat_requests;

create policy bittu_chat_requests_delete_own_user_session
on public.bittu_chat_requests
for delete
to authenticated
using (
    (select auth.uid()) = user_id
    and session_id = coalesce(
        ((select current_setting('request.headers', true))::jsonb ->> 'x-bittu-session'),
        ''
    )
);

-- Delete all persisted copies of one chat in one transaction. SECURITY INVOKER
-- preserves table grants and RLS; the session header must match the argument.
create or replace function public.delete_bittu_chat_session(p_session_id text)
returns jsonb
language plpgsql
security invoker
set search_path = ''
as $function$
declare
    v_header_session text;
    v_messages_deleted integer := 0;
    v_memories_deleted integer := 0;
    v_requests_deleted integer := 0;
begin
    if auth.uid() is null then
        raise exception 'Authentication required'
            using errcode = '42501';
    end if;

    v_header_session := (
        pg_catalog.current_setting('request.headers', true)::jsonb
        ->> 'x-bittu-session'
    );

    if p_session_id is null
       or p_session_id = ''
       or v_header_session is distinct from p_session_id then
        raise exception 'Session scope mismatch'
            using errcode = '42501';
    end if;

    delete from public.bittu_messages
    where session_id = p_session_id;
    get diagnostics v_messages_deleted = row_count;

    delete from public.bittu_session_memories
    where session_id = p_session_id;
    get diagnostics v_memories_deleted = row_count;

    delete from public.bittu_chat_requests
    where session_id = p_session_id;
    get diagnostics v_requests_deleted = row_count;

    return pg_catalog.jsonb_build_object(
        'messages_deleted', v_messages_deleted,
        'memories_deleted', v_memories_deleted,
        'requests_deleted', v_requests_deleted
    );
end;
$function$;

revoke all on function public.delete_bittu_chat_session(text) from public, anon;
grant execute on function public.delete_bittu_chat_session(text) to authenticated;
