-- KZA risk engine: weigh signals, decay them, escalate on their own.
-- Signals are recorded per subject (user, ip, email hash) and scored with a
-- 7-day half-life, so one bad night does not follow an account forever while a
-- pattern of abuse compounds.

create table if not exists public.kza_risk_signals (
  id bigint generated always as identity primary key,
  subject_type text not null check (subject_type in ('user', 'ip', 'email_hash')),
  subject_value text not null,
  signal text not null,
  weight integer not null check (weight between 1 and 100),
  detail jsonb,
  created_at timestamptz not null default now()
);

create index if not exists kza_risk_signals_subject on public.kza_risk_signals (subject_type, subject_value, created_at desc);
create index if not exists kza_risk_signals_recent on public.kza_risk_signals (created_at desc);

alter table public.kza_risk_signals enable row level security;
alter table public.kza_risk_signals force row level security;
revoke all on public.kza_risk_signals from anon, authenticated;
grant all on public.kza_risk_signals to service_role;

-- The ban table predates the engine: teach it the new source and the email
-- subject, otherwise escalation fails a check constraint instead of banning.
alter table public.kza_banned_entities drop constraint if exists kza_banned_entities_ban_source_check;
alter table public.kza_banned_entities add constraint kza_banned_entities_ban_source_check
  check (ban_source = any (array['MANUAL','GEO_FENCE','IP_REPUTATION','KZA_SENTINEL','S_HAWK','KZA_RISK']));

alter table public.kza_banned_entities drop constraint if exists kza_banned_entities_entity_type_check;
alter table public.kza_banned_entities add constraint kza_banned_entities_entity_type_check
  check (entity_type is null or entity_type = any (array['USER','IP','DEVICE','MACHINE','EMAIL']));

-- Decayed sum, capped at 100. weight * 0.5 ^ (age_days / 7)
create or replace function public.kza_risk_score(p_subject_type text, p_subject_value text)
returns numeric
language sql
stable
security definer
set search_path = public, pg_temp
as $$
  select least(100, coalesce(sum(weight * power(0.5, extract(epoch from (now() - created_at)) / 604800.0)), 0))::numeric(6,2)
    from public.kza_risk_signals
   where subject_type = p_subject_type
     and subject_value = p_subject_value
     and created_at > now() - interval '90 days';
$$;

create or replace function public.kza_record_signal(
  p_subject_type text,
  p_subject_value text,
  p_signal text,
  p_weight integer,
  p_detail jsonb default null
) returns void
language sql
security definer
set search_path = public, pg_temp
as $$
  insert into public.kza_risk_signals (subject_type, subject_value, signal, weight, detail)
  values (p_subject_type, p_subject_value, p_signal, greatest(1, least(100, p_weight)), p_detail);
$$;

-- Ladder: 25 watch, 50 shadow, 80 hard. Escalation is idempotent per subject.
create or replace function public.kza_risk_evaluate(p_subject_type text, p_subject_value text)
returns jsonb
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
  v_score numeric;
  v_band text;
  v_action text := 'none';
  v_until timestamptz;
  v_shadow boolean := false;
  v_has_ban boolean;
