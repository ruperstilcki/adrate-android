-- Ad pauses: only while ads run, paid with points, capped; admin-only settings.
begin;
create extension if not exists pgtap with schema extensions;
select plan(10);

insert into auth.users (id, email, raw_user_meta_data) values
  ('eeeeeeee-0000-0000-0000-000000000001', 'admin@test.local', '{"full_name": "Admin"}'),
  ('eeeeeeee-0000-0000-0000-000000000002', 'u@test.local', '{"full_name": "Uroš"}');
update public.profiles set role = 'admin' where id = 'eeeeeeee-0000-0000-0000-000000000001';
update public.profiles set is_adult = true, terms_version = 1;
update public.point_balances set balance = 150 where user_id = 'eeeeeeee-0000-0000-0000-000000000002';

set local role authenticated;
set local request.jwt.claims to '{"sub": "eeeeeeee-0000-0000-0000-000000000002", "role": "authenticated"}';
select throws_ok($$ select public.buy_ad_pause('1h') $$, 'P0001', 'pause_unavailable',
  'no pause is sold while ads are off');
update public.app_config set admob_enabled = true;  -- RLS filters the row out: nothing changes
select is((select admob_enabled from public.app_config), false, 'users cannot switch ads on');
select is((select count(*)::int from public.app_config), 1, 'users can read the public config');

-- Admin switches ads and pauses on
set local request.jwt.claims to '{"sub": "eeeeeeee-0000-0000-0000-000000000001", "role": "authenticated"}';
select lives_ok($$ update public.app_config set admob_enabled = true, pause_enabled = true, pause_price_1h = 100, pause_max_hours = 2 $$,
  'the admin changes the config');
select lives_ok($$ update public.admin_settings set ecpm_estimate_usd = 3 $$, 'the admin changes business settings');

set local request.jwt.claims to '{"sub": "eeeeeeee-0000-0000-0000-000000000002", "role": "authenticated"}';
select is((public.buy_ad_pause('1h') ->> 'balance')::bigint, 50::bigint, 'a pause costs its price in points');
select isnt(public.my_status() ->> 'pause_ends_at', null, 'my_status shows the pause end');
select throws_ok($$ select public.buy_ad_pause('1h') $$, 'P0001', 'insufficient_points', 'no overdraft');
reset role;
update public.point_balances set balance = 1000 where user_id = 'eeeeeeee-0000-0000-0000-000000000002';
set local role authenticated;
select lives_ok($$ select public.buy_ad_pause('1h') $$, 'pauses stack');
select throws_ok($$ select public.buy_ad_pause('1h') $$, 'P0001', 'pause_limit', 'up to pause_max_hours ahead');

select * from finish();
rollback;
