-- Comments: rate first, blocks, bans, reports auto-hide, admin-only moderation.
begin;
create extension if not exists pgtap with schema extensions;
select plan(15);

insert into auth.users (id, email, raw_user_meta_data) values
  ('cccccccc-0000-0000-0000-000000000001', 'admin@test.local', '{"full_name": "Admin"}'),
  ('cccccccc-0000-0000-0000-000000000002', 'a@test.local', '{"full_name": "Ana"}'),
  ('cccccccc-0000-0000-0000-000000000003', 'b@test.local', '{"full_name": "Bora"}'),
  ('cccccccc-0000-0000-0000-000000000004', 'c@test.local', '{"full_name": "Ceca"}'),
  ('cccccccc-0000-0000-0000-000000000005', 'd@test.local', '{"full_name": "Duda"}');
update public.profiles set role = 'admin' where id = 'cccccccc-0000-0000-0000-000000000001';
update public.profiles set is_adult = true, terms_version = 1;
insert into public.ads (id, title, brand, video_path, thumbnail_path, duration_ms, is_active) values
  ('dddddddd-0000-0000-0000-000000000001', 'Ad', 'Brand', 'x/video.mp4', 'x/thumb.jpg', 10000, true);
-- Ana, Bora and Duda rated the ad; Ceca has not.
insert into public.ratings (user_id, ad_id, stars, liked) values
  ('cccccccc-0000-0000-0000-000000000002', 'dddddddd-0000-0000-0000-000000000001', 5, true),
  ('cccccccc-0000-0000-0000-000000000003', 'dddddddd-0000-0000-0000-000000000001', 2, false),
  ('cccccccc-0000-0000-0000-000000000005', 'dddddddd-0000-0000-0000-000000000001', 3, true);

create temp table t (k text primary key, v uuid) on commit drop;
grant all on t to authenticated;

set local role authenticated;
-- Ana comments
set local request.jwt.claims to '{"sub": "cccccccc-0000-0000-0000-000000000002", "role": "authenticated"}';
insert into t select 'c1', public.post_comment('dddddddd-0000-0000-0000-000000000001', 'Super reklama');
select is((select stars from public.comments where id = (select v from t where k = 'c1')), 5::smallint,
  'a top-level comment carries the author''s stars');
select throws_ok($$ insert into public.comments (ad_id, user_id, body) values ('dddddddd-0000-0000-0000-000000000001', auth.uid(), 'x') $$,
  '42501', null, 'comments can only be posted through post_comment');

-- Ceca has not rated: sees nothing and cannot post
set local request.jwt.claims to '{"sub": "cccccccc-0000-0000-0000-000000000004", "role": "authenticated"}';
select is_empty($$ select * from public.get_comments('dddddddd-0000-0000-0000-000000000001') $$,
  'comments stay hidden until the user rates the ad');
select throws_ok($$ select public.post_comment('dddddddd-0000-0000-0000-000000000001', 'hi') $$, 'P0001', 'rate_first',
  'posting requires a rating');
select throws_ok($$ select public.ad_summary('dddddddd-0000-0000-0000-000000000001') $$, 'P0001', 'rate_first',
  'the summary also requires a rating');

-- Bora sees it, replies, likes, then blocks Ana
set local request.jwt.claims to '{"sub": "cccccccc-0000-0000-0000-000000000003", "role": "authenticated"}';
select is((select count(*)::int from public.get_comments('dddddddd-0000-0000-0000-000000000001')), 1,
  'after rating the comments are visible');
select lives_ok($$ select public.post_comment('dddddddd-0000-0000-0000-000000000001', 'Ne slažem se', (select v from t where k = 'c1')) $$,
  'replies work');
select is(public.set_comment_like((select v from t where k = 'c1'), true), 1, 'likes are counted');
select lives_ok($$ select public.set_user_blocked('cccccccc-0000-0000-0000-000000000002', true) $$, 'blocking works');
select is((select count(*)::int from public.get_comments('dddddddd-0000-0000-0000-000000000001') where user_id = 'cccccccc-0000-0000-0000-000000000002'),
  0, 'a blocked author''s comments disappear');
select throws_ok($$ select public.admin_set_banned('cccccccc-0000-0000-0000-000000000002', true) $$, 'P0001', 'forbidden',
  'only the admin can ban');

-- Three reports hide a comment
select public.set_user_blocked('cccccccc-0000-0000-0000-000000000002', false);
select public.report_comment((select v from t where k = 'c1'), 'spam');
set local request.jwt.claims to '{"sub": "cccccccc-0000-0000-0000-000000000005", "role": "authenticated"}';
select public.report_comment((select v from t where k = 'c1'), 'abuse');
reset role;
insert into public.comment_reports (comment_id, reporter_id, reason)
values ((select v from t where k = 'c1'), 'cccccccc-0000-0000-0000-000000000001', 'other');
select isnt((select hidden_at from public.comments where id = (select v from t where k = 'c1')), null,
  'three reports hide the comment');

-- Admin bans Ana; her comment is gone for others and she cannot post
set local role authenticated;
set local request.jwt.claims to '{"sub": "cccccccc-0000-0000-0000-000000000001", "role": "authenticated"}';
select is(jsonb_array_length(public.admin_list_reports()), 1, 'the admin sees the reported comment');
select lives_ok($$ select public.admin_set_banned('cccccccc-0000-0000-0000-000000000002', true) $$, 'the admin can ban');
set local request.jwt.claims to '{"sub": "cccccccc-0000-0000-0000-000000000002", "role": "authenticated"}';
select throws_ok($$ select public.post_comment('dddddddd-0000-0000-0000-000000000001', 'again') $$, 'P0001', 'banned',
  'banned users cannot post');

select * from finish();
rollback;
