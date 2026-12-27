-- Sealed metadata index: the server stores an opaque, append-only chain of
-- encrypted index segments and never a filename, folder, MIME type or size.
-- See docs/design/sealed-metadata-index.md.

create table if not exists public.meta_segments (
  user_id uuid not null references auth.users(id) on delete cascade,
  epoch bigint not null check (epoch > 0),
  root text not null check (length(root) = 64),
  prev_root text,
  iv text not null,
  payload bytea not null check (octet_length(payload) between 1 and 1048576),
  created_at timestamptz not null default now(),
  primary key (user_id, epoch),
  unique (user_id, root)
);

create table if not exists public.meta_heads (
  user_id uuid primary key references auth.users(id) on delete cascade,
  epoch bigint not null default 0,
  root text,
  updated_at timestamptz not null default now()
);

alter table public.meta_segments enable row level security;
alter table public.meta_segments force row level security;
alter table public.meta_heads enable row level security;
alter table public.meta_heads force row level security;

-- Read your own chain, append to your own chain. No update, no delete: history
-- is not editable, and that is the point.
drop policy if exists meta_segments_owner_select on public.meta_segments;
create policy meta_segments_owner_select on public.meta_segments
for select to authenticated using (user_id = auth.uid());

drop policy if exists meta_segments_owner_insert on public.meta_segments;
create policy meta_segments_owner_insert on public.meta_segments
for insert to authenticated with check (user_id = auth.uid());

drop policy if exists meta_heads_owner_select on public.meta_heads;
create policy meta_heads_owner_select on public.meta_heads
for select to authenticated using (user_id = auth.uid());

revoke all on public.meta_segments from anon, authenticated;
revoke all on public.meta_heads from anon, authenticated;
grant select, insert on public.meta_segments to authenticated;
grant select on public.meta_heads to authenticated;
grant all on public.meta_segments, public.meta_heads to service_role;

-- Linearity is enforced server-side. The server cannot read the chain, but it
-- can refuse to let it fork: an append must extend the current head exactly.
create or replace function public.meta_segment_guard()
returns trigger
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
  v_epoch bigint;
  v_root text;
begin
  insert into meta_heads (user_id, epoch, root)
  values (new.user_id, 0, null)
  on conflict (user_id) do nothing;

  select epoch, root into v_epoch, v_root
    from meta_heads where user_id = new.user_id for update;

  if v_epoch = 0 and new.epoch <> 1 then
    raise exception 'meta chain must start at epoch 1, got %', new.epoch
      using errcode = 'check_violation';
  end if;
  if new.epoch <> v_epoch + 1 then
    raise exception 'meta epoch % does not follow head %', new.epoch, v_epoch
      using errcode = 'check_violation';
  end if;
  if new.prev_root is distinct from v_root then
    raise exception 'meta prev_root does not match head'
      using errcode = 'check_violation';
  end if;

  update meta_heads
     set epoch = new.epoch, root = new.root, updated_at = now()
   where user_id = new.user_id;

  return new;
end $$;

revoke all on function public.meta_segment_guard() from public, anon, authenticated;

drop trigger if exists meta_segment_guard on public.meta_segments;
create trigger meta_segment_guard
before insert on public.meta_segments
for each row execute function public.meta_segment_guard();
