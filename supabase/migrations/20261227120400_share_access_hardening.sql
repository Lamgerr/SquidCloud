-- Share links are the only password gate left on the storage path. Make new
-- codes expensive to guess and make guessing itself rate-limited.
create table if not exists public.share_access_attempts (
  id bigserial primary key,
  share_id text not null,
  ip text not null,
  success boolean not null,
  attempted_at timestamptz not null default now()
);
create index if not exists share_attempts_share_ip on public.share_access_attempts (share_id, ip, attempted_at desc);
alter table public.share_access_attempts enable row level security;
alter table public.share_access_attempts force row level security;
revoke all on public.share_access_attempts from anon, authenticated;
grant all on public.share_access_attempts to service_role;

create or replace function public.share_attempt_allowed(p_share_id text, p_ip text, p_limit int default 10, p_window interval default '15 minutes')
returns boolean
language plpgsql
security definer
set search_path = public
as $$
declare v_failures int;
begin
  select count(*) into v_failures from share_access_attempts
   where share_id = p_share_id and ip = p_ip and success = false
     and attempted_at > now() - p_window;
  return v_failures < p_limit;
end $$;
revoke all on function public.share_attempt_allowed(text, text, int, interval) from anon, authenticated;
grant execute on function public.share_attempt_allowed(text, text, int, interval) to service_role;

-- Entropy floor for newly created or changed codes. Legacy rows stay readable:
-- validation only fires when the code is inserted or actually modified.
create or replace function public.enforce_share_code_strength()
returns trigger language plpgsql as $$
begin
  if new.access_code is null or length(new.access_code) = 0 then
    return new;
  end if;
  if tg_op = 'UPDATE' then
    if new.access_code is not distinct from old.access_code then
      return new;
    end if;
  end if;
  if length(new.access_code) < 10 then
    raise exception 'access code must be at least 10 characters';
  end if;
  if new.access_code ~ '^[0-9]+$' then
    raise exception 'access code cannot be digits only';
  end if;
  return new;
end $$;

drop trigger if exists shares_code_strength on public.shares;
create trigger shares_code_strength
before insert or update of access_code on public.shares
for each row execute function public.enforce_share_code_strength();
