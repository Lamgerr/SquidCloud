-- Wallet links let a customer authorise an EVM wallet once and pay from it
-- again without reconnecting. The signature is stored as evidence of consent;
-- it holds no spending power, since every payment is still signed per transfer.
create table if not exists public.wallet_links (
  user_id uuid primary key references auth.users (id) on delete cascade,
  address text not null,
  chain_id integer not null,
  message text not null,
  signature text not null,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

alter table public.wallet_links enable row level security;

drop policy if exists "wallet links are readable by owner" on public.wallet_links;
create policy "wallet links are readable by owner"
  on public.wallet_links for select
  using (auth.uid() = user_id);

drop policy if exists "wallet links are writable by owner" on public.wallet_links;
create policy "wallet links are writable by owner"
  on public.wallet_links for insert
  with check (auth.uid() = user_id);

drop policy if exists "wallet links are updatable by owner" on public.wallet_links;
create policy "wallet links are updatable by owner"
  on public.wallet_links for update
  using (auth.uid() = user_id)
  with check (auth.uid() = user_id);

drop policy if exists "wallet links are removable by owner" on public.wallet_links;
create policy "wallet links are removable by owner"
  on public.wallet_links for delete
  using (auth.uid() = user_id);

-- The public schema has default grants revoked in this project, so hand the
-- authenticated role exactly what it needs and keep anon out entirely.
grant select, insert, update, delete on public.wallet_links to authenticated;
revoke all on public.wallet_links from anon;
