-- 0017: chat media (images + voice notes) in a private bucket; access follows chat membership.
-- Files live at <conversation_id>/<file>. Messages must point inside their own conversation folder.
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('chat-media', 'chat-media', false, 3145728, array['image/jpeg','audio/mp4','audio/aac'])
on conflict (id) do nothing;

create function chat_private.can_access_media(p_name text) returns boolean
language plpgsql stable security definer set search_path = '' as $$
declare parts text[]; cid uuid;
begin
  parts := string_to_array(p_name, '/');
  if array_length(parts, 1) is distinct from 2 or parts[2] = '' then return false; end if;
  cid := parts[1]::uuid;
  return chat_private.is_member(cid);
exception when others then
  return false;
end $$;
revoke execute on function chat_private.can_access_media(text) from public, anon;
grant execute on function chat_private.can_access_media(text) to authenticated;

create policy chat_media_select on storage.objects for select to authenticated
  using (bucket_id = 'chat-media' and chat_private.can_access_media(name));
create policy chat_media_insert on storage.objects for insert to authenticated
  with check (bucket_id = 'chat-media' and chat_private.can_access_media(name));

alter table public.chat_messages
  add constraint chat_messages_media_path_chk check (media_path is null or media_path like conversation_id::text || '/%'),
  add constraint chat_messages_voice_secs_chk check (
    kind <> 'voice' or (case when media_meta ->> 'secs' ~ '^[0-9]{1,3}$'
                             then (media_meta ->> 'secs')::int between 1 and 120 else false end));
