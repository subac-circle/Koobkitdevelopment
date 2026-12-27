-- 0039: the "Calls" tab of the chat section: my finished calls with the other person's name and picture.
-- profiles are private (own row only), so this must be a security-definer function. Read-only; changes no table.
-- Rollback: supabase/rollback/0039_call_log.down.sql
create or replace function public.call_log(p_limit int default 50)
returns table (id uuid, conversation_id uuid, kind text, status text, outgoing boolean,
               peer_id uuid, peer_name text, peer_avatar text, created_at timestamptz, secs int)
language sql stable security definer set search_path = '' as $$
    select c.id, c.conversation_id, c.kind, c.status,
           c.caller_id = (select auth.uid()),
           p.id,
           coalesce(nullif(btrim(p.display_name), ''), p.username, '?'),
           p.avatar_url,
           c.created_at,
           case when c.answered_at is not null and c.ended_at is not null
                then greatest(0, extract(epoch from (c.ended_at - c.answered_at))::int) else 0 end
      from public.calls c
      join public.profiles p
        on p.id = case when c.caller_id = (select auth.uid()) then c.callee_id else c.caller_id end
     where (select auth.uid()) in (c.caller_id, c.callee_id)
       and c.status <> 'ringing'
     order by c.created_at desc
     limit least(greatest(coalesce(p_limit, 50), 1), 100);
$$;
revoke all on function public.call_log(int) from public, anon;
grant execute on function public.call_log(int) to authenticated;
