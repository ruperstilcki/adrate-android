-- AdRate core: profiles, points, configuration (SPEC §5, §6).
--
-- Security model (SPEC §6):
--  * every table has RLS; anon gets nothing;
--  * signed-in users only SELECT directly; every write that matters (points, views, ratings,
--    comments, pauses, profile) goes through SECURITY DEFINER functions with search_path = '';
--  * helpers that must never be called from the API live in schema `private`, which PostgREST
--    does not expose and `authenticated` cannot use.

create schema if not exists private;
revoke all on schema private from public, anon, authenticated;

-- ---------------------------------------------------------------------------------------------
-- Tables
-- ---------------------------------------------------------------------------------------------

create table public.profiles (
  id uuid primary key references auth.users (id) on delete cascade,
  display_name text not null default 'User' check (char_length(display_name) between 1 and 40),
  avatar_url text check (avatar_url is null or char_length(avatar_url) <= 500),
  role text not null default 'user' check (role in ('user', 'admin')),
  is_adult boolean not null default false,
  terms_version int,
  accepted_terms_at timestamptz,
  banned_at timestamptz,
  created_at timestamptz not null default now()
);

-- Demographics are private: readable by the owner and the admin only (RLS is per row, so these
-- cannot live in `profiles`, which every user reads to show comment authors).
create table public.profile_details (
  user_id uuid primary key references public.profiles (id) on delete cascade,
  birth_year smallint check (birth_year between 1900 and 2100),
  gender text check (gender in ('female', 'male', 'other')),
  city text check (char_length(city) <= 60),
  updated_at timestamptz not null default now()
);

create table public.point_balances (
  user_id uuid primary key references public.profiles (id) on delete cascade,
  balance bigint not null default 0 check (balance >= 0),
  lifetime_earned bigint not null default 0,
  updated_at timestamptz not null default now()
);

-- Append-only history of every point change. (reason, ref_id) is unique, so the same rating or
-- pause can never be booked twice.
create table public.points_ledger (
  id bigint generated always as identity primary key,
  user_id uuid not null references public.profiles (id) on delete cascade,
  delta int not null check (delta <> 0),
  reason text not null check (reason in ('rating', 'ad_pause', 'admin_adjust', 'payout')),
  ref_id uuid,
  note text check (char_length(note) <= 200),
  created_at timestamptz not null default now(),
  unique (reason, ref_id)
);
create index points_ledger_user_idx on public.points_ledger (user_id, id desc);

-- Settings every signed-in user reads (one row).
create table public.app_config (
  id smallint primary key default 1 check (id = 1),
  terms_version int not null default 1 check (terms_version >= 1),
  daily_rating_cap int not null default 30 check (daily_rating_cap between 1 and 1000),
  admob_enabled boolean not null default false,
  -- AdMob: at most one interstitial per two user actions, never right after another one.
  interstitial_every_n int not null default 2 check (interstitial_every_n between 2 and 50),
  interstitial_min_interval_s int not null default 90 check (interstitial_min_interval_s between 30 and 3600),
  pause_enabled boolean not null default false,
  pause_price_1h int not null default 100 check (pause_price_1h > 0),
  pause_price_24h int not null default 1000 check (pause_price_24h > 0),
  pause_max_hours int not null default 48 check (pause_max_hours between 1 and 720),
  min_app_version int not null default 0,
  updated_at timestamptz not null default now()
);
insert into public.app_config default values;

-- Business numbers only the admin sees (SPEC §9).
create table public.admin_settings (
  id smallint primary key default 1 check (id = 1),
  ecpm_estimate_usd numeric(10, 4) not null default 2 check (ecpm_estimate_usd >= 0),
  point_value_usd numeric(12, 6) not null default 0.001 check (point_value_usd > 0),
  payout_pool_percent numeric(5, 2) not null default 40 check (payout_pool_percent between 0 and 90),
  assumed_ratings_per_hour numeric(8, 2) not null default 20 check (assumed_ratings_per_hour > 0),
  pause_margin numeric(6, 2) not null default 2 check (pause_margin >= 1),
  updated_at timestamptz not null default now()
);
insert into public.admin_settings default values;

-- ---------------------------------------------------------------------------------------------
-- Helpers
-- ---------------------------------------------------------------------------------------------

-- Used inside RLS policies, so it lives in `public`; it only reveals the caller's own role.
create function public.is_admin() returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (
    select 1 from public.profiles
    where id = (select auth.uid()) and role = 'admin' and banned_at is null
  )
$$;

