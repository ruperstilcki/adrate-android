-- Comments and moderation (SPEC §8). Play's UGC policy: terms, report, block, moderation, bans.

create table public.comments (
  id uuid primary key default gen_random_uuid(),
  ad_id uuid not null references public.ads (id) on delete cascade,
  user_id uuid not null references public.profiles (id) on delete cascade,
  parent_id uuid references public.comments (id) on delete cascade,
  rating_id uuid references public.ratings (id) on delete set null,
  -- Copied from the rating, so the comment shows the author's stars and like/dislike.
  stars smallint check (stars between 1 and 5),
  liked boolean,
  body text not null check (char_length(btrim(body)) between 1 and 1000),
  like_count int not null default 0 check (like_count >= 0),
  reply_count int not null default 0 check (reply_count >= 0),
  report_count int not null default 0 check (report_count >= 0),
  hidden_at timestamptz,
  created_at timestamptz not null default now()
);
create index comments_ad_idx on public.comments (ad_id, created_at desc);
create index comments_parent_idx on public.comments (parent_id);
create index comments_user_idx on public.comments (user_id, created_at desc);

create table public.comment_likes (
  comment_id uuid not null references public.comments (id) on delete cascade,
  user_id uuid not null references public.profiles (id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (comment_id, user_id)
);

create table public.comment_reports (
  id uuid primary key default gen_random_uuid(),
  comment_id uuid not null references public.comments (id) on delete cascade,
  reporter_id uuid not null references public.profiles (id) on delete cascade,
  reason text not null check (reason in ('spam', 'abuse', 'hate', 'sexual', 'other')),
  note text check (char_length(note) <= 300),
  created_at timestamptz not null default now(),
  resolved_at timestamptz,
  resolved_by uuid references public.profiles (id) on delete set null,
  unique (comment_id, reporter_id)
);
create index comment_reports_open_idx on public.comment_reports (comment_id) where resolved_at is null;

create table public.user_blocks (
  blocker_id uuid not null references public.profiles (id) on delete cascade,
  blocked_id uuid not null references public.profiles (id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (blocker_id, blocked_id),
  check (blocker_id <> blocked_id)
);

alter table public.comments enable row level security;
alter table public.comment_likes enable row level security;
alter table public.comment_reports enable row level security;
alter table public.user_blocks enable row level security;

-- Comments of an ad are visible only after the caller rated that ad (no bias, no spoilers);
-- hidden comments, blocked authors and banned authors are filtered out. The admin sees all.
create policy comments_read on public.comments
  for select to authenticated using (
    (select public.is_admin())
    or (
      hidden_at is null
      and (
        user_id = (select auth.uid())
        or exists (select 1 from public.ratings r where r.ad_id = comments.ad_id and r.user_id = (select auth.uid()))
      )
      and not exists (select 1 from public.user_blocks b
                       where b.blocker_id = (select auth.uid()) and b.blocked_id = comments.user_id)
      and not exists (select 1 from public.profiles p where p.id = comments.user_id and p.banned_at is not null)
    )
  );
create policy likes_read_own on public.comment_likes
  for select to authenticated using (user_id = (select auth.uid()));
create policy reports_read on public.comment_reports
  for select to authenticated using (reporter_id = (select auth.uid()) or (select public.is_admin()));
create policy blocks_read_own on public.user_blocks
  for select to authenticated using (blocker_id = (select auth.uid()));

revoke all on public.comments, public.comment_likes, public.comment_reports, public.user_blocks from anon, authenticated;
grant select on public.comments, public.comment_likes, public.comment_reports, public.user_blocks to authenticated;

-- ---------------------------------------------------------------------------------------------
-- Counters
-- ---------------------------------------------------------------------------------------------

create function private.comments_count_replies() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  if tg_op = 'INSERT' and new.parent_id is not null then
    update public.comments set reply_count = reply_count + 1 where id = new.parent_id;
  elsif tg_op = 'DELETE' and old.parent_id is not null then
    update public.comments set reply_count = greatest(reply_count - 1, 0) where id = old.parent_id;
  end if;
  return null;
end
$$;
create trigger comments_count_replies after insert or delete on public.comments
for each row execute function private.comments_count_replies();

create function private.comment_likes_count() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  if tg_op = 'INSERT' then
    update public.comments set like_count = like_count + 1 where id = new.comment_id;
  else
    update public.comments set like_count = greatest(like_count - 1, 0) where id = old.comment_id;
  end if;
  return null;
end
$$;
create trigger comment_likes_count after insert or delete on public.comment_likes
for each row execute function private.comment_likes_count();

-- Three open reports hide a comment until the admin reviews it.
create function private.comment_reports_count() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  update public.comments
     set report_count = report_count + 1,
         hidden_at = case when report_count + 1 >= 3 and hidden_at is null then now() else hidden_at end
   where id = new.comment_id;
  return null;
end
$$;
create trigger comment_reports_count after insert on public.comment_reports
for each row execute function private.comment_reports_count();

-- A comment the caller may interact with: visible to them under the same rules as comments_read.
create function private.visible_comment(p_comment_id uuid, p_uid uuid) returns public.comments
language plpgsql stable security definer set search_path = '' as $$
declare
  c public.comments;
begin
  select * into c from public.comments where id = p_comment_id;
  if not found or c.hidden_at is not null
     or not exists (select 1 from public.ratings r where r.ad_id = c.ad_id and r.user_id = p_uid)
     or exists (select 1 from public.user_blocks b where b.blocker_id = p_uid and b.blocked_id = c.user_id)
     or exists (select 1 from public.profiles p where p.id = c.user_id and p.banned_at is not null) then
    raise exception 'comment_not_found';
  end if;
  return c;
end
$$;

-- ---------------------------------------------------------------------------------------------
-- User RPCs
-- ---------------------------------------------------------------------------------------------

create function public.post_comment(p_ad_id uuid, p_body text, p_parent_id uuid default null) returns uuid
language plpgsql security definer set search_path = '' as $$
declare
  uid uuid := private.require_member();
  body text := btrim(coalesce(p_body, ''));
  recent int;
  c_id uuid;
  r public.ratings;
begin
  select * into r from public.ratings where user_id = uid and ad_id = p_ad_id;
  if not found then raise exception 'rate_first'; end if;
  if char_length(body) not between 1 and 1000 then raise exception 'invalid_body'; end if;
  if p_parent_id is not null and not exists (
      select 1 from public.comments
       where id = p_parent_id and ad_id = p_ad_id and parent_id is null and hidden_at is null) then
    raise exception 'invalid_parent';
  end if;
  select count(*) into recent from public.comments where user_id = uid and created_at > now() - interval '1 hour';
  if recent >= 20 then raise exception 'rate_limited'; end if;

  insert into public.comments (ad_id, user_id, parent_id, rating_id, stars, liked, body)
  values (p_ad_id, uid, p_parent_id,
          case when p_parent_id is null then r.id end,
          case when p_parent_id is null then r.stars end,
          case when p_parent_id is null then r.liked end,
          body)
  returning id into c_id;
  return c_id;
end
$$;

create function public.delete_my_comment(p_comment_id uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare
  uid uuid := auth.uid();
begin
  if uid is null then raise exception 'not_authenticated'; end if;
  delete from public.comments where id = p_comment_id and user_id = uid;
  if not found then raise exception 'comment_not_found'; end if;
end
$$;

create function public.set_comment_like(p_comment_id uuid, p_liked boolean) returns int
language plpgsql security definer set search_path = '' as $$
declare
  uid uuid := private.require_member();
  c public.comments := private.visible_comment(p_comment_id, uid);
  n int;
begin
  if p_liked then
    insert into public.comment_likes (comment_id, user_id) values (c.id, uid) on conflict do nothing;
  else
    delete from public.comment_likes where comment_id = c.id and user_id = uid;
  end if;
  select like_count into n from public.comments where id = c.id;
  return n;
end
$$;

create function public.report_comment(p_comment_id uuid, p_reason text, p_note text default null) returns void
language plpgsql security definer set search_path = '' as $$
declare
  uid uuid := private.require_member();
  c public.comments := private.visible_comment(p_comment_id, uid);
begin
  if c.user_id = uid then raise exception 'invalid_input'; end if;
  if p_reason is null or p_reason not in ('spam', 'abuse', 'hate', 'sexual', 'other') then
    raise exception 'invalid_input';
  end if;
  insert into public.comment_reports (comment_id, reporter_id, reason, note)
  values (c.id, uid, p_reason, nullif(left(btrim(coalesce(p_note, '')), 300), ''))
  on conflict (comment_id, reporter_id) do nothing;
end
$$;

create function public.set_user_blocked(p_user_id uuid, p_blocked boolean) returns void
language plpgsql security definer set search_path = '' as $$
declare
  uid uuid := auth.uid();
begin
  if uid is null then raise exception 'not_authenticated'; end if;
  if p_user_id is null or p_user_id = uid then raise exception 'invalid_input'; end if;
  if p_blocked then
    if not exists (select 1 from public.profiles where id = p_user_id) then raise exception 'invalid_input'; end if;
    insert into public.user_blocks (blocker_id, blocked_id) values (uid, p_user_id) on conflict do nothing;
  else
    delete from public.user_blocks where blocker_id = uid and blocked_id = p_user_id;
  end if;
end
$$;

-- RLS decides what is returned (security invoker).
create function public.get_comments(p_ad_id uuid, p_limit int default 300)
returns table (
  id uuid, parent_id uuid, user_id uuid, display_name text, avatar_url text, stars smallint, liked boolean,
  body text, like_count int, reply_count int, liked_by_me boolean, is_mine boolean, created_at timestamptz)
language sql stable security invoker set search_path = '' as $$
  select c.id, c.parent_id, c.user_id, p.display_name, p.avatar_url, c.stars, c.liked, c.body,
         c.like_count, c.reply_count,
         exists (select 1 from public.comment_likes l where l.comment_id = c.id and l.user_id = (select auth.uid())),
         c.user_id = (select auth.uid()),
         c.created_at
    from public.comments c
    join public.profiles p on p.id = c.user_id
   where c.ad_id = p_ad_id
   order by c.created_at desc
   limit least(greatest(coalesce(p_limit, 300), 1), 1000)
$$;

create function public.get_blocked_users()
returns table (user_id uuid, display_name text, avatar_url text, created_at timestamptz)
language sql stable security invoker set search_path = '' as $$
  select b.blocked_id, p.display_name, p.avatar_url, b.created_at
    from public.user_blocks b
    join public.profiles p on p.id = b.blocked_id
   where b.blocker_id = (select auth.uid())
   order by b.created_at desc
$$;

-- ---------------------------------------------------------------------------------------------
-- Admin RPCs
-- ---------------------------------------------------------------------------------------------

-- Comments with open reports, most reported first.
create function public.admin_list_reports() returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare
  result jsonb;
begin
  perform private.require_admin();
  select coalesce(jsonb_agg(row_to_json(x) order by x.open_reports desc, x.last_reported_at desc), '[]'::jsonb)
    into result
    from (
      select c.id as comment_id, c.ad_id, a.title as ad_title, c.body, c.user_id as author_id,
             p.display_name as author_name, p.banned_at is not null as author_banned,
             c.hidden_at is not null as hidden, count(r.id)::int as open_reports,
             array_agg(distinct r.reason) as reasons, max(r.created_at) as last_reported_at
        from public.comment_reports r
        join public.comments c on c.id = r.comment_id
        join public.profiles p on p.id = c.user_id
        join public.ads a on a.id = c.ad_id
       where r.resolved_at is null
       group by c.id, a.title, p.display_name, p.banned_at
    ) x;
  return result;
end
$$;

create function public.admin_set_comment_hidden(p_comment_id uuid, p_hidden boolean) returns void
language plpgsql security definer set search_path = '' as $$
begin
  perform private.require_admin();
  update public.comments
     set hidden_at = case when p_hidden then coalesce(hidden_at, now()) end
   where id = p_comment_id;
  if not found then raise exception 'comment_not_found'; end if;
end
$$;

create function public.admin_resolve_reports(p_comment_id uuid) returns void
language plpgsql security definer set search_path = '' as $$
declare
  admin_id uuid := private.require_admin();
begin
  update public.comment_reports set resolved_at = now(), resolved_by = admin_id
   where comment_id = p_comment_id and resolved_at is null;
end
$$;

create function public.admin_set_banned(p_user_id uuid, p_banned boolean) returns void
language plpgsql security definer set search_path = '' as $$
declare
  admin_id uuid := private.require_admin();
begin
  if p_user_id = admin_id then raise exception 'invalid_input'; end if;
  update public.profiles set banned_at = case when p_banned then coalesce(banned_at, now()) end
   where id = p_user_id;
  if not found then raise exception 'invalid_input'; end if;
end
$$;

create function public.admin_adjust_points(p_user_id uuid, p_delta int, p_note text) returns bigint
language plpgsql security definer set search_path = '' as $$
begin
  perform private.require_admin();
  if p_delta is null or p_delta = 0 then raise exception 'invalid_input'; end if;
  perform 1 from public.point_balances where user_id = p_user_id for update;
  -- ref_id is random: unique(reason, ref_id) must not block several manual adjustments.
  return private.post_ledger(p_user_id, p_delta, 'admin_adjust', gen_random_uuid(), left(p_note, 200));
end
$$;

revoke execute on all functions in schema public from public, anon;
revoke all on all functions in schema private from public, anon, authenticated;
grant execute on function public.post_comment(uuid, text, uuid), public.delete_my_comment(uuid),
  public.set_comment_like(uuid, boolean), public.report_comment(uuid, text, text),
  public.set_user_blocked(uuid, boolean), public.get_comments(uuid, int), public.get_blocked_users(),
  public.admin_list_reports(), public.admin_set_comment_hidden(uuid, boolean), public.admin_resolve_reports(uuid),
  public.admin_set_banned(uuid, boolean), public.admin_adjust_points(uuid, int, text) to authenticated;
