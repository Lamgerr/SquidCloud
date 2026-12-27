-- Closes the doors found by the full audit: one anon-executable definer
-- function, an upload policy that accepted any path in the files bucket, a
-- keyring table granted to the public role, and a realtime publication that
-- broadcast tables nothing subscribes to.

-- 1. kza_check_country_block shipped as two overloads, (text) and (text,text),
--    both SECURITY DEFINER and both callable by anon; the second also wrote to
--    kza_geo_events on every call, so anyone could drive writes with no session.
--    kza_geo_evaluate replaced both, so they go rather than get revoked: dead
--    code with anon execute is surface with no reason to exist.
drop function if exists public.kza_check_country_block(text, text);
drop function if exists public.kza_check_country_block(text);

-- 2. The files bucket accepted an upload to any path as long as the bucket
--    matched, so a signed-in user could write into another user's folder.
--    Every upload path in the app is "{user_id}/...", so bind it to the caller.
drop policy if exists "Allow authenticated users to upload files" on storage.objects;
create policy "Authenticated users upload only to their own folder" on storage.objects
for insert to authenticated
with check (
  bucket_id = 'files'
  and (storage.foldername(name))[1] = (select auth.uid())::text
);

-- 3. Keyring rows were scoped by qual but granted to the public role; anon can
--    never match, yet the grant should not exist in the first place.
drop policy if exists "Users can manage own encrypted keys" on public.encrypted_keys;
create policy encrypted_keys_owner_all on public.encrypted_keys
for all to authenticated
using (user_id = (select auth.uid()))
with check (user_id = (select auth.uid()));

-- 4. Realtime published 16 tables; the app subscribes to exactly one. Shipping
--    api_keys, encrypted_keys and security settings over a websocket nobody
--    reads is surface with no upside.
do $$
declare
  t text;
begin
  foreach t in array array[
    'repositories','api_keys','api_request_logs','video_processing_queue',
    'maintenance_schedules','extensions','encrypted_keys','system_settings',
    'user_security_settings','share_decrypt_logs','discount_codes','signals','profiles'
  ] loop
    if exists (
      select 1 from pg_publication_tables
       where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = t
    ) then
      execute format('alter publication supabase_realtime drop table public.%I', t);
    end if;
  end loop;
end $$;
