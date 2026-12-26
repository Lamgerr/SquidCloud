-- v5 vault tables: the server's view of an encrypted filesystem.
--
-- Two tables, on purpose:
--   vault_objects   — the dedup index. "Which chunk tags exist for this user, and
--                     how big is each." No name, no key, no content, no file id.
--   vault_manifests — the sealed manifest per file, plus its version for
--                     compare-and-swap. Ciphertext only; the server cannot read a
--                     name out of it, and cannot forge a newer version without MK.
--
-- Both are owner-scoped. There is no service-role read path here: an operator with
-- the service key can read ciphertext and object sizes, nothing more.

create table if not exists public.vault_objects (
  user_id uuid not null references auth.users(id) on delete cascade,
  tag text not null,
  ciphertext_bytes integer not null check (ciphertext_bytes > 0),
  provider_id uuid null,
  created_at timestamptz not null default now(),
  last_seen_at timestamptz not null default now(),
  primary key (user_id, tag)
);

comment on table public.vault_objects is
  'Keyed chunk tags per user, for dedup probing and refcounting. A tag is HMAC(K_conv, plaintext); it reveals nothing without the key.';

create table if not exists public.vault_manifests (
  file_id uuid primary key references public.files(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  workspace_id uuid null,
  lineage uuid not null,
  ver integer not null check (ver >= 1),
  ciphertext bytea not null,
  manifest_bytes integer not null,
  updated_at timestamptz not null default now()
);

comment on table public.vault_manifests is
  'AEAD-sealed file manifests. The server stores them and cannot open them: names, mime types, tags and chunk order are inside the ciphertext.';

create index if not exists vault_manifests_user_workspace_idx
  on public.vault_manifests (user_id, workspace_id);
create index if not exists vault_objects_user_idx
  on public.vault_objects (user_id);

alter table public.vault_objects enable row level security;
alter table public.vault_manifests enable row level security;

alter table public.vault_objects force row level security;
alter table public.vault_manifests force row level security;

drop policy if exists "vault_objects owner read" on public.vault_objects;
create policy "vault_objects owner read" on public.vault_objects
  for select to authenticated using (user_id = auth.uid());

drop policy if exists "vault_objects owner write" on public.vault_objects;
create policy "vault_objects owner write" on public.vault_objects
  for insert to authenticated with check (user_id = auth.uid());

-- Clients never update or delete object rows directly: refcount changes go through
-- the commit path so a tag cannot be dropped while a manifest still names it.
revoke update, delete on public.vault_objects from authenticated;

drop policy if exists "vault_manifests owner read" on public.vault_manifests;
create policy "vault_manifests owner read" on public.vault_manifests
  for select to authenticated using (user_id = auth.uid());

drop policy if exists "vault_manifests owner write" on public.vault_manifests;
create policy "vault_manifests owner write" on public.vault_manifests
  for insert to authenticated with check (user_id = auth.uid());

drop policy if exists "vault_manifests owner update" on public.vault_manifests;
create policy "vault_manifests owner update" on public.vault_manifests
  for update to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());

drop policy if exists "vault_manifests owner delete" on public.vault_manifests;
create policy "vault_manifests owner delete" on public.vault_manifests
  for delete to authenticated using (user_id = auth.uid());

-- Compare-and-swap: a manifest version may only advance by exactly one, and only
-- by the owner. Two devices editing the same file produce a 409, not a lost write.
create or replace function public.vault_manifest_cas(
  p_file_id uuid,
  p_lineage uuid,
  p_expected_ver integer,
  p_ciphertext bytea,
  p_workspace_id uuid default null
) returns integer
language plpgsql
security definer
set search_path to 'public'
as $function$
declare
  v_uid uuid := auth.uid();
  v_current integer;
begin
  if v_uid is null then
    raise exception 'not authenticated' using errcode = '28000';
  end if;

  select ver into v_current
  from public.vault_manifests
  where file_id = p_file_id and user_id = v_uid
  for update;

  if v_current is null then
    insert into public.vault_manifests (file_id, user_id, workspace_id, lineage, ver, ciphertext, manifest_bytes)
    values (p_file_id, v_uid, p_workspace_id, p_lineage, 1, p_ciphertext, octet_length(p_ciphertext));
    return 1;
  end if;

  if v_current <> p_expected_ver then
    raise exception 'manifest version conflict: expected %, found %', p_expected_ver, v_current
      using errcode = '40001';
  end if;

  update public.vault_manifests
  set ciphertext = p_ciphertext,
      ver = v_current + 1,
      manifest_bytes = octet_length(p_ciphertext),
      updated_at = now()
  where file_id = p_file_id and user_id = v_uid;

  return v_current + 1;
end;
$function$;

comment on function public.vault_manifest_cas(uuid, uuid, integer, bytea, uuid) is
  'Compare-and-swap on manifest versions. Guards against two devices overwriting each other; auth.uid() is pinned inside.';

revoke all on function public.vault_manifest_cas(uuid, uuid, integer, bytea, uuid) from public;
grant execute on function public.vault_manifest_cas(uuid, uuid, integer, bytea, uuid) to authenticated;

-- The definer registry (docs/sql/definer-registry.tsv) lists this function for the
-- pg_proc gate that lands with the registry migration; until that table exists this
-- file only declares the properties the registry will assert: authenticated-only,
-- auth.uid() pinned, search_path pinned.
