-- Watching and rating: server clock, one open view, double submit, daily cap, privacy.
begin;
create extension if not exists pgtap with schema extensions;
select plan(22);

insert into auth.users (id, email, raw_user_meta_data) values
  ('aaaaaaaa-0000-0000-0000-000000000001', 'admin@test.local', '{"full_name": "Admin"}'),
  ('aaaaaaaa-0000-0000-0000-000000000002', 'u1@test.local', '{"full_name": "Una"}'),
  ('aaaaaaaa-0000-0000-0000-000000000003', 'u2@test.local', '{"full_name": "Vuk"}');
update public.profiles set role = 'admin' where id = 'aaaaaaaa-0000-0000-0000-000000000001';
update public.profiles set is_adult = true, terms_version = 1;
update public.app_config set daily_rating_cap = 2;

insert into public.ads (id, title, brand, video_path, thumbnail_path, duration_ms, points_reward, is_active) values
  ('bbbbbbbb-0000-0000-0000-000000000001', 'Ad 1', 'Brand', 'x/video.mp4', 'x/thumb.jpg', 30000, 10, true),
  ('bbbbbbbb-0000-0000-0000-000000000002', 'Ad 2', 'Brand', 'y/video.mp4', 'y/thumb.jpg', 20000, 10, true),
  ('bbbbbbbb-0000-0000-0000-000000000003', 'Ad 3', 'Brand', 'z/video.mp4', 'z/thumb.jpg', 15000, 10, true),
  ('bbbbbbbb-0000-0000-0000-000000000004', 'Hidden', 'Brand', 'w/video.mp4', 'w/thumb.jpg', 15000, 10, false);

-- ---- as Una ----
set local role authenticated;
set local request.jwt.claims to '{"sub": "aaaaaaaa-0000-0000-0000-000000000002", "role": "authenticated"}';

select is((select count(*)::int from public.get_feed()), 3, 'feed lists active ads only');
select throws_ok($$ select public.start_view('bbbbbbbb-0000-0000-0000-000000000004') $$, 'P0001', 'ad_unavailable',
  'inactive ads cannot be watched');
select throws_ok($$ insert into public.ads (title, brand, video_path, thumbnail_path, duration_ms) values ('x','y','a','b',5000) $$,
  '42501', null, 'users cannot add ads');

create temp table t (k text primary key, v uuid) on commit drop;
grant all on t to authenticated;
insert into t select 'v1', (public.start_view('bbbbbbbb-0000-0000-0000-000000000001') ->> 'view_id')::uuid;

select is((public.complete_view((select v from t where k = 'v1')) ->> 'completed')::boolean, false,
  'completing right away is refused');
select ok((public.complete_view((select v from t where k = 'v1')) ->> 'remaining_ms')::int > 25000,
  'and the remaining time is reported');
select throws_ok($$ select public.submit_rating((select v from t where k = 'v1'), 5, true) $$, 'P0001', 'not_watched',
  'rating an unfinished view is refused');

-- A second view abandons the first: no parallel farming.
insert into t select 'v2', (public.start_view('bbbbbbbb-0000-0000-0000-000000000002') ->> 'view_id')::uuid;
reset role;
update public.ad_views set started_at = now() - interval '5 minutes';
set local role authenticated;
select throws_ok($$ select public.complete_view((select v from t where k = 'v1')) $$, 'P0001', 'view_abandoned',
  'starting another ad abandons the open view');
select is((public.complete_view((select v from t where k = 'v2')) ->> 'completed')::boolean, true,
  'a view completes once the ad duration has passed on the server');

select is((public.submit_rating((select v from t where k = 'v2'), 4, true, array['funny'], 'Nice', true) ->> 'points_awarded')::int,
  10, 'rating awards the ad points');
select is((public.submit_rating((select v from t where k = 'v2'), 1, false) ->> 'points_awarded')::int, 10,
  'submitting the same view again returns the first result');
select is((select balance from public.point_balances where user_id = auth.uid()), 10::bigint,
  'points were booked once');
select is((select count(*)::int from public.comments), 1, 'the public "why" became a comment');
select throws_ok($$ select public.start_view('bbbbbbbb-0000-0000-0000-000000000002') $$, 'P0001', 'already_rated',
  'an ad can be rated only once');
select is((select count(*)::int from public.get_feed()), 2, 'rated ads leave the feed');

-- Daily cap 2: second rated ad still pays, the third does not.
insert into t select 'v3', (public.start_view('bbbbbbbb-0000-0000-0000-000000000003') ->> 'view_id')::uuid;
reset role;
update public.ad_views set started_at = now() - interval '5 minutes' where id = (select v from t where k = 'v3');
set local role authenticated;
select lives_ok($$ select public.complete_view((select v from t where k = 'v3')) $$, 'third view completes');
select is((public.submit_rating((select v from t where k = 'v3'), 3, false) ->> 'cap_reached')::boolean, true,
  'the cap is reported when reached');
insert into t select 'v4', (public.start_view('bbbbbbbb-0000-0000-0000-000000000001') ->> 'view_id')::uuid;
reset role;
update public.ad_views set started_at = now() - interval '5 minutes' where id = (select v from t where k = 'v4');
set local role authenticated;
select lives_ok($$ select public.complete_view((select v from t where k = 'v4')) $$, 'fourth view completes');
select is((public.submit_rating((select v from t where k = 'v4'), 2, false) ->> 'points_awarded')::int, 0,
  'ratings over the daily cap are saved without points');

-- ---- as Vuk ----
set local request.jwt.claims to '{"sub": "aaaaaaaa-0000-0000-0000-000000000003", "role": "authenticated"}';
select is_empty($$ select * from public.ad_views $$, 'other users'' views are private');
select is_empty($$ select * from public.ratings $$, 'other users'' ratings are private');
select is_empty($$ select * from public.points_ledger $$, 'other users'' points are private');
select throws_ok($$ select public.complete_view((select v from t where k = 'v2')) $$, 'P0001', 'view_not_found',
  'nobody can complete someone else''s view');

select * from finish();
rollback;
