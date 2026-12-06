-- The advertiser's website: only https addresses, opened only after watching, counted once per user.
begin;
create extension if not exists pgtap with schema extensions;
select plan(14);

insert into auth.users (id, email, raw_user_meta_data) values
  ('aaaaaaaa-0000-0000-0000-000000000001', 'admin@test.local', '{"full_name": "Admin"}'),
  ('aaaaaaaa-0000-0000-0000-000000000002', 'u1@test.local', '{"full_name": "Una"}');
update public.profiles set role = 'admin' where id = 'aaaaaaaa-0000-0000-0000-000000000001';
update public.profiles set is_adult = true, terms_version = 1;

insert into public.ads (id, title, brand, video_path, thumbnail_path, duration_ms, is_active, website_url) values
  ('bbbbbbbb-0000-0000-0000-000000000001', 'Ad 1', 'Brand', 'x/video.mp4', 'x/thumb.jpg', 30000, true,
   'https://www.example.com/summer?utm_source=adrate');

select throws_ok($$ update public.ads set website_url = 'http://example.com' $$, '23514', null, 'http is refused');
select throws_ok($$ update public.ads set website_url = 'https://localhost' $$, '23514', null, 'a host needs a dot');
select throws_ok($$ update public.ads set website_url = 'https://bank.com@evil.example' $$, '23514', null,
  'a user@ part is refused');
select throws_ok($$ update public.ads set website_url = 'https://exa mple.com' $$, '23514', null, 'spaces are refused');
select lives_ok($$ update public.ads set website_url = 'https://shop.example.co.uk:8443/a/b#c' $$,
  'a full https address is accepted');

-- ---- as the admin ----
set local role authenticated;
set local request.jwt.claims to '{"sub": "aaaaaaaa-0000-0000-0000-000000000001", "role": "authenticated"}';
select lives_ok($$ update public.ads set website_url = 'https://example.com' where id = 'bbbbbbbb-0000-0000-0000-000000000001' $$,
  'the admin can change the website');

-- ---- as Una ----
set local request.jwt.claims to '{"sub": "aaaaaaaa-0000-0000-0000-000000000002", "role": "authenticated"}';
update public.ads set website_url = 'https://evil.example';
select is((select website_url from public.ads), 'https://example.com', 'users cannot change the website (RLS)');
select throws_ok($$ select public.record_site_visit('bbbbbbbb-0000-0000-0000-000000000001') $$, 'P0001', 'not_watched',
  'the website counts only after watching');

create temp table t (v uuid) on commit drop;
grant all on t to authenticated;
insert into t select (public.start_view('bbbbbbbb-0000-0000-0000-000000000001') ->> 'view_id')::uuid;
reset role;
update public.ad_views set started_at = now() - interval '5 minutes';
set local role authenticated;
select lives_ok($$ select public.complete_view((select v from t)) $$, 'the view completes');
select lives_ok($$ select public.record_site_visit('bbbbbbbb-0000-0000-0000-000000000001');
                   select public.record_site_visit('bbbbbbbb-0000-0000-0000-000000000001') $$,
  'opening the website twice is fine');
select throws_ok($$ select * from public.ad_site_visits $$, '42501', null, 'visits cannot be read directly');

select public.submit_rating((select v from t), 4, true);
select is((select website_url from public.get_my_ratings()), 'https://example.com', 'my ratings carry the website');
select is(public.ad_summary('bbbbbbbb-0000-0000-0000-000000000001') ->> 'website_url', 'https://example.com',
  'the summary carries the website');

-- ---- as the admin ----
set local request.jwt.claims to '{"sub": "aaaaaaaa-0000-0000-0000-000000000001", "role": "authenticated"}';
select is((public.admin_ad_details('bbbbbbbb-0000-0000-0000-000000000001') ->> 'site_visits')::int, 1,
  'the admin sees one visitor');

select * from finish();
rollback;
