-- Core: sign-up trigger, onboarding, role escalation, account deletion, anon access.
begin;
create extension if not exists pgtap with schema extensions;
select plan(14);

insert into auth.users (id, email, raw_user_meta_data) values
  ('11111111-1111-1111-1111-111111111111', 'ana@test.local', '{"full_name": "Ana Anić", "avatar_url": "https://x/a.png"}'),
  ('22222222-2222-2222-2222-222222222222', 'boris@test.local', '{}');

select is((select display_name from public.profiles where id = '11111111-1111-1111-1111-111111111111'),
  'Ana', 'sign-up uses the first name only');
select is((select display_name from public.profiles where id = '22222222-2222-2222-2222-222222222222'),
  'User', 'sign-up without a name falls back to User');
select is((select balance from public.point_balances where user_id = '11111111-1111-1111-1111-111111111111'),
  0::bigint, 'sign-up creates a zero balance');

-- As Ana
set local role authenticated;
set local request.jwt.claims to '{"sub": "11111111-1111-1111-1111-111111111111", "role": "authenticated"}';

select throws_ok($$ select public.start_view(gen_random_uuid()) $$, 'P0001', 'terms_required',
  'nothing works before onboarding');
select throws_ok($$ select public.complete_onboarding('Ana', false, 1) $$, 'P0001', 'underage',
  'the 18+ statement is required');
select throws_ok($$ select public.complete_onboarding('A', true, 1) $$, 'P0001', 'invalid_name',
  'nickname needs 2-30 characters');
select lives_ok($$ select public.complete_onboarding('Ana', true, 1, 1990, 'female', 'Novi Sad') $$,
  'onboarding works');
select is((public.my_status() ->> 'terms_ok')::boolean, true, 'my_status reports accepted terms');

select throws_ok($$ update public.profiles set role = 'admin' where id = auth.uid() $$, '42501', null,
  'users cannot make themselves admin');
select throws_ok($$ insert into public.points_ledger (user_id, delta, reason) values (auth.uid(), 1000, 'rating') $$,
  '42501', null, 'users cannot write points directly');
select is_empty($$ select * from public.profile_details where user_id = '22222222-2222-2222-2222-222222222222' $$,
  'demographics of others are private');
select is_empty($$ select * from public.admin_settings $$, 'business settings are admin-only');

select lives_ok($$ select public.delete_my_account() $$, 'a user can delete their account');
reset role;
select is_empty($$ select * from public.profiles where id = '11111111-1111-1111-1111-111111111111' $$,
  'account deletion removes the profile');

select * from finish();
rollback;
