-- Ads the admin uploads, and their media in Storage (SPEC §5, §11).

create table public.ads (
  id uuid primary key default gen_random_uuid(),
  title text not null check (char_length(btrim(title)) between 1 and 100),
  brand text not null check (char_length(btrim(brand)) between 1 and 60),
  description text check (char_length(description) <= 1000),
  category text not null default 'other' check (category in (
    'food', 'drinks', 'tech', 'fashion', 'beauty', 'auto', 'finance', 'telecom', 'retail', 'travel',
    'entertainment', 'other')),
  video_path text not null check (char_length(video_path) <= 200),
  thumbnail_path text not null check (char_length(thumbnail_path) <= 200),
  duration_ms int not null check (duration_ms between 3000 and 180000),
  width int check (width > 0),
  height int check (height > 0),
  points_reward int not null default 10 check (points_reward between 0 and 1000),
  -- Advertiser budget (later): stop awarding points after this many rewarded ratings.
  max_rewarded_ratings int check (max_rewarded_ratings > 0),
  is_active boolean not null default false,
  created_by uuid default auth.uid() references public.profiles (id) on delete set null,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create index ads_active_idx on public.ads (created_at desc) where is_active;

create trigger ads_touch before update on public.ads
for each row execute function private.touch_updated_at();

alter table public.ads enable row level security;

-- Users see active ads only; unreleased ones are visible to the admin alone.
create policy ads_read on public.ads
  for select to authenticated using (is_active or (select public.is_admin()));
create policy ads_admin_insert on public.ads
  for insert to authenticated with check ((select public.is_admin()));
create policy ads_admin_update on public.ads
  for update to authenticated using ((select public.is_admin())) with check ((select public.is_admin()));
-- No delete: ratings point at ads, so an ad is deactivated instead.

revoke all on public.ads from anon, authenticated;
grant select on public.ads to authenticated;
grant insert (id, title, brand, description, category, video_path, thumbnail_path, duration_ms, width, height,
  points_reward, max_rewarded_ratings, is_active, created_by) on public.ads to authenticated;
grant update (title, brand, description, category, points_reward, max_rewarded_ratings, is_active)
  on public.ads to authenticated;

-- Storage: public buckets (a public URL needs no policy, and lets the player cache by path).
-- Paths are <adId>/video.mp4 and <adId>/thumb.jpg. Only the admin can list, write or delete.
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values
  ('ad-videos', 'ad-videos', true, 52428800, array['video/mp4']),
  ('ad-thumbnails', 'ad-thumbnails', true, 2097152, array['image/jpeg', 'image/webp'])
on conflict (id) do nothing;

create policy "ad media: admin select" on storage.objects
  for select to authenticated
  using (bucket_id in ('ad-videos', 'ad-thumbnails') and (select public.is_admin()));
create policy "ad media: admin insert" on storage.objects
  for insert to authenticated
  with check (bucket_id in ('ad-videos', 'ad-thumbnails') and (select public.is_admin()));
create policy "ad media: admin update" on storage.objects
  for update to authenticated
  using (bucket_id in ('ad-videos', 'ad-thumbnails') and (select public.is_admin()));
create policy "ad media: admin delete" on storage.objects
  for delete to authenticated
  using (bucket_id in ('ad-videos', 'ad-thumbnails') and (select public.is_admin()));
