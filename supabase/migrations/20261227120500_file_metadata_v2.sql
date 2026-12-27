-- Metadata integrity layer.
-- Problem: names/tags live in plaintext, so a DB-level attacker can rename
-- files or flip a "corrupted" flag and make users believe their ciphertext is
-- broken. Ciphertext cannot be forged (they lack the key), so the attack is
-- always on the metadata that surrounds it.
-- Fix: client-encrypted metadata blobs, plus a per-user hash chain over every
-- metadata write. Any edit that does not keep the chain consistent is visible
-- to the client, which then reports "cannot verify" instead of "compromised".
create table if not exists public.file_metadata_v2 (
  file_id uuid primary key references public.files(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  ct text not null,
  iv text not null,
  blind_name text,
  key_version int not null default 1,
  ordinal bigint not null,
  prev_hash text not null,
  entry_hash text not null,
  client_sig text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create index if not exists file_metadata_v2_user_ord on public.file_metadata_v2 (user_id, ordinal);
alter table public.file_metadata_v2 enable row level security;
alter table public.file_metadata_v2 force row level security;
revoke all on public.file_metadata_v2 from anon, authenticated;
grant select, insert, update on public.file_metadata_v2 to authenticated;
grant all on public.file_metadata_v2 to service_role;

drop policy if exists "metadata_v2 owner read" on public.file_metadata_v2;
create policy "metadata_v2 owner read" on public.file_metadata_v2
for select to authenticated using (user_id = auth.uid());
drop policy if exists "metadata_v2 owner write" on public.file_metadata_v2;
create policy "metadata_v2 owner write" on public.file_metadata_v2
for insert to authenticated with check (user_id = auth.uid());
drop policy if exists "metadata_v2 owner update" on public.file_metadata_v2;
create policy "metadata_v2 owner update" on public.file_metadata_v2
for update to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());

create table if not exists public.metadata_chain_heads (
  user_id uuid primary key references auth.users(id) on delete cascade,
  seq bigint not null default 0,
  head_hash text not null default '',
  anchored_at timestamptz,
  updated_at timestamptz not null default now()
);
alter table public.metadata_chain_heads enable row level security;
alter table public.metadata_chain_heads force row level security;
revoke all on public.metadata_chain_heads from anon, authenticated;
grant select on public.metadata_chain_heads to authenticated;
grant all on public.metadata_chain_heads to service_role;
drop policy if exists "chain head owner read" on public.metadata_chain_heads;
create policy "chain head owner read" on public.metadata_chain_heads
for select to authenticated using (user_id = auth.uid());
