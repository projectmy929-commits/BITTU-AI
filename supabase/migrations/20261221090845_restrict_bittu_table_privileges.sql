-- Restrict BITTU app roles to the operations used by its authenticated API.
-- The dedicated project had broader default table and sequence grants than BITTU needs.

revoke all privileges on table public.bittu_messages from anon, authenticated, public;
revoke all privileges on table public.bittu_session_memories from anon, authenticated, public;
revoke all privileges on table public.bittu_chat_requests from anon, authenticated, public;

grant select, insert, delete on table public.bittu_messages to authenticated;
grant select, insert, update, delete on table public.bittu_session_memories to authenticated;
grant select, insert, update on table public.bittu_chat_requests to authenticated;

revoke all privileges on sequence public.bittu_messages_id_seq from anon, authenticated, public;
grant usage, select on sequence public.bittu_messages_id_seq to authenticated;
