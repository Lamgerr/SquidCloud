-- Fix two confirmed production findings:
--   1. direct /auth/v1/signup bypassed kza-signup-guard
--   2. authenticated callers could pass another user's id to user-scoped RPCs
--
-- Signup is now gated at the auth.users insert itself. GoTrue still creates the
-- user, but only if kza-signup-guard recorded an allowed decision for the same
-- normalized email in the last 15 minutes. OAuth/phone identities are left
-- alone; the bypass was the email signup endpoint.

create index if not exists kza_signup_decisions_email_allow_idx
  on public.kza_signup_decisions (email_hash, created_at desc)
  where allow = true;

create or replace function public.kza_enforce_signup_decision()
returns trigger
language plpgsql
security definer
set search_path = public, auth, extensions, pg_temp
as $$
declare
  v_email_hash text;
  v_provider text;
  v_domain text;
begin
  -- SQL/admin maintenance may insert auth users directly. GoTrue uses
  -- supabase_auth_admin, so this does not open the public signup endpoint.
  if session_user in ('postgres', 'supabase_admin') then
    return new;
  end if;

  if coalesce(new.is_anonymous, false) then
    raise exception 'Anonymous signup is disabled' using errcode = '42501';
  end if;

  v_provider := coalesce(nullif(new.raw_app_meta_data->>'provider', ''), 'email');
  if v_provider <> 'email' then
    return new;
  end if;

  if new.email is null or btrim(new.email) = '' then
    raise exception 'Email is required for signup' using errcode = '23514';
  end if;

  v_email_hash := public.kza_email_norm_hash(new.email);
  if v_email_hash is null then
    raise exception 'Signup could not be verified' using errcode = '42501';
  end if;

  -- Defense in depth: even a leaked/replayed decision cannot register a
  -- disposable domain.
  v_domain := lower(split_part(new.email, '@', 2));
  if exists (
    select 1
    from public.kza_blocked_email_domains d
    where lower(v_domain) = d.domain
       or lower(v_domain) like '%.' || d.domain
  ) then
    raise exception 'Signup from this email domain is not allowed' using errcode = '42501';
  end if;

  if not exists (
    select 1
    from public.kza_signup_decisions d
    where d.email_hash = v_email_hash
      and d.allow = true
      and d.created_at > now() - interval '15 minutes'
  ) then
    raise exception 'Signup could not be verified. Please try again.' using errcode = '42501';
  end if;

  return new;
end;
$$;

revoke all on function public.kza_enforce_signup_decision() from public, anon, authenticated;
do $$
begin
  if exists (select 1 from pg_roles where rolname = 'supabase_auth_admin') then
    grant execute on function public.kza_enforce_signup_decision() to supabase_auth_admin;
  end if;
end $$;

drop trigger if exists kza_enforce_signup_decision on auth.users;
create trigger kza_enforce_signup_decision
  before insert on auth.users
  for each row execute function public.kza_enforce_signup_decision();

-- Public site metadata no longer needs a Data API grant. serve-site and
-- sites-api both use the service role; public visitors only need the rendered
-- site, not owner/resource UUIDs.
drop policy if exists "Anyone can view public sites" on public.site_publications;
drop policy if exists "Users can create own publications" on public.site_publications;
drop policy if exists "Users can delete own publications" on public.site_publications;
drop policy if exists "Users can update own publications" on public.site_publications;
drop policy if exists "Users can view own publications" on public.site_publications;
revoke all on public.site_publications from anon, authenticated;
grant all on public.site_publications to service_role;

-- User-scoped RPCs. service_role (auth.uid() IS NULL) may still act for any
-- user because edge jobs need that; an authenticated JWT may only act for
-- itself. This closes the cross-tenant workspace/vault/notification reads and
-- the credit/notification writes that were reachable with an ordinary JWT.

create or replace function public.get_or_create_default_workspace(p_user_id uuid)
returns uuid
language plpgsql
security definer
set search_path to 'public'
as $function$
declare
  v_workspace_id uuid;
  v_workspace_name text;
