-- Applied via MCP 2026-12-26 (security audit C1 + H1 + C2 partial). Idempotent.
-- C1: permissive UPDATE policies on profiles OR together, so the older
-- unrestricted owner-update policy nullified the "restricted" one that pins
-- is_admin/is_premium. Replace with a single update policy pinning
-- privilege/billing columns to their current values, and pin INSERT too.
drop policy if exists "Users can update own profile" on public.profiles;
drop policy if exists "Users can update own profile (restricted)" on public.profiles;
create policy "Users can update own profile" on public.profiles
  for update to authenticated
  using (auth.uid() = id)
  with check (
    auth.uid() = id
    and is_admin = (select p.is_admin from public.profiles p where p.id = auth.uid())
    and is_premium = (select p.is_premium from public.profiles p where p.id = auth.uid())
    and tier = (select p.tier from public.profiles p where p.id = auth.uid())
    and subscription_starts_at is not distinct from (select p.subscription_starts_at from public.profiles p where p.id = auth.uid())
    and subscription_expires_at is not distinct from (select p.subscription_expires_at from public.profiles p where p.id = auth.uid())
    and storage_used = (select p.storage_used from public.profiles p where p.id = auth.uid())
  );
drop policy if exists "Users can insert own profile" on public.profiles;
create policy "Users can insert own profile" on public.profiles
  for insert to authenticated
  with check (
    auth.uid() = id
    and is_admin is not true
    and is_premium is not true
    and (tier is null or tier = 'free')
  );

-- H1: get_shared_file_info returned shared_encryption_key to any
-- authenticated caller knowing the share id, bypassing share passwords.
-- Recreate without the key column; execute only for service_role
-- (validate-share / share-access call it server-side).
drop function if exists public.get_shared_file_info(text);
create function public.get_shared_file_info(share_id_param text)
 returns table(file_id uuid, file_name text, file_type text, file_size bigint, file_created_at timestamp with time zone, file_updated_at timestamp with time zone, is_encrypted boolean, owner_id uuid, share_created_at timestamp with time zone, share_expires_at timestamp with time zone, share_download_limit integer, share_download_count integer, share_view_only boolean, share_require_email boolean, is_folder_share boolean, folder_id uuid, folder_name text, is_byok boolean)
 language plpgsql
 security definer
 set search_path to 'public'
as $function$
declare
  v_folder_id uuid;
  v_is_folder boolean;
begin
  select s.folder_id into v_folder_id from public.shares s where s.share_id = share_id_param;
  v_is_folder := v_folder_id is not null;
  if v_is_folder then
    return query
    select null::uuid, f.name, 'inode/directory'::text, 0::bigint, f.created_at, f.updated_at,
           false, f.user_id, s.created_at, s.expires_at, null::integer, null::integer,
           null::boolean, null::boolean, true, s.folder_id, f.name, false
    from public.shares s join public.folders f on s.folder_id = f.id
    where s.share_id = share_id_param and (s.expires_at is null or s.expires_at > now())
      and s.is_active is not false;
  else
    return query
    select f.id, f.name, f.type, f.size, f.created_at, f.updated_at, f.encrypted,
           f.user_id, s.created_at, s.expires_at, s.download_limit, s.download_count,
           s.view_only, s.require_email, false,
           null::uuid, null::text,
           (f.encryption_key in ('sha256:byok_encrypted','byok_encrypted'))
    from public.shares s join public.files f on s.file_id = f.id
    where s.share_id = share_id_param and (s.expires_at is null or s.expires_at > now())
      and s.is_active is not false;
  end if;
end;
$function$;
revoke all on function public.get_shared_file_info(text) from public, anon, authenticated;
grant execute on function public.get_shared_file_info(text) to service_role;

-- C2 (partial): revoke the Developer API key that was committed to the
-- Android workflow. Both hash forms are listed; zero rows may match if the
-- key was already removed, which is fine (idempotent).
update public.api_keys set is_active = false
where key_hash in (
  '6ca34b117eb1cc99785ef0301d0b0d1ab19258187d36a1e6b30397629d1a0ac3',
  'b223d765c8e0ad03e45a6e8915ea5d1d42f4467e7504441f3239e30440bac0d3'
);
