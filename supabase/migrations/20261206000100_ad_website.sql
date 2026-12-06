-- The advertiser's website (SPEC §5): the admin enters it with the ad, users open it after watching,
-- and the admin sees how many users did. Opening the site earns no points.

-- https only, a host with a dot, no "user@" part (https://bank.com@evil.example would open evil.example).
alter table public.ads add column website_url text check (
  website_url is null or (
    char_length(website_url) <= 500
    and website_url ~ '^https://[^[:space:]/?#@:]+\.[^[:space:]/?#@:]+(:[0-9]{1,5})?([/?#][^[:space:]]*)?$'));

grant insert (website_url), update (website_url) on public.ads to authenticated;

-- One row per user and ad: the admin sees how many people opened the site, not how many clicks.
create table public.ad_site_visits (
  ad_id uuid not null references public.ads (id) on delete cascade,
  user_id uuid not null references public.profiles (id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (ad_id, user_id)
);
alter table public.ad_site_visits enable row level security;
-- No policies: only record_site_visit writes and admin_ad_details counts.
revoke all on public.ad_site_visits from anon, authenticated;

-- Called when a user opens the website; only after they watched the ad to the end.
create function public.record_site_visit(p_ad_id uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare
  uid uuid := private.require_member();
begin
  if not exists (select 1 from public.ad_views
                  where user_id = uid and ad_id = p_ad_id and completed_at is not null) then
    raise exception 'not_watched';
  end if;
  insert into public.ad_site_visits (ad_id, user_id) values (p_ad_id, uid) on conflict do nothing;
end
$$;

-- My ratings now carry the website, so it can be opened again later.
drop function public.get_my_ratings(int, timestamptz);
create function public.get_my_ratings(p_limit int default 50, p_before timestamptz default null)
returns table (
  rating_id uuid, ad_id uuid, title text, brand text, thumbnail_path text, stars smallint, liked boolean,
  tags text[], reason text, points_awarded int, created_at timestamptz, website_url text)
language sql stable security definer set search_path = '' as $$
  select r.id, r.ad_id, a.title, a.brand, a.thumbnail_path, r.stars, r.liked, r.tags, r.reason,
         r.points_awarded, r.created_at, a.website_url
    from public.ratings r
    join public.ads a on a.id = r.ad_id
   where r.user_id = (select auth.uid())
     and (p_before is null or r.created_at < p_before)
   order by r.created_at desc
   limit least(greatest(coalesce(p_limit, 50), 1), 200)
$$;

-- As before, plus "website_url", so the discussion screen can offer the website without another request.
create or replace function public.ad_summary(p_ad_id uuid) returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare
  uid uuid := auth.uid();
  result jsonb;
begin
  if uid is null then raise exception 'not_authenticated'; end if;
  if not public.is_admin() and not exists (select 1 from public.ratings where ad_id = p_ad_id and user_id = uid) then
    raise exception 'rate_first';
  end if;
  select jsonb_build_object(
           'ratings', count(*),
           'avg_stars', coalesce(round(avg(stars)::numeric, 2), 0),
           'like_ratio', coalesce(round(avg(case when liked then 1.0 else 0.0 end), 3), 0),
           'histogram', jsonb_build_array(
             count(*) filter (where stars = 1), count(*) filter (where stars = 2),
             count(*) filter (where stars = 3), count(*) filter (where stars = 4),
             count(*) filter (where stars = 5)),
           'website_url', (select a.website_url from public.ads a where a.id = p_ad_id))
    into result
    from public.ratings where ad_id = p_ad_id;
  return result;
end
$$;

-- As before, plus "site_visits": how many users opened the website.
create or replace function public.admin_ad_details(p_ad_id uuid) returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare
  summary jsonb;
  tag_counts jsonb;
  ages jsonb;
  genders jsonb;
  reasons jsonb;
  views jsonb;
  visits int;
begin
  perform private.require_admin();
  summary := public.ad_summary(p_ad_id);

  select jsonb_build_object(
           'started', count(*),
           'completed', count(*) filter (where completed_at is not null),
           'abandoned', count(*) filter (where abandoned_at is not null))
    into views from public.ad_views where ad_id = p_ad_id;

  select count(*) into visits from public.ad_site_visits where ad_id = p_ad_id;

  select coalesce(jsonb_object_agg(tag, n), '{}'::jsonb) into tag_counts
    from (select unnest(tags) as tag, count(*) as n from public.ratings where ad_id = p_ad_id group by 1) t;

  select coalesce(jsonb_object_agg(band, jsonb_build_object('ratings', n, 'avg_stars', avg_stars)), '{}'::jsonb) into ages
    from (
      select private.age_band(d.birth_year) as band, count(*) as n, round(avg(r.stars)::numeric, 2) as avg_stars
        from public.ratings r left join public.profile_details d on d.user_id = r.user_id
       where r.ad_id = p_ad_id group by 1
    ) t;

  select coalesce(jsonb_object_agg(g, jsonb_build_object('ratings', n, 'avg_stars', avg_stars)), '{}'::jsonb) into genders
    from (
      select coalesce(d.gender, 'unknown') as g, count(*) as n, round(avg(r.stars)::numeric, 2) as avg_stars
        from public.ratings r left join public.profile_details d on d.user_id = r.user_id
       where r.ad_id = p_ad_id group by 1
    ) t;

  select coalesce(jsonb_agg(jsonb_build_object('stars', stars, 'liked', liked, 'reason', reason,
                                               'created_at', created_at) order by created_at desc), '[]'::jsonb)
    into reasons
    from (select stars, liked, reason, created_at from public.ratings
           where ad_id = p_ad_id and reason is not null order by created_at desc limit 100) t;

  return jsonb_build_object('summary', summary, 'views', views, 'site_visits', visits, 'tags', tag_counts,
                            'age_bands', ages, 'genders', genders, 'reasons', reasons);
end
$$;

revoke execute on all functions in schema public from public, anon;
grant execute on function public.record_site_visit(uuid), public.get_my_ratings(int, timestamptz) to authenticated;