create function private.day_start() returns timestamptz
language sql stable set search_path = '' as $$
  select (date_trunc('day', now() at time zone 'Europe/Belgrade')) at time zone 'Europe/Belgrade'
$$;

-- Every user-facing write starts with this: signed in, profile exists, not banned, adult, and
-- the current terms accepted. Returns the caller's id.
create function private.require_member() returns uuid
language plpgsql stable security definer set search_path = '' as $$
declare
  uid uuid := auth.uid();
  p public.profiles;
begin
  if uid is null then raise exception 'not_authenticated'; end if;
  select * into p from public.profiles where id = uid;
  if not found then raise exception 'no_profile'; end if;
  if p.banned_at is not null then raise exception 'banned'; end if;
  if not p.is_adult or coalesce(p.terms_version, 0) < (select c.terms_version from public.app_config c where c.id = 1) then
    raise exception 'terms_required';
  end if;
  return uid;
end
$$;

create function private.require_admin() returns uuid
language plpgsql stable security definer set search_path = '' as $$
begin
  if not public.is_admin() then raise exception 'forbidden'; end if;
  return auth.uid();
end
$$;

-- The only way points change. The balance check (>= 0) aborts any overdraft.
create function private.post_ledger(p_user uuid, p_delta int, p_reason text, p_ref uuid, p_note text default null)
returns bigint
language plpgsql security definer set search_path = '' as $$
declare
  b bigint;
begin
  insert into public.points_ledger (user_id, delta, reason, ref_id, note)
  values (p_user, p_delta, p_reason, p_ref, p_note);
  update public.point_balances
     set balance = balance + p_delta,
         lifetime_earned = lifetime_earned + case when p_reason = 'rating' and p_delta > 0 then p_delta else 0 end,
         updated_at = now()
   where user_id = p_user
  returning balance into b;
  if b is null then raise exception 'no_profile'; end if;
  return b;
end
$$;

-- New sign-up: profile, details and balance rows. Must never fail (that would block sign-up), so
-- every value is defaulted. Only the first name is used, so full Google names are not published.
create function private.handle_new_user() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  insert into public.profiles (id, display_name, avatar_url)
  values (
    new.id,
    left(coalesce(
      nullif(btrim(new.raw_user_meta_data ->> 'given_name'), ''),
      nullif(split_part(btrim(coalesce(new.raw_user_meta_data ->> 'full_name', new.raw_user_meta_data ->> 'name', '')), ' ', 1), ''),
      'User'), 40),
    left(new.raw_user_meta_data ->> 'avatar_url', 500)
  );
  insert into public.profile_details (user_id) values (new.id);
  insert into public.point_balances (user_id) values (new.id);
  return new;
end
$$;

create trigger on_auth_user_created
after insert on auth.users
for each row execute function private.handle_new_user();

-- Keeps updated_at honest on admin-edited rows.
create function private.touch_updated_at() returns trigger
language plpgsql set search_path = '' as $$
begin
  new.updated_at := now();
  return new;
end
$$;

create trigger app_config_touch before update on public.app_config
for each row execute function private.touch_updated_at();
create trigger admin_settings_touch before update on public.admin_settings
for each row execute function private.touch_updated_at();

-- ---------------------------------------------------------------------------------------------
-- RPCs
-- ---------------------------------------------------------------------------------------------

-- First run (and after new terms): nickname, 18+ statement, terms version, optional demographics.
create function public.complete_onboarding(
  p_display_name text,
  p_is_adult boolean,
  p_terms_version int,
  p_birth_year int default null,
  p_gender text default null,
  p_city text default null
) returns void
language plpgsql security definer set search_path = '' as $$
declare
  uid uuid := auth.uid();
  current_terms int;
  name text := btrim(coalesce(p_display_name, ''));
begin
  if uid is null then raise exception 'not_authenticated'; end if;
  if exists (select 1 from public.profiles where id = uid and banned_at is not null) then raise exception 'banned'; end if;
  if not coalesce(p_is_adult, false) then raise exception 'underage'; end if;
  select terms_version into current_terms from public.app_config where id = 1;
  if p_terms_version is null or p_terms_version < current_terms then raise exception 'terms_outdated'; end if;
  if char_length(name) not between 2 and 30 then raise exception 'invalid_name'; end if;
  if p_birth_year is not null and (p_birth_year < 1900 or p_birth_year > extract(year from now())::int - 18) then
    raise exception 'invalid_birth_year';
  end if;
  if p_gender is not null and p_gender not in ('female', 'male', 'other') then raise exception 'invalid_input'; end if;

  update public.profiles
     set display_name = name, is_adult = true, terms_version = p_terms_version, accepted_terms_at = now()
   where id = uid;
  if not found then raise exception 'no_profile'; end if;
  update public.profile_details
     set birth_year = p_birth_year, gender = p_gender, city = nullif(left(btrim(coalesce(p_city, '')), 60), ''),
         updated_at = now()
   where user_id = uid;
