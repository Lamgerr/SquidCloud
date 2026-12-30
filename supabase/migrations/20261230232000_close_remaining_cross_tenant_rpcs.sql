-- Functions with no authenticated client caller: only edge functions using the
-- service role call these. Remove the JWT path entirely.
revoke execute on function public.check_api_token_available(uuid) from authenticated, anon;
revoke execute on function public.check_download_allowed(uuid) from authenticated, anon;
revoke execute on function public.check_subscription_validity(uuid) from authenticated, anon;
revoke execute on function public.check_upload_allowed(uuid, bigint) from authenticated, anon;
revoke execute on function public.check_upload_file_size(uuid, bigint) from authenticated, anon;
revoke execute on function public.get_user_file_request_limit(uuid) from authenticated, anon;
revoke execute on function public.increment_pin_attempts(uuid) from authenticated, anon;
revoke execute on function public.lock_pin(uuid, integer) from authenticated, anon;
revoke execute on function public.reset_pin_attempts(uuid) from authenticated, anon;
revoke execute on function public.verify_user_pin(uuid, text) from authenticated, anon;
revoke execute on function public.verify_vault_password(uuid, text, text) from authenticated, anon;
revoke execute on function public.kza_prel_generate_f2fa_seed(uuid, text, text) from authenticated, anon;
revoke execute on function public.kza_veil_delete_profile(uuid) from authenticated, anon;
revoke execute on function public.kza_veil_export_profile(uuid) from authenticated, anon;

create or replace function public.get_user_plan_limits(user_id uuid)
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $function$
declare
  user_tier text;
  limits record;
  uploads_used integer;
  result jsonb;
begin
  if auth.uid() is not null and user_id is distinct from auth.uid() then
    raise exception 'Not authorized to read another user''s plan limits' using errcode = '42501';
  end if;

  select tier into user_tier from profiles where id = user_id;
  if user_tier is null then
    user_tier := 'free';
  end if;

  select * into limits from plan_limits where tier = user_tier;

  if limits is null then
    select * into limits from plan_limits where tier = 'free';
  end if;

  insert into api_credits (user_id, credits_remaining, daily_limit, last_reset_date, uploads_used_today, uploads_reset_date)
  values (get_user_plan_limits.user_id, 1000, 1000, current_date, 0, current_date)
  on conflict on constraint api_credits_pkey do nothing;

  update api_credits set
    uploads_used_today = 0,
    uploads_reset_date = current_date,
    updated_at = now()
  where api_credits.user_id = get_user_plan_limits.user_id
    and api_credits.uploads_reset_date < current_date;

  select uploads_used_today into uploads_used
  from api_credits where api_credits.user_id = get_user_plan_limits.user_id;

  result := jsonb_build_object(
    'tier', user_tier,
    'concurrent_uploads', limits.concurrent_uploads,
    'concurrent_downloads', limits.concurrent_downloads,
    'max_file_size_bytes', limits.max_file_size_bytes,
    'api_tokens_per_day', limits.api_tokens_per_day,
    'queue_priority', limits.queue_priority,
    'early_feature_access', limits.early_feature_access,
    'sites_always_active', limits.sites_always_active,
    'custom_domains', limits.custom_domains,
    'auto_archive_days', limits.auto_archive_days,
    'daily_upload_limit', limits.daily_upload_limit,
    'uploads_used_today', coalesce(uploads_used, 0)
  );

  return result;
end;
$function$;

create or replace function public.mark_app_startup_auth(user_id_param uuid)
returns void
language plpgsql
security definer
set search_path to 'public', 'auth', 'extensions', 'pg_temp'
as $function$
begin
  if auth.uid() is not null and user_id_param is distinct from auth.uid() then
    raise exception 'Not authorized to update another user''s PIN auth' using errcode = '42501';
  end if;

  update user_security_settings
  set last_pin_auth = now()
  where user_id = user_id_param;
end;
$function$;

create or replace function public.requires_pin_auth(user_id_param uuid, operation_type text)
returns boolean
language plpgsql
security definer
as $function$
declare
  settings record;
  time_since_auth interval;
  requires_auth boolean := false;
begin
  if auth.uid() is not null and user_id_param is distinct from auth.uid() then
    raise exception 'Not authorized to read another user''s PIN settings' using errcode = '42501';
  end if;

  select * into settings
  from user_security_settings
  where user_id = user_id_param;

  if not found then
    return false;
  end if;

  if not settings.pin_enabled then
    return false;
  end if;

  if settings.pin_locked_until is not null and settings.pin_locked_until > now() then
    return true;
  end if;

  if settings.last_pin_auth is not null then
    time_since_auth := now() - settings.last_pin_auth;
  else
    time_since_auth := interval '999 hours';
  end if;

  case operation_type
    when 'open_vault' then
      requires_auth := settings.require_pin_for_vault;
    when 'create_share' then
      requires_auth := settings.require_pin_for_shares;
    when 'revoke_share' then
      requires_auth := settings.require_pin_for_shares;
    when 'view_security_settings' then
      requires_auth := settings.require_pin_for_settings;
    when 'delete_files' then
      requires_auth := settings.require_pin_for_vault;
    when 'export_data' then
      requires_auth := settings.require_pin_for_vault;
    when 'app_startup' then
      requires_auth := settings.require_pin_on_startup;
      if requires_auth and time_since_auth <= make_interval(mins => greatest(coalesce(settings.pin_timeout, 0), 0)) then
        requires_auth := false;
      end if;
    else
      requires_auth := true;
  end case;

  return requires_auth;
end;
$function$;