begin
  if auth.uid() is not null and p_user_id is distinct from auth.uid() then
    raise exception 'Not authorized to access another user''s workspace' using errcode = '42501';
  end if;

  select w.id
  into v_workspace_id
  from public.workspaces w
  where w.user_id = p_user_id
    and w.is_default = true
  order by w.created_at asc
  limit 1;

  if v_workspace_id is not null then
    return v_workspace_id;
  end if;

  select coalesce(
    nullif(trim(p.username), ''),
    nullif(trim(p.display_name), ''),
    nullif(trim(p.full_name), ''),
    nullif(trim(split_part(u.email, '@', 1)), ''),
    'My Workspace'
  )
  into v_workspace_name
  from auth.users u
  left join public.profiles p on p.id = u.id
  where u.id = p_user_id;

  v_workspace_name := left(v_workspace_name, 80);

  insert into public.workspaces (user_id, name, is_default)
  values (p_user_id, v_workspace_name, true)
  on conflict (user_id, name)
  do update
    set is_default = true,
        updated_at = now()
  returning id into v_workspace_id;

  return v_workspace_id;
end;
$function$;

create or replace function public.get_workspace_role(p_workspace_id uuid, p_user_id uuid)
returns workspace_role
language plpgsql
stable
security definer
set search_path to 'public'
as $function$
begin
  if auth.uid() is not null and p_user_id is distinct from auth.uid() then
    raise exception 'Not authorized to read another user''s workspace role' using errcode = '42501';
  end if;

  return (
    select case
      when w.user_id = p_user_id then 'owner'::public.workspace_role
      else wm.role
    end
    from public.workspaces w
    left join public.workspace_members wm
      on wm.workspace_id = w.id
      and wm.user_id = p_user_id
    where w.id = p_workspace_id
  );
end;
$function$;

create or replace function public.has_workspace_role(p_workspace_id uuid, p_user_id uuid, p_min_role workspace_role)
returns boolean
language plpgsql
stable
security definer
set search_path to 'public'
as $function$
begin
  if auth.uid() is not null and p_user_id is distinct from auth.uid() then
    raise exception 'Not authorized to read another user''s workspace role' using errcode = '42501';
  end if;

  if p_user_id is null then
    return false;
  end if;

  return (
    exists (
      select 1
      from public.workspace_members wm
      where wm.workspace_id = p_workspace_id
        and wm.user_id = p_user_id
        and public.workspace_role_rank(wm.role) >= public.workspace_role_rank(p_min_role)
    )
    or exists (
      select 1
      from public.workspaces w
      where w.id = p_workspace_id
        and w.user_id = p_user_id
    )
  );
end;
$function$;

create or replace function public.user_has_vault(p_user_id uuid)
returns boolean
language plpgsql
security definer
set search_path to 'public', 'auth', 'extensions', 'pg_temp'
as $function$
begin
  if auth.uid() is not null and p_user_id is distinct from auth.uid() then
    raise exception 'Not authorized to read another user''s vault status' using errcode = '42501';
  end if;

  return exists (
    select 1 from public.vaults
    where user_id = p_user_id
  );
end;
$function$;

create or replace function public.get_user_storage_preferences(p_user_id uuid)
returns jsonb
language plpgsql
security definer
as $function$
declare
  prefs jsonb;
begin
  if auth.uid() is not null and p_user_id is distinct from auth.uid() then
    raise exception 'Not authorized to read another user''s storage preferences' using errcode = '42501';
  end if;

  select jsonb_build_object(
    'fallback_mode', coalesce(usp.fallback_mode, 'squidcloud_then_mine'),
    'upload_distribution', coalesce(usp.upload_distribution, 'round_robin'),
    'allow_public_sharing', coalesce(usp.allow_public_sharing, false),
    'max_buckets', coalesce(usp.max_buckets, 20),
    'active_bucket_count', (select count(*) from public.storage_providers where user_id = p_user_id and is_enabled = true)
  ) into prefs
  from public.user_storage_preferences usp
  where usp.user_id = p_user_id;

  if prefs is null then
    prefs := jsonb_build_object(
      'fallback_mode', 'squidcloud_then_mine',
      'upload_distribution', 'round_robin',
      'allow_public_sharing', false,
      'max_buckets', 20,
      'active_bucket_count', (select count(*) from public.storage_providers where user_id = p_user_id and is_enabled = true)
    );
  end if;

  return prefs;
