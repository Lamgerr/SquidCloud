-- Squid-sites bucket: every write path must prove the caller owns the slug.
-- Objects live at {slug}/{path}; site_publications.site_slug is globally unique,
-- so the owner lookup is exact. Idempotent: safe to re-run.
drop policy if exists "Users can delete their published files" on storage.objects;
drop policy if exists "Users can publish files to squid-sites" on storage.objects;
drop policy if exists "Owners read own site files" on storage.objects;
drop policy if exists "Owners publish to own site" on storage.objects;
drop policy if exists "Owners update own site files" on storage.objects;
drop policy if exists "Owners delete own published files" on storage.objects;

create policy "Owners read own site files" on storage.objects
for select to authenticated
using (
  bucket_id = 'squid-sites' and exists (
    select 1 from public.site_publications s
    where s.site_slug = split_part(name, '/', 1) and s.owner_id = auth.uid()
  )
);

create policy "Owners publish to own site" on storage.objects
for insert to authenticated
with check (
  bucket_id = 'squid-sites' and exists (
    select 1 from public.site_publications s
    where s.site_slug = split_part(name, '/', 1) and s.owner_id = auth.uid()
  )
);

create policy "Owners update own site files" on storage.objects
for update to authenticated
using (
  bucket_id = 'squid-sites' and exists (
    select 1 from public.site_publications s
    where s.site_slug = split_part(name, '/', 1) and s.owner_id = auth.uid()
  )
)
with check (
  bucket_id = 'squid-sites' and exists (
    select 1 from public.site_publications s
    where s.site_slug = split_part(name, '/', 1) and s.owner_id = auth.uid()
  )
);

create policy "Owners delete own published files" on storage.objects
for delete to authenticated
using (
  bucket_id = 'squid-sites' and exists (
    select 1 from public.site_publications s
    where s.site_slug = split_part(name, '/', 1) and s.owner_id = auth.uid()
  )
);
