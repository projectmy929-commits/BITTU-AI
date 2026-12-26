-- Persist a successful transcript and close its idempotency row in one
-- PostgREST round trip. SECURITY INVOKER keeps the existing RLS policies active.
create or replace function public.complete_bittu_chat_turn(
    p_session_id text,
    p_request_id uuid,
    p_user_message text,
    p_answer text,
    p_provider text,
    p_success boolean
)
returns jsonb
language plpgsql
security invoker
set search_path = ''
as $function$
declare
    v_header_session text;
    v_messages_inserted integer := 0;
    v_requests_updated integer := 0;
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

    if p_success then
        insert into public.bittu_messages (
            user_id, session_id, request_id, role, content
        )
        values
            (auth.uid(), p_session_id, p_request_id, 'user', left(p_user_message, 10000)),
            (auth.uid(), p_session_id, p_request_id, 'assistant', left(p_answer, 10000));
        get diagnostics v_messages_inserted = row_count;
    end if;

    update public.bittu_chat_requests
    set
        status = case when p_success then 'completed' else 'failed' end,
        answer = left(coalesce(p_answer, ''), 10000),
        provider = left(coalesce(p_provider, 'unknown'), 50),
        success = p_success,
        updated_at = pg_catalog.now()
    where session_id = p_session_id
      and request_id = p_request_id;

    get diagnostics v_requests_updated = row_count;

    if v_requests_updated <> 1 then
        raise exception 'Chat request record was not found in this session'
            using errcode = 'P0002';
    end if;

    return pg_catalog.jsonb_build_object(
        'messages_inserted', v_messages_inserted,
        'requests_updated', v_requests_updated,
        'status', case when p_success then 'completed' else 'failed' end
    );
end;
$function$;

revoke all on function public.complete_bittu_chat_turn(text, uuid, text, text, text, boolean)
from public, anon;
grant execute on function public.complete_bittu_chat_turn(text, uuid, text, text, text, boolean)
to authenticated;
