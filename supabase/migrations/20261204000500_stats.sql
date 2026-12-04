-- Statistics (SPEC §11): a summary for users who rated the ad, full numbers for the admin.

create function private.age_band(p_birth_year int) returns text
language sql stable set search_path = '' as $$
  select case
    when p_birth_year is null then 'unknown'
    when extract(year from now())::int - p_birth_year < 25 then '18-24'
    when extract(year from now())::int - p_birth_year < 35 then '25-34'
    when extract(year from now())::int - p_birth_year < 45 then '35-44'
    when extract(year from now())::int - p_birth_year < 55 then '45-54'
    else '55+'
  end
$$;

-- What others thought: only after the caller has rated the ad themselves (or for the admin).
create function public.ad_summary(p_ad_id uuid) returns jsonb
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
             count(*) filter (where stars = 5)))
    into result
    from public.ratings where ad_id = p_ad_id;
  return result;
end
$$;

-- One row per ad for the admin list.
create function public.admin_ad_stats() returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare
  result jsonb;
begin
  perform private.require_admin();
  select coalesce(jsonb_agg(row_to_json(x) order by x.created_at desc), '[]'::jsonb) into result
    from (
      select a.id, a.title, a.brand, a.category, a.is_active, a.thumbnail_path, a.duration_ms, a.points_reward,
             a.created_at,
             (select count(*) from public.ad_views v where v.ad_id = a.id)::int as views_started,
             (select count(*) from public.ad_views v where v.ad_id = a.id and v.completed_at is not null)::int as views_completed,
             coalesce(r.ratings, 0)::int as ratings,
             coalesce(r.avg_stars, 0) as avg_stars,
             coalesce(r.like_ratio, 0) as like_ratio,
             coalesce(r.points_paid, 0)::int as points_paid
        from public.ads a
        left join (
          select ad_id, count(*) as ratings, round(avg(stars)::numeric, 2) as avg_stars,
                 round(avg(case when liked then 1.0 else 0.0 end), 3) as like_ratio, sum(points_awarded) as points_paid
            from public.ratings group by ad_id
        ) r on r.ad_id = a.id
    ) x;
  return result;
end
$$;

-- Everything about one ad: histogram, tags, demographics and the latest private "why"s.
create function public.admin_ad_details(p_ad_id uuid) returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare
  summary jsonb;
  tag_counts jsonb;
  ages jsonb;
  genders jsonb;
  reasons jsonb;
  views jsonb;
begin
  perform private.require_admin();
  summary := public.ad_summary(p_ad_id);

  select jsonb_build_object(
           'started', count(*),
           'completed', count(*) filter (where completed_at is not null),
           'abandoned', count(*) filter (where abandoned_at is not null))
    into views from public.ad_views where ad_id = p_ad_id;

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

  return jsonb_build_object('summary', summary, 'views', views, 'tags', tag_counts, 'age_bands', ages,
                            'genders', genders, 'reasons', reasons);
end
$$;

revoke execute on all functions in schema public from public, anon;
revoke all on all functions in schema private from public, anon, authenticated;
grant execute on function public.ad_summary(uuid), public.admin_ad_stats(), public.admin_ad_details(uuid)
  to authenticated;