end;
$function$;

create or replace function public.get_user_storage_provider_count(p_user_id uuid)
returns integer
language plpgsql
security definer
as $function$
begin
  if auth.uid() is not null and p_user_id is distinct from auth.uid() then
    raise exception 'Not authorized to read another user''s storage providers' using errcode = '42501';
  end if;

  return (select count(*) from public.storage_providers where user_id = p_user_id and is_enabled = true);
end;
$function$;

create or replace function public.get_pending_notifications(p_user_id uuid)
returns table(id uuid, stage integer, notification_type text, plan_type text, billing_period text, triggered_at timestamp with time zone, upsell_offer_shown boolean, metadata jsonb)
language plpgsql
security definer
as $function$
begin
  if auth.uid() is not null and p_user_id is distinct from auth.uid() then
    raise exception 'Not authorized to read another user''s notifications' using errcode = '42501';
  end if;

  return query
  select n.id, n.stage, n.notification_type, n.plan_type, n.billing_period, n.triggered_at, n.upsell_offer_shown, n.metadata
  from public.subscription_notifications n
  join public.user_notification_prefs p on p.user_id = n.user_id
  where n.user_id = p_user_id
    and n.delivered = true
    and (n.dismissed = false or n.dismissed is null)
    and (n.snoozed_until is null or n.snoozed_until <= now())
    and (
      (n.notification_type = 'popup' and p.popup_enabled = true)
      or (n.notification_type = 'banner' and p.popup_enabled = true)
    )
  order by
    case n.notification_type
      when 'popup' then 0
      when 'banner' then 1
    end,
    n.stage desc
  limit 5;
end;
$function$;

create or replace function public.ensure_notification_triggered(p_user_id uuid, p_stage integer, p_notification_type text, p_plan_type text, p_billing_period text)
returns boolean
language plpgsql
security definer
as $function$
declare
  already_exists boolean;
begin
  if auth.uid() is not null and p_user_id is distinct from auth.uid() then
    raise exception 'Not authorized to create another user''s notification' using errcode = '42501';
  end if;

  select exists(
    select 1 from public.subscription_notifications
    where user_id = p_user_id
      and stage = p_stage
      and notification_type = p_notification_type
  ) into already_exists;

  if already_exists then
    return false;
  end if;

  insert into public.subscription_notifications (
    user_id, plan_type, billing_period, stage, notification_type, delivered
  ) values (
    p_user_id, p_plan_type, p_billing_period, p_stage, p_notification_type, true
  );

  return true;
end;
$function$;

create or replace function public.create_file_request(p_user_id uuid, p_title text, p_description text default ''::text, p_folder_path text default ''::text, p_max_files integer default 10, p_max_size_per_file bigint default 104857600, p_allowed_types text[] default null::text[], p_expires_at timestamp with time zone default null::timestamp with time zone)
returns jsonb
language plpgsql
security definer
as $function$
declare
  v_slug text;
  v_result jsonb;
begin
  if auth.uid() is not null and p_user_id is distinct from auth.uid() then
    raise exception 'Not authorized to create another user''s file request' using errcode = '42501';
  end if;

  v_slug := lower(regexp_replace(p_title, '[^a-zA-Z0-9]+', '-', 'g')) || '-' || substr(md5(random()::text), 1, 8);
  insert into file_requests (user_id, title, description, folder_path, slug, max_files, max_size_per_file, allowed_types, expires_at)
  values (p_user_id, p_title, p_description, p_folder_path, v_slug, p_max_files, p_max_size_per_file, p_allowed_types, p_expires_at)
  returning jsonb_build_object('id', id, 'slug', slug, 'title', title) into v_result;
  return v_result;
