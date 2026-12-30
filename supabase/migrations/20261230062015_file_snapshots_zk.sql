-- Client-side, vault-encrypted thumbnails ("previews") for files.
-- The server stores only AES-GCM ciphertext plus the non-secret salt/IV.
create table if not exists public.file_snapshots (
  id uuid primary key default gen_random_uuid(),
  file_id uuid not null references public.files(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  version integer not null default 1,
  ciphertext text not null,
  iv text not null,
  salt text not null,
  created_at timestamptz not null default now(),
  unique (file_id)
);

alter table public.file_snapshots enable row level security;

drop policy if exists "file_snapshots owner all" on public.file_snapshots;
create policy "file_snapshots owner all"
  on public.file_snapshots
  for all
  to authenticated
  using (user_id = auth.uid())
  with check (user_id = auth.uid());

revoke all on table public.file_snapshots from anon;
grant select, insert, update, delete on table public.file_snapshots to authenticated;
grant all on table public.file_snapshots to service_role;

create index if not exists file_snapshots_user_idx on public.file_snapshots(user_id);

comment on table public.file_snapshots is
  'Vault-encrypted file thumbnails. ciphertext is AES-GCM under the user vault key; server never sees pixels.';
