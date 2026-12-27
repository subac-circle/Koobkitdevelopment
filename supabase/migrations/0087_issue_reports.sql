-- 1.20.0: "Report an Issue" (title, description, up to 2 screenshots OR 1 video) + Shake-to-Report. Staff read the reports.
create table if not exists public.issue_reports (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null,
  user_name text,
  title text not null check (char_length(title) between 3 and 120),
  body text not null check (char_length(body) between 5 and 1000),
  media jsonb not null default '[]'::jsonb,
  app_version text,
  device text,
  status text not null default 'open' check (status in ('open','done')),
  created_at timestamptz not null default now()
);
create index if not exists issue_reports_created_idx on public.issue_reports (created_at desc);
alter table public.issue_reports enable row level security;
revoke all on public.issue_reports from anon, authenticated;

create or replace function public.issue_report_submit(p_title text, p_body text, p_media jsonb default '[]'::jsonb,
                                                      p_version text default null, p_device text default null)
returns uuid language plpgsql security definer set search_path = '' as $$
declare
  v_uid uuid := auth.uid();
  v_id uuid;
  m jsonb;
begin
  if v_uid is null then raise exception 'not signed in'; end if;
  p_title := btrim(coalesce(p_title, '')); p_body := btrim(coalesce(p_body, ''));
  if char_length(p_title) < 3 then raise exception 'title too short'; end if;
  if char_length(p_body) < 5 then raise exception 'description too short'; end if;
  if char_length(p_title) > 120 or char_length(p_body) > 1000 then raise exception 'text too long'; end if;
  if jsonb_typeof(coalesce(p_media, '[]'::jsonb)) <> 'array' or jsonb_array_length(coalesce(p_media, '[]'::jsonb)) > 2 then
    raise exception 'too many files';
  end if;
  for m in select * from jsonb_array_elements(coalesce(p_media, '[]'::jsonb)) loop
    if (m->>'path') is null or (m->>'path') not like v_uid::text || '/%' then raise exception 'bad file path'; end if;
    if coalesce(m->>'kind','') not in ('image','video') then raise exception 'bad file kind'; end if;
  end loop;
  if (select count(*) from public.issue_reports where user_id = v_uid and created_at > now() - interval '1 hour') >= 5 then
    raise exception 'too fast';
  end if;
  insert into public.issue_reports (user_id, user_name, title, body, media, app_version, device)
  values (v_uid, public._duel_name(v_uid), p_title, p_body, coalesce(p_media, '[]'::jsonb),
          left(p_version, 30), left(p_device, 80))
  returning id into v_id;
  return v_id;
end $$;
revoke all on function public.issue_report_submit(text, text, jsonb, text, text) from public, anon;
grant execute on function public.issue_report_submit(text, text, jsonb, text, text) to authenticated;

create or replace function public.issue_reports_list(p_status text default null, p_limit int default 100)
returns jsonb language plpgsql stable security definer set search_path = '' as $$
begin
  if not public.is_staff() then raise exception 'forbidden'; end if;
  return coalesce((
    select jsonb_agg(to_jsonb(r) order by r.created_at desc)
    from (select * from public.issue_reports
          where p_status is null or status = p_status
          order by created_at desc limit least(greatest(p_limit, 1), 200)) r
  ), '[]'::jsonb);
end $$;
revoke all on function public.issue_reports_list(text, int) from public, anon;
grant execute on function public.issue_reports_list(text, int) to authenticated;

create or replace function public.issue_report_set_status(p_id uuid, p_done boolean)
returns void language plpgsql security definer set search_path = '' as $$
begin
  if not public.is_staff() then raise exception 'forbidden'; end if;
  update public.issue_reports set status = case when p_done then 'done' else 'open' end where id = p_id;
end $$;
revoke all on function public.issue_report_set_status(uuid, boolean) from public, anon;
grant execute on function public.issue_report_set_status(uuid, boolean) to authenticated;

-- private bucket: a user uploads only into his own folder <uid>/..., staff can read everything
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('issue-reports', 'issue-reports', false, 31457280,
        array['image/jpeg','image/png','image/webp','video/mp4','video/3gpp','video/quicktime','video/webm'])
on conflict (id) do update set file_size_limit = excluded.file_size_limit, allowed_mime_types = excluded.allowed_mime_types;
drop policy if exists issue_reports_insert on storage.objects;
create policy issue_reports_insert on storage.objects for insert to authenticated
  with check (bucket_id = 'issue-reports' and (storage.foldername(name))[1] = (select auth.uid())::text);
drop policy if exists issue_reports_select on storage.objects;
create policy issue_reports_select on storage.objects for select to authenticated
  using (bucket_id = 'issue-reports' and (public.is_staff() or (storage.foldername(name))[1] = (select auth.uid())::text));