begin
  if p_subject_type not in ('user', 'ip', 'email_hash') or coalesce(trim(p_subject_value), '') = '' then
    raise exception 'invalid subject' using errcode = 'invalid_parameter_value';
  end if;

  v_score := public.kza_risk_score(p_subject_type, p_subject_value);
  v_band := case when v_score >= 80 then 'block'
                 when v_score >= 50 then 'restrict'
                 when v_score >= 25 then 'watch'
                 else 'clear' end;

  select exists (
    select 1 from public.kza_banned_entities
     where is_active
       and entity_type = case p_subject_type when 'user' then 'USER' when 'ip' then 'IP' else 'EMAIL' end
       and entity_value = p_subject_value
       and (banned_until is null or banned_until > now())
  ) into v_has_ban;

  if v_band = 'block' and not v_has_ban then
    v_shadow := false; v_action := 'ban_24h'; v_until := now() + interval '24 hours';
  elsif v_band = 'restrict' and not v_has_ban then
    v_shadow := true; v_action := 'shadow_ban_7d'; v_until := now() + interval '7 days';
  elsif v_band = 'watch' then
    v_action := 'watchlist';
  end if;

  if v_action in ('ban_24h', 'shadow_ban_7d') then
    insert into public.kza_banned_entities
      (user_id, ip_address, ban_type, ban_reason, ban_tier, attack_summary, banned_until,
       banned_by, is_active, recheck_at, ban_source, shadow, entity_type, entity_value)
    values (
      case when p_subject_type = 'user' then p_subject_value::uuid end,
      case when p_subject_type = 'ip' then p_subject_value end,
      'TEMP',
      format('risk score %s (%s)', v_score, v_band),
      case when v_shadow then 'shadow' else 'hard' end,
      (select string_agg(signal || '=' || weight, ', ')
         from (select signal, max(weight) weight from public.kza_risk_signals
                where subject_type = p_subject_type and subject_value = p_subject_value
                  and created_at > now() - interval '90 days'
                group by signal) s),
      v_until,
      'KZA_AUTO', true, v_until, 'KZA_RISK', v_shadow,
      case p_subject_type when 'user' then 'USER' when 'ip' then 'IP' else 'EMAIL' end,
      p_subject_value
    );
  end if;

  if p_subject_type = 'user' and v_band in ('watch', 'restrict', 'block') then
    update public.kza_user_profiles
       set is_watchlisted = true,
           threat_score = v_score,
           threat_score_decayed_at = now(),
           updated_at = now()
     where user_id = p_subject_value::uuid;
  end if;

  return jsonb_build_object('score', v_score, 'band', v_band, 'action', v_action, 'already_banned', v_has_ban);
end $$;

revoke all on function public.kza_risk_score(text, text) from public, anon, authenticated;
revoke all on function public.kza_record_signal(text, text, text, integer, jsonb) from public, anon, authenticated;
revoke all on function public.kza_risk_evaluate(text, text) from public, anon, authenticated;

-- Signals arrive without anyone calling a function: the tables that already
-- record abuse now feed the scorer.
create or replace function public.kza_signal_from_decision()
returns trigger
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
  r text;
  w integer;
begin
  if new.allow then return new; end if;
  foreach r in array coalesce(new.reasons, array[]::text[]) loop
    w := case r
      when 'disposable_email' then 40
      when 'duplicate_identity' then 45
      when 'datacenter_ip' then 25
      when 'vpn_proxy' then 20
      when 'geo_blocked' then 35
      else 15 end;
    if coalesce(new.ip, '') <> '' then
      perform public.kza_record_signal('ip', new.ip, r, w, jsonb_build_object('decision_id', new.id));
    end if;
    if coalesce(new.email_hash, '') <> '' then
      perform public.kza_record_signal('email_hash', new.email_hash, r, w, jsonb_build_object('decision_id', new.id));
    end if;
  end loop;
  return new;
end $$;

create or replace function public.kza_signal_from_threat()
returns trigger
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
  w integer;
begin
  w := case upper(coalesce(new.threat_tier, ''))
    when 'BLACK' then 60 when 'RED' then 40 when 'YELLOW' then 20 else 15 end;
  if coalesce(new.ip_address, '') <> '' then
    perform public.kza_record_signal('ip', new.ip_address, 'threat_' || lower(coalesce(new.threat_tier, 'unknown')), w,
      jsonb_build_object('threat_id', new.id, 'threat_type', new.threat_type));
    perform public.kza_risk_evaluate('ip', new.ip_address);
  end if;
  if new.user_id is not null then
    perform public.kza_record_signal('user', new.user_id::text, 'threat_' || lower(coalesce(new.threat_tier, 'unknown')), w,
      jsonb_build_object('threat_id', new.id, 'threat_type', new.threat_type));
    perform public.kza_risk_evaluate('user', new.user_id::text);
  end if;
  return new;
end $$;

revoke all on function public.kza_signal_from_decision() from public, anon, authenticated;
revoke all on function public.kza_signal_from_threat() from public, anon, authenticated;

drop trigger if exists kza_signal_from_decision on public.kza_signup_decisions;
create trigger kza_signal_from_decision
after insert on public.kza_signup_decisions
for each row execute function public.kza_signal_from_decision();

drop trigger if exists kza_signal_from_threat on public.kza_threat_events;
create trigger kza_signal_from_threat
after insert on public.kza_threat_events
for each row execute function public.kza_signal_from_threat();
