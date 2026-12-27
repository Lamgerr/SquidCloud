-- Avatars were writable by any signed-in user: the policies checked only
-- auth.role(), never the path, so one user could overwrite or delete another
-- user's photo. Owner check is path-based, matching the client upload to
-- {user_id} (and tolerating {user_id}/<file>).
drop policy if exists "Users can upload avatars" on storage.objects;
drop policy if exists "Users can update own avatars" on storage.objects;
drop policy if exists "Users can delete own avatars" on storage.objects;

create policy "Users can upload avatars" on storage.objects
for insert to authenticated
with check (bucket_id = 'avatars' and split_part(name, '/', 1) = auth.uid()::text);

create policy "Users can update own avatars" on storage.objects
for update to authenticated
using (bucket_id = 'avatars' and split_part(name, '/', 1) = auth.uid()::text)
with check (bucket_id = 'avatars' and split_part(name, '/', 1) = auth.uid()::text);

create policy "Users can delete own avatars" on storage.objects
for delete to authenticated
using (bucket_id = 'avatars' and split_part(name, '/', 1) = auth.uid()::text);

-- Extension manifests already checked the owner path but were granted to the
-- public role; narrow the role to match the check.
drop policy if exists "Users can upload their extension manifests" on storage.objects;
drop policy if exists "Users can update their extension manifests" on storage.objects;
drop policy if exists "Users can delete their extension manifests" on storage.objects;

create policy "Users can upload their extension manifests" on storage.objects
for insert to authenticated
with check (bucket_id = 'extension-manifests' and (auth.uid())::text = (storage.foldername(name))[1]);

create policy "Users can update their extension manifests" on storage.objects
for update to authenticated
using (bucket_id = 'extension-manifests' and (auth.uid())::text = (storage.foldername(name))[1])
with check (bucket_id = 'extension-manifests' and (auth.uid())::text = (storage.foldername(name))[1]);

create policy "Users can delete their extension manifests" on storage.objects
for delete to authenticated
using (bucket_id = 'extension-manifests' and (auth.uid())::text = (storage.foldername(name))[1]);

-- Anonymous upload into a private bucket, no owner check, no code path in the
-- app. Withdraw it.
drop policy if exists "anon upload go-mod" on storage.objects;

-- pgcrypto lives in the extensions schema on Supabase; the unqualified digest()
-- call failed at first use.
create or replace function public.kza_email_norm_hash(p_email text)
returns text
language sql
immutable
as $$
  select encode(extensions.digest(
    case
      when lower(split_part(p_email, '@', 2)) in ('gmail.com','googlemail.com')
        then replace(split_part(split_part(lower(p_email), '@', 1), '+', 1), '.', '') || '@gmail.com'
      else lower(split_part(p_email, '@', 1)) || '@' || lower(split_part(p_email, '@', 2))
    end, 'sha256'), 'hex')
$$;
revoke all on function public.kza_email_norm_hash(text) from public, anon, authenticated;
