-- API docs: world-readable, nobody-writable except the service role.
-- Public bucket reads cannot be rate-limited at the edge, so the bucket goes
-- private and the docs are served by the serve-doc function (per-IP cap).
update storage.buckets set public = false where id = 'apidoc';

drop policy if exists "Public can upload API docs" on storage.objects;
drop policy if exists "Public can delete API docs" on storage.objects;
drop policy if exists "Public can read API docs" on storage.objects;
drop policy if exists "apidoc service role only" on storage.objects;

create policy "apidoc service role only" on storage.objects
for all to service_role
using (bucket_id = 'apidoc')
with check (bucket_id = 'apidoc');

create table if not exists public.doc_fetch_log (
  id bigserial primary key,
  ip text not null,
  object_path text not null,
  fetched_at timestamptz not null default now()
);
create index if not exists doc_fetch_log_ip_time on public.doc_fetch_log (ip, fetched_at desc);
alter table public.doc_fetch_log enable row level security;
alter table public.doc_fetch_log force row level security;
revoke all on public.doc_fetch_log from anon, authenticated;
grant all on public.doc_fetch_log to service_role;

create or replace function public.doc_fetch_allowed(p_ip text, p_limit int default 60, p_window interval default '1 minute')
returns boolean
language plpgsql
security definer
set search_path = public
as $$
declare v_count int;
begin
  select count(*) into v_count from doc_fetch_log
   where ip = p_ip and fetched_at > now() - p_window;
  return v_count < p_limit;
end $$;
revoke all on function public.doc_fetch_allowed(text, int, interval) from anon, authenticated;
grant execute on function public.doc_fetch_allowed(text, int, interval) to service_role;
