-- =====================================================================
-- egerony - 0001_identity.sql
-- Identity: roles, profiles, helper functions, audit log, RLS.
-- Run in: Supabase Dashboard > SQL Editor (as the default postgres role).
-- Safe order: run this file ONCE, top to bottom.
-- =====================================================================

-- ---------- 1. Role enum ----------
create type public.app_role as enum ('user', 'referee', 'owner');

-- ---------- 2. Profiles ----------
create table public.profiles (
    id           uuid primary key references auth.users (id) on delete cascade,
    email        text,
    display_name text not null default '' check (char_length(display_name) <= 60),
    phone        text check (phone is null or char_length(phone) <= 20),
    avatar_url   text,
    role         public.app_role not null default 'user',
    created_at   timestamptz not null default now(),
    updated_at   timestamptz not null default now()
);

create or replace function public.set_updated_at()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
    new.updated_at = now();
    return new;
end;
$$;

create trigger profiles_set_updated_at
    before update on public.profiles
    for each row execute function public.set_updated_at();

-- ---------- 3. Role helper functions (used by RLS in every later table) ----------
-- SECURITY DEFINER so they can read profiles without triggering RLS recursion.
create or replace function public.has_role(required public.app_role)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select exists (
        select 1 from public.profiles p
        where p.id = (select auth.uid()) and p.role = required
    );
$$;

create or replace function public.is_owner()
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select public.has_role('owner'::public.app_role);
$$;

create or replace function public.is_staff()
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select exists (
        select 1 from public.profiles p
        where p.id = (select auth.uid()) and p.role in ('referee', 'owner')
    );
$$;

revoke all on function public.has_role(public.app_role) from public, anon;
revoke all on function public.is_owner() from public, anon;
revoke all on function public.is_staff() from public, anon;
grant execute on function public.has_role(public.app_role) to authenticated;
grant execute on function public.is_owner() to authenticated;
grant execute on function public.is_staff() to authenticated;

-- ---------- 4. Auto-create profile when a user signs up ----------
create or replace function public.handle_new_user()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
    insert into public.profiles (id, email, display_name)
    values (
        new.id,
        new.email,
        left(
            coalesce(
                nullif(trim(new.raw_user_meta_data ->> 'display_name'), ''),
                split_part(coalesce(new.email, ''), '@', 1)
            ),
            60
        )
    );
    return new;
end;
$$;

create trigger on_auth_user_created
    after insert on auth.users
    for each row execute function public.handle_new_user();

-- ---------- 5. Audit log ----------
create table public.audit_logs (
    id         bigint generated always as identity primary key,
    actor_id   uuid references auth.users (id) on delete set null,
    action     text not null,
    entity     text not null,
    entity_id  text,
    details    jsonb not null default '{}'::jsonb,
    created_at timestamptz not null default now()
);

create index audit_logs_created_at_idx on public.audit_logs (created_at desc);

-- Internal helper: only other SECURITY DEFINER functions call this.
create or replace function public.log_audit(
    p_action text,
    p_entity text,
    p_entity_id text default null,
    p_details jsonb default '{}'::jsonb
)
returns void
language sql
security definer
set search_path = ''
as $$
    insert into public.audit_logs (actor_id, action, entity, entity_id, details)
    values ((select auth.uid()), p_action, p_entity, p_entity_id, coalesce(p_details, '{}'::jsonb));
$$;

revoke all on function public.log_audit(text, text, text, jsonb) from public, anon, authenticated;

-- ---------- 6. Owner-only role management ----------
create or replace function public.set_user_role(target uuid, new_role public.app_role)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
    old_role public.app_role;
begin
    if not public.is_owner() then
        raise exception 'forbidden' using errcode = '42501';
    end if;
    if target = (select auth.uid()) then
        raise exception 'cannot change your own role' using errcode = '22023';
    end if;

    select role into old_role from public.profiles where id = target;
    if old_role is null then
        raise exception 'user not found' using errcode = 'P0002';
    end if;

    update public.profiles set role = new_role where id = target;

    perform public.log_audit(
        'set_user_role', 'profiles', target::text,
        jsonb_build_object('from', old_role::text, 'to', new_role::text)
    );
end;
$$;

revoke all on function public.set_user_role(uuid, public.app_role) from public, anon;
grant execute on function public.set_user_role(uuid, public.app_role) to authenticated;

-- ---------- 7. Row Level Security ----------
alter table public.profiles   enable row level security;
alter table public.audit_logs enable row level security;

-- profiles: everyone reads/updates only their own row; owners can read all.
create policy "profiles_select_own"
    on public.profiles for select to authenticated
    using (id = (select auth.uid()));

create policy "profiles_select_owner"
    on public.profiles for select to authenticated
    using (public.is_owner());

create policy "profiles_update_own"
    on public.profiles for update to authenticated
    using (id = (select auth.uid()))
    with check (id = (select auth.uid()));

-- audit_logs: owner can read; nobody writes directly (only definer functions).
create policy "audit_select_owner"
    on public.audit_logs for select to authenticated
    using (public.is_owner());

-- Table privileges. Users can NOT change role/email/id: only these columns are updatable.
revoke all on public.profiles   from anon, authenticated;
revoke all on public.audit_logs from anon, authenticated;

grant select on public.profiles to authenticated;
grant update (display_name, phone, avatar_url) on public.profiles to authenticated;
grant select on public.audit_logs to authenticated;

-- ---------- 8. Safe public view (names only, no email/phone) ----------
-- Used later to show opponent / participant names. Runs with the view owner's rights.
create or replace view public.public_profiles as
    select id, display_name, avatar_url
    from public.profiles;

revoke all on public.public_profiles from anon, authenticated;
grant select on public.public_profiles to authenticated;
