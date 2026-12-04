-- Watching and rating (SPEC §7): the server clock decides whether an ad was watched to the end.

create table public.ad_views (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references public.profiles (id) on delete cascade,
  ad_id uuid not null references public.ads (id) on delete cascade,
  started_at timestamptz not null default now(),
  completed_at timestamptz,
  abandoned_at timestamptz
);
-- One open view per user: watching time is capped by real time (no parallel "farming").
create unique index ad_views_one_open on public.ad_views (user_id)
  where completed_at is null and abandoned_at is null;
create index ad_views_user_idx on public.ad_views (user_id, started_at desc);
create index ad_views_ad_idx on public.ad_views (ad_id);

create table public.ratings (
  id uuid primary key default gen_random_uuid(),
  -- Set to null when the account is deleted: the rating stays as an anonymous statistic.
  user_id uuid references public.profiles (id) on delete set null,
  ad_id uuid not null references public.ads (id) on delete cascade,
  view_id uuid unique references public.ad_views (id) on delete set null,
  stars smallint not null check (stars between 1 and 5),
  liked boolean not null,
  tags text[] not null default '{}' check (
    cardinality(tags) <= 5
    and tags <@ array['funny', 'informative', 'creative', 'memorable', 'annoying', 'too_long', 'boring', 'confusing']::text[]),
  -- The private "why": for the admin (and later the advertiser), never shown to other users.
  reason text check (char_length(reason) <= 1000),
  points_awarded int not null default 0 check (points_awarded >= 0),
  created_at timestamptz not null default now(),
  unique (user_id, ad_id)
);
create index ratings_ad_idx on public.ratings (ad_id);
create index ratings_user_idx on public.ratings (user_id, created_at desc);

alter table public.ad_views enable row level security;
alter table public.ratings enable row level security;

create policy views_read_own on public.ad_views
  for select to authenticated using (user_id = (select auth.uid()) or (select public.is_admin()));
create policy ratings_read_own on public.ratings
  for select to authenticated using (user_id = (select auth.uid()) or (select public.is_admin()));

revoke all on public.ad_views, public.ratings from anon, authenticated;
grant select on public.ad_views, public.ratings to authenticated;

-- ---------------------------------------------------------------------------------------------

-- Starts the server clock for one ad. The client starts playback only after this returns.
create function public.start_view(p_ad_id uuid) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  uid uuid := private.require_member();
  a public.ads;
  starts int;
  v_id uuid;
begin
  -- Serialize this user's requests (one open view, rate limit).
  perform 1 from public.point_balances where user_id = uid for update;

  select * into a from public.ads where id = p_ad_id and is_active;
  if not found then raise exception 'ad_unavailable'; end if;
  if exists (select 1 from public.ratings where user_id = uid and ad_id = p_ad_id) then
    raise exception 'already_rated';
  end if;
  select count(*) into starts from public.ad_views where user_id = uid and started_at > now() - interval '1 hour';
  if starts >= 120 then raise exception 'rate_limited'; end if;

  update public.ad_views set abandoned_at = now()
   where user_id = uid and completed_at is null and abandoned_at is null;
  insert into public.ad_views (user_id, ad_id) values (uid, p_ad_id) returning id into v_id;

  return jsonb_build_object(
    'view_id', v_id, 'ad_id', a.id, 'duration_ms', a.duration_ms, 'video_path', a.video_path,
    'title', a.title, 'brand', a.brand, 'points_reward', a.points_reward);
end
$$;

-- Marks a view as watched once enough server time has passed. Idempotent; if called too early it
-- answers with the remaining milliseconds instead of failing, so the client can wait and retry.
create function public.complete_view(p_view_id uuid) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  uid uuid := private.require_member();
  v public.ad_views;
  duration int;
  remaining bigint;
begin
  select * into v from public.ad_views where id = p_view_id and user_id = uid for update;
  if not found then raise exception 'view_not_found'; end if;
  if v.completed_at is not null then
    return jsonb_build_object('completed', true, 'remaining_ms', 0);
  end if;
  if v.abandoned_at is not null then raise exception 'view_abandoned'; end if;
  if now() - v.started_at > interval '2 hours' then raise exception 'view_expired'; end if;

  select duration_ms into duration from public.ads where id = v.ad_id;
  remaining := duration - 1500 - (extract(epoch from (now() - v.started_at)) * 1000)::bigint;
  if remaining > 0 then
    return jsonb_build_object('completed', false, 'remaining_ms', remaining);
  end if;

  update public.ad_views set completed_at = now() where id = v.id;
  return jsonb_build_object('completed', true, 'remaining_ms', 0);
end
$$;

-- Saves a rating for a completed view, awards points (daily cap, ad budget) and, if the user
-- wants, posts the "why" as a public comment. Safe to retry: the same view returns the same result.
create function public.submit_rating(
  p_view_id uuid,
  p_stars int,
  p_liked boolean,
  p_tags text[] default '{}',
  p_reason text default null,
  p_post_publicly boolean default false
) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  uid uuid := private.require_member();
  v public.ad_views;
  a public.ads;
  existing public.ratings;
  cfg public.app_config;
  rewarded_today int;
  rewarded_for_ad int;
  pts int := 0;
  cap_reached boolean := false;
  r_id uuid;
  bal bigint;
  why text := nullif(btrim(coalesce(p_reason, '')), '');
  tags text[] := coalesce(p_tags, '{}');