end;
$function$;

create or replace function public.check_api_credits(p_user_id uuid, p_operation text default 'whoami'::text, p_file_size bigint default 0)
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $function$
declare
  v_credits record;
  v_cost record;
  v_credits_to_deduct integer;
  v_multiplier numeric;
begin
  if auth.uid() is not null and p_user_id is distinct from auth.uid() then
    raise exception 'Not authorized to read another user''s credits' using errcode = '42501';
  end if;

  select * into v_credits from api_credits where user_id = p_user_id;
  if not found then
    return jsonb_build_object('available', true, 'credits_remaining', 1000, 'daily_limit', 1000);
  end if;
  if v_credits.credits_remaining = -1 then
    return jsonb_build_object('available', true, 'credits_remaining', -1, 'daily_limit', -1);
  end if;
  select * into v_cost from api_operation_costs where operation = p_operation and is_active = true;
  if not found then
    return jsonb_build_object('available', false, 'reason', 'Unknown operation');
  end if;
  select coalesce(
    case when jsonb_typeof(value) in ('number', 'string') then (value #>> '{}')::numeric end,
    1.0
  ) into v_multiplier
  from api_admin_config where key = 'global_daily_credit_multiplier';
  v_credits_to_deduct := greatest(1, ceil((v_cost.base_cost + ceil(v_cost.per_byte_cost * p_file_size)) * v_multiplier)::integer);
  return jsonb_build_object(
    'available', v_credits.credits_remaining >= v_credits_to_deduct,
    'credits_remaining', v_credits.credits_remaining,
    'required', v_credits_to_deduct,
    'daily_limit', v_credits.daily_limit
  );
end;
$function$;

create or replace function public.deduct_api_credits(p_user_id uuid, p_api_key_id uuid default null::uuid, p_operation text default 'whoami'::text, p_file_size bigint default 0)
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $function$
declare
  v_c record; v_cost record; v_lim integer; v_ded integer; v_mul numeric;
  v_key_ok boolean := false; v_tier text; v_prem boolean; v_act boolean; v_base integer;
begin
  if auth.uid() is not null and p_user_id is distinct from auth.uid() then
    raise exception 'Not authorized to deduct another user''s credits' using errcode = '42501';
  end if;

  select coalesce(p.tier,'free'), p.is_premium,
         (p.subscription_expires_at is null or p.subscription_expires_at > now())
    into v_tier, v_prem, v_act
  from profiles p where p.id = p_user_id;
  if not found then v_tier := 'free'; v_prem := false; v_act := false; end if;

  v_lim := case
    when coalesce(v_prem,false) and coalesce(v_act,false) and v_tier = 'supporter' then 10000
    when coalesce(v_prem,false) and coalesce(v_act,false) and v_tier in ('supporter-plus') then -1
    else 1000 end;

  insert into api_credits (user_id, credits_remaining, daily_limit, last_reset_date)
  values (p_user_id, case when v_lim=-1 then -1 else v_lim end, v_lim, current_date)
  on conflict (user_id) do nothing;

  select * into v_c from api_credits where user_id = p_user_id for update;

  if p_api_key_id is not null then
    select custom_daily_limit into v_lim from api_key_limits where api_key_id = p_api_key_id;
    if v_lim is not null and v_lim > 0 then v_c.daily_limit := v_lim; end if;
    select exists(select 1 from api_keys where id = p_api_key_id) into v_key_ok;
  end if;

  if v_c.last_reset_date < current_date then
    v_base := v_c.custom_daily_limit;
    if v_base is null or (v_base <> -1 and v_base < v_lim) then v_base := v_lim; end if;
    update api_credits set credits_remaining = case when v_base=-1 then -1 else v_base end,
      credits_used_today = 0, last_reset_date = current_date, updated_at = now() where user_id = p_user_id;
    v_c.credits_remaining := case when v_base=-1 then -1 else v_base end;
    v_c.daily_limit := v_base; v_c.credits_used_today := 0;
  end if;

  if v_c.credits_remaining = -1 then
    return jsonb_build_object('allowed',true,'credits_deducted',0,'credits_remaining',-1,'credits_used_today',coalesce(v_c.credits_used_today,0),'daily_limit',-1);
  end if;

  select * into v_cost from api_operation_costs where operation = p_operation and is_active = true;
  if not found then
    return jsonb_build_object('allowed',false,'reason','Unknown operation: '||coalesce(p_operation,'null'),'code','UNKNOWN_OPERATION');
  end if;

  if v_cost.base_cost = 0 and (v_cost.per_byte_cost = 0 or p_file_size = 0) then
    return jsonb_build_object('allowed',true,'credits_deducted',0,'credits_remaining',v_c.credits_remaining,'credits_used_today',v_c.credits_used_today,'daily_limit',v_c.daily_limit);
  end if;

  select coalesce(case when jsonb_typeof(value) in ('number','string') then (value #>> '{}')::numeric end,1.0)
    into v_mul from api_admin_config where key='global_daily_credit_multiplier';

  v_ded := greatest(1, ceil((v_cost.base_cost + ceil(v_cost.per_byte_cost * p_file_size)) * coalesce(v_mul,1.0))::integer);

  if v_c.credits_remaining < v_ded then
    return jsonb_build_object('allowed',false,'reason','Insufficient credits. Required: '||v_ded||', Remaining: '||v_c.credits_remaining,'code','INSUFFICIENT_CREDITS');
  end if;

  update api_credits set credits_remaining = credits_remaining - v_ded, credits_used_today = credits_used_today + v_ded, updated_at = now()
    where user_id = p_user_id;

  insert into api_credit_log (user_id, api_key_id, operation, credits_deducted, file_size)
    values (p_user_id, case when v_key_ok then p_api_key_id else null end, p_operation, v_ded,
            case when p_file_size>0 then p_file_size else null end);

  return jsonb_build_object('allowed',true,'credits_deducted',v_ded,'credits_remaining',v_c.credits_remaining - v_ded,'credits_used_today',v_c.credits_used_today + v_ded,'daily_limit',v_c.daily_limit);
end;
$function$;

create or replace function public.log_upload_stats(p_account_id uuid, p_repository_id uuid, p_user_id uuid, p_file_size bigint, p_upload_duration_ms integer, p_chunks_uploaded integer default 1, p_success boolean default true, p_error_message text default null::text, p_metadata jsonb default '{}'::jsonb)
returns void
language plpgsql
set search_path to 'public', 'auth', 'extensions', 'pg_temp'
as $function$
begin
  if auth.uid() is not null and p_user_id is distinct from auth.uid() then
    raise exception 'Not authorized to write another user''s upload stats' using errcode = '42501';
  end if;

  insert into upload_stats (
    account_id,
    repository_id,
    user_id,
    file_size,
    upload_duration_ms,
    chunks_uploaded,
    success,
    error_message,
    upload_metadata
  ) values (
    p_account_id,
    p_repository_id,
    p_user_id,
    p_file_size,
    p_upload_duration_ms,
    p_chunks_uploaded,
    p_success,
    p_error_message,
    p_metadata
  );
end;
$function$;

-- These three have no authenticated client caller; only edge functions with the
-- service role use them. Revoking the JWT path is safer than rebuilding
-- functions whose legacy helper table is absent.
revoke execute on function public.kza_check_rate_limit(uuid, text, integer, integer) from authenticated, anon;
revoke execute on function public.kza_check_geo_velocity(uuid, text, double precision, double precision, double precision) from authenticated, anon;
revoke execute on function public.kza_is_admin_user(uuid) from authenticated, anon;
