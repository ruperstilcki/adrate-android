-- Ad pauses bought with points, and the status call the app makes at start (SPEC §9, §10).

create table public.ad_pauses (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references public.profiles (id) on delete cascade,
  option text not null check (option in ('1h', '24h')),
  starts_at timestamptz not null,
  ends_at timestamptz not null,
  points_spent int not null check (points_spent > 0),
  created_at timestamptz not null default now(),
  check (ends_at > starts_at)
);
create index ad_pauses_user_idx on public.ad_pauses (user_id, ends_at desc);

alter table public.ad_pauses enable row level security;
create policy pauses_read_own on public.ad_pauses
  for select to authenticated using (user_id = (select auth.uid()) or (select public.is_admin()));
revoke all on public.ad_pauses from anon, authenticated;
grant select on public.ad_pauses to authenticated;

-- Buys an ad-free period with points. Only sold while ads are actually shown; pauses stack up to
-- pause_max_hours ahead. Prices come from app_config (the admin sets them, SPEC §9.2).
create function public.buy_ad_pause(p_option text) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  uid uuid := private.require_member();
  cfg public.app_config;
  price int;
  hours int;
  start_at timestamptz;
  end_at timestamptz;
  p_id uuid;
  bal bigint;
begin
  select * into cfg from public.app_config where id = 1;
  if not (cfg.admob_enabled and cfg.pause_enabled) then raise exception 'pause_unavailable'; end if;
  if p_option = '1h' then
    price := cfg.pause_price_1h; hours := 1;
  elsif p_option = '24h' then
    price := cfg.pause_price_24h; hours := 24;
  else
    raise exception 'invalid_input';
  end if;

  select balance into bal from public.point_balances where user_id = uid for update;
  if bal < price then raise exception 'insufficient_points'; end if;

  select greatest(now(), coalesce(max(ends_at), now())) into start_at from public.ad_pauses where user_id = uid;
  end_at := start_at + make_interval(hours => hours);
  if end_at > now() + make_interval(hours => cfg.pause_max_hours) then raise exception 'pause_limit'; end if;

  insert into public.ad_pauses (user_id, option, starts_at, ends_at, points_spent)
  values (uid, p_option, start_at, end_at, price)
  returning id into p_id;
  bal := private.post_ledger(uid, -price, 'ad_pause', p_id);

  return jsonb_build_object('ends_at', end_at, 'balance', bal);
end
$$;

-- Everything the app needs at start, in one call.
create function public.my_status() returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare
  uid uuid := auth.uid();
  p public.profiles;
  cfg public.app_config;
  b public.point_balances;
  rated_today int;
  total int;
  pause_end timestamptz;
begin
  if uid is null then raise exception 'not_authenticated'; end if;
  select * into p from public.profiles where id = uid;
  if not found then raise exception 'no_profile'; end if;
  select * into cfg from public.app_config where id = 1;
  select * into b from public.point_balances where user_id = uid;
  select count(*) into rated_today from public.ratings
   where user_id = uid and points_awarded > 0 and created_at >= private.day_start();
  select count(*) into total from public.ratings where user_id = uid;
  select max(ends_at) into pause_end from public.ad_pauses where user_id = uid and ends_at > now();

  return jsonb_build_object(
    'user_id', uid,
    'display_name', p.display_name,
    'avatar_url', p.avatar_url,
    'role', p.role,
    'banned', p.banned_at is not null,
    'terms_ok', p.is_adult and coalesce(p.terms_version, 0) >= cfg.terms_version,
    'terms_version', cfg.terms_version,
    'balance', coalesce(b.balance, 0),
    'lifetime_earned', coalesce(b.lifetime_earned, 0),
    'rated_today', rated_today,
    'daily_cap', cfg.daily_rating_cap,
    'ratings_total', total,
    'pause_ends_at', pause_end,
    'min_app_version', cfg.min_app_version);
end
$$;

revoke execute on all functions in schema public from public, anon;
revoke all on all functions in schema private from public, anon, authenticated;
grant execute on function public.buy_ad_pause(text), public.my_status() to authenticated;
