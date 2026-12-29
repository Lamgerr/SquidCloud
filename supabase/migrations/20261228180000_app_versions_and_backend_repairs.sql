-- App release metadata used by get-app-updates / add-app-update.
-- The functions run with the service role, so RLS with no policies keeps the
-- table private while still allowing the edge functions to read and write it.
create table if not exists public.app_versions (
  id uuid primary key default gen_random_uuid(),
  version text not null,
  platform text not null check (platform in ('android', 'ios', 'web')),
  changelog text not null default '',
  download_url text not null,
  size bigint not null default 0,
  is_mandatory boolean not null default false,
  released_by uuid references auth.users(id) on delete set null,
  created_at timestamptz not null default now(),
  unique (platform, version)
);

alter table public.app_versions enable row level security;
revoke all on public.app_versions from anon, authenticated;
grant all on public.app_versions to service_role;

create index if not exists app_versions_platform_created_idx
  on public.app_versions (platform, created_at desc);

-- The live database lost a few maintenance functions that pg_cron still calls.
-- Keep the jobs working against the tables that actually exist today.
create or replace function public.kza_cleanup_hardening_data()
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
  delete from public.kza_geo_events where occurred_at < now() - interval '7 days';
  update public.kza_cip_versions
    set deprecated_at = now()
    where is_current = false
      and deprecated_at is null
      and released_at < now() - interval '90 days';
end;
$$;

revoke all on function public.kza_cleanup_hardening_data() from public, anon, authenticated;
grant execute on function public.kza_cleanup_hardening_data() to service_role;

create or replace function public.kza_heartbeat_check()
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_active_functions int;
  v_expired_sessions int;
  v_keyring_ok boolean;
begin
  select count(*) into v_active_functions from public.kza_prel_registry where is_active = true;
  select count(*) into v_expired_sessions from public.kza_prel_sessions
    where consumed_at is null and expires_at < now();

  select exists (
    select 1 from public.security_keyring
    where name in ('kza_prel_hmac_v2', 'kza_veil_master', 'kza_prel_f2fa_master')
    having count(*) = 3
  ) into v_keyring_ok;

  delete from public.kza_prel_sessions
    where expires_at < now() and consumed_at is not null;
  delete from public.kza_geo_events where occurred_at < now() - interval '7 days';

  insert into public.kza_health_checks (check_name, status, details) values
    ('registry', case when v_active_functions > 0 then 'PASS' else 'FAIL' end,
      jsonb_build_object('active_functions', v_active_functions)),
    ('session_pressure', case when v_expired_sessions > 1000 then 'WARN' else 'PASS' end,
      jsonb_build_object('expired_unconsumed', v_expired_sessions)),
    ('keyring', case when v_keyring_ok then 'PASS' else 'FAIL' end,
      jsonb_build_object('keys', 'kza_prel_hmac_v2,kza_veil_master,kza_prel_f2fa_master'));

  return jsonb_build_object(
    'ok', v_active_functions > 0 and v_keyring_ok,
    'active_functions', v_active_functions,
    'expired_unconsumed_sessions', v_expired_sessions,
    'keyring_ok', v_keyring_ok
  );
end;
$$;

revoke all on function public.kza_heartbeat_check() from public, anon, authenticated;
grant execute on function public.kza_heartbeat_check() to service_role;

-- Linter: duplicate index on share_audit_logs.share_id.
drop index if exists public.idx_share_audit_share_id;

-- Linter: trigger helper must never be callable by anon.
do $$
begin
  if to_regprocedure('public.prevent_device_secret_change()') is not null then
    execute 'revoke execute on function public.prevent_device_secret_change() from anon, public';
  end if;
end $$;
