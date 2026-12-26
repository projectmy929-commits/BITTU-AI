-- Atomically supersede an older user memory and insert its replacement.
create or replace function public.save_bittu_memory_item(
    p_project_tag text,
    p_memory_type text,
    p_content text,
    p_importance real,
    p_source text,
    p_tags text[] default '{}',
    p_supersedes_id uuid default null
)
returns setof public.bittu_memory_items
language plpgsql
security invoker
set search_path = public, pg_temp
as $$
declare
    v_user_id uuid := (select auth.uid());
begin
    if v_user_id is null then
        raise exception 'Authenticated user required' using errcode = '42501';
    end if;

    if p_supersedes_id is not null then
        update public.bittu_memory_items
        set is_latest = false, updated_at = now()
        where id = p_supersedes_id
          and user_id = v_user_id
          and project_tag = p_project_tag
          and is_latest = true;

        if not found then
            raise exception 'Memory item to supersede was not found in this account and project'
                using errcode = 'P0002';
        end if;
    end if;

    return query
    insert into public.bittu_memory_items (
        user_id, project_tag, memory_type, content, importance,
        source, tags, supersedes_id, is_latest
    )
    values (
        v_user_id, p_project_tag, p_memory_type, p_content, p_importance,
        p_source, coalesce(p_tags, '{}'), p_supersedes_id, true
    )
    returning *;
end;
$$;

revoke all on function public.save_bittu_memory_item(text, text, text, real, text, text[], uuid)
    from public, anon;
grant execute on function public.save_bittu_memory_item(text, text, text, real, text, text[], uuid)
    to authenticated;
