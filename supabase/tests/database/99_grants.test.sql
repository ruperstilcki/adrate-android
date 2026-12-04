-- Grants: anon can do nothing; private helpers are unreachable from the API.
begin;
create extension if not exists pgtap with schema extensions;
select plan(5);

select is_empty($$
  select p.proname from pg_proc p join pg_namespace n on n.oid = p.pronamespace
   where n.nspname = 'public' and has_function_privilege('anon', p.oid, 'execute')
$$, 'no public function is executable by anon');

select is_empty($$
  select c.relname from pg_class c join pg_namespace n on n.oid = c.relnamespace
   where n.nspname = 'public' and c.relkind = 'r'
     and (has_table_privilege('anon', c.oid, 'select') or has_table_privilege('anon', c.oid, 'insert'))
$$, 'anon cannot read or write any table');

select is_empty($$
  select c.relname from pg_class c join pg_namespace n on n.oid = c.relnamespace
   where n.nspname = 'public' and c.relkind = 'r' and not c.relrowsecurity
$$, 'every table has RLS enabled');

select ok(not has_function_privilege('authenticated', 'private.post_ledger(uuid, int, text, uuid, text)', 'execute'),
  'users cannot call post_ledger');

select is_empty($$
  select p.proname from pg_proc p join pg_namespace n on n.oid = p.pronamespace
   where n.nspname = 'public' and p.prosecdef
     and not exists (select 1 from unnest(p.proconfig) c where c like 'search_path=%')
$$, 'every security definer function pins search_path');

select * from finish();
rollback;