begin
  perform 1 from public.point_balances where user_id = uid for update;

  select * into v from public.ad_views where id = p_view_id and user_id = uid;
  if not found then raise exception 'view_not_found'; end if;

  select * into existing from public.ratings where view_id = v.id;
  if found then
    select balance into bal from public.point_balances where user_id = uid;
    return jsonb_build_object('rating_id', existing.id, 'points_awarded', existing.points_awarded,
                              'balance', bal, 'cap_reached', false);
  end if;

  if v.completed_at is null then raise exception 'not_watched'; end if;
  if v.completed_at < now() - interval '24 hours' then raise exception 'view_expired'; end if;
  if exists (select 1 from public.ratings where user_id = uid and ad_id = v.ad_id) then
    raise exception 'already_rated';
  end if;
  if p_stars is null or p_stars not between 1 and 5 then raise exception 'invalid_stars'; end if;
  if p_liked is null then raise exception 'invalid_input'; end if;
  if cardinality(tags) > 5 or not (tags <@ array['funny', 'informative', 'creative', 'memorable', 'annoying',
      'too_long', 'boring', 'confusing']::text[]) then
    raise exception 'invalid_tags';
  end if;
  if char_length(why) > 1000 then raise exception 'invalid_body'; end if;

  select * into a from public.ads where id = v.ad_id;
  select * into cfg from public.app_config where id = 1;

  select count(*) into rewarded_today from public.ratings
   where user_id = uid and points_awarded > 0 and created_at >= private.day_start();
  select count(*) into rewarded_for_ad from public.ratings where ad_id = a.id and points_awarded > 0;

  if rewarded_today >= cfg.daily_rating_cap then
    cap_reached := true;
  elsif a.is_active and a.points_reward > 0
        and (a.max_rewarded_ratings is null or rewarded_for_ad < a.max_rewarded_ratings) then
    pts := a.points_reward;
  end if;

  insert into public.ratings (user_id, ad_id, view_id, stars, liked, tags, reason, points_awarded)
  values (uid, a.id, v.id, p_stars, p_liked, tags, why, pts)
  returning id into r_id;

  if coalesce(p_post_publicly, false) and why is not null then
    insert into public.comments (ad_id, user_id, rating_id, stars, liked, body)
    values (a.id, uid, r_id, p_stars, p_liked, why);
  end if;

  if pts > 0 then
    bal := private.post_ledger(uid, pts, 'rating', r_id);
  else
    select balance into bal from public.point_balances where user_id = uid;
  end if;

  return jsonb_build_object('rating_id', r_id, 'points_awarded', pts, 'balance', bal,
                            'cap_reached', cap_reached or (pts > 0 and rewarded_today + 1 >= cfg.daily_rating_cap));
end
$$;

-- Active ads the caller has not rated yet. pending_view_id: watched (under 24 h) but not rated,
-- so the feed can offer "Rate now" instead of making the user watch again.
create function public.get_feed(p_limit int default 30)
returns table (
  id uuid, title text, brand text, category text, description text, thumbnail_path text,
  video_path text, duration_ms int, points_reward int, pending_view_id uuid, created_at timestamptz)
language sql stable security invoker set search_path = '' as $$
  select a.id, a.title, a.brand, a.category, a.description, a.thumbnail_path, a.video_path,
         a.duration_ms, a.points_reward,
         (select v.id from public.ad_views v
           where v.ad_id = a.id and v.user_id = (select auth.uid()) and v.completed_at is not null
             and v.completed_at > now() - interval '24 hours'
           order by v.completed_at desc limit 1),
         a.created_at
    from public.ads a
   where a.is_active
     and not exists (select 1 from public.ratings r where r.ad_id = a.id and r.user_id = (select auth.uid()))
   order by a.created_at desc
   limit least(greatest(coalesce(p_limit, 30), 1), 100)
$$;

-- The caller's ratings with the ad's title, also for ads that were deactivated since.
create function public.get_my_ratings(p_limit int default 50, p_before timestamptz default null)
returns table (
  rating_id uuid, ad_id uuid, title text, brand text, thumbnail_path text, stars smallint, liked boolean,
  tags text[], reason text, points_awarded int, created_at timestamptz)
language sql stable security definer set search_path = '' as $$
  select r.id, r.ad_id, a.title, a.brand, a.thumbnail_path, r.stars, r.liked, r.tags, r.reason,
         r.points_awarded, r.created_at
    from public.ratings r
    join public.ads a on a.id = r.ad_id
   where r.user_id = (select auth.uid())
     and (p_before is null or r.created_at < p_before)
   order by r.created_at desc
   limit least(greatest(coalesce(p_limit, 50), 1), 200)
$$;

revoke execute on all functions in schema public from public, anon;
revoke all on all functions in schema private from public, anon, authenticated;
grant execute on function public.start_view(uuid), public.complete_view(uuid),
  public.submit_rating(uuid, int, boolean, text[], text, boolean), public.get_feed(int),
  public.get_my_ratings(int, timestamptz) to authenticated;