end
$$;

-- Profile edits from the Profile screen. Role, ban and terms are never writable by users.
create function public.update_my_profile(
  p_display_name text,
  p_birth_year int default null,
  p_gender text default null,
  p_city text default null
) returns void
language plpgsql security definer set search_path = '' as $$
declare
  uid uuid := private.require_member();
  name text := btrim(coalesce(p_display_name, ''));
begin
  if char_length(name) not between 2 and 30 then raise exception 'invalid_name'; end if;
  if p_birth_year is not null and (p_birth_year < 1900 or p_birth_year > extract(year from now())::int - 18) then
    raise exception 'invalid_birth_year';
  end if;
  if p_gender is not null and p_gender not in ('female', 'male', 'other') then raise exception 'invalid_input'; end if;
  update public.profiles set display_name = name where id = uid;
  update public.profile_details
     set birth_year = p_birth_year, gender = p_gender, city = nullif(left(btrim(coalesce(p_city, '')), 60), ''),
         updated_at = now()
   where user_id = uid;
end
$$;

-- In-app account deletion (Play policy). Everything personal cascades from auth.users; ratings
-- stay as anonymous statistics (user_id set to null), as the privacy policy says.
create function public.delete_my_account() returns void
language plpgsql security definer set search_path = '' as $$
begin
  if auth.uid() is null then raise exception 'not_authenticated'; end if;
  -- The admin owns the uploaded ads; hand over the role in the SQL editor first.
  if public.is_admin() then raise exception 'admin_cannot_self_delete'; end if;
  delete from auth.users where id = auth.uid();
end
$$;

-- ---------------------------------------------------------------------------------------------
-- RLS
-- ---------------------------------------------------------------------------------------------

alter table public.profiles enable row level security;
alter table public.profile_details enable row level security;
alter table public.point_balances enable row level security;
alter table public.points_ledger enable row level security;
alter table public.app_config enable row level security;
alter table public.admin_settings enable row level security;

create policy profiles_read on public.profiles
  for select to authenticated using (true);

create policy details_read on public.profile_details
  for select to authenticated using (user_id = (select auth.uid()) or (select public.is_admin()));

create policy balances_read on public.point_balances
  for select to authenticated using (user_id = (select auth.uid()) or (select public.is_admin()));

create policy ledger_read on public.points_ledger
  for select to authenticated using (user_id = (select auth.uid()) or (select public.is_admin()));

create policy config_read on public.app_config
  for select to authenticated using (true);
create policy config_admin_update on public.app_config
  for update to authenticated using ((select public.is_admin())) with check ((select public.is_admin()));

create policy admin_settings_read on public.admin_settings
  for select to authenticated using ((select public.is_admin()));
create policy admin_settings_update on public.admin_settings
  for update to authenticated using ((select public.is_admin())) with check ((select public.is_admin()));

-- ---------------------------------------------------------------------------------------------
-- Grants (Supabase grants everything to anon/authenticated by default; take it back)
-- ---------------------------------------------------------------------------------------------

revoke all on all tables in schema public from anon, authenticated;
grant select on public.profiles, public.profile_details, public.point_balances, public.points_ledger,
  public.app_config, public.admin_settings to authenticated;
grant update (daily_rating_cap, admob_enabled, interstitial_every_n, interstitial_min_interval_s, pause_enabled,
  pause_price_1h, pause_price_24h, pause_max_hours, min_app_version, terms_version)
  on public.app_config to authenticated;
grant update (ecpm_estimate_usd, point_value_usd, payout_pool_percent, assumed_ratings_per_hour, pause_margin)
  on public.admin_settings to authenticated;

revoke all on all functions in schema private from public, anon, authenticated;
-- The Auth server inserts into auth.users as supabase_auth_admin, which fires handle_new_user.
grant usage on schema private to supabase_auth_admin;
grant execute on function private.handle_new_user() to supabase_auth_admin;
revoke execute on all functions in schema public from public, anon;
grant execute on function public.is_admin() to authenticated;
grant execute on function public.complete_onboarding(text, boolean, int, int, text, text) to authenticated;
grant execute on function public.update_my_profile(text, int, text, text) to authenticated;
grant execute on function public.delete_my_account() to authenticated;
