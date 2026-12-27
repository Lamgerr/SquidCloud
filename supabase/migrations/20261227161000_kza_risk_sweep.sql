-- Scheduled escalation. Signup decisions already record signals; this sweep is
-- what turns a pile of signals into a ban without any client asking for one.
--
-- Spoofing: tested, not assumed. A forged x-forwarded-for is ignored because
-- the platform proxy appends the true address, and a client-supplied
-- cf-connecting-ip is refused at the edge (Cloudflare error 1000). So an
-- attacker cannot aim signals at a victim's IP. The shadow cap stays anyway:
-- escalate() limits signup-derived subjects to a shadow ban, which sentinel
-- treats as degrade-only (it hard-blocks on !shadow), and hard bans require a
-- server-observed threat signal for the same subject. That keeps a proxy
-- misconfiguration from becoming a ban wave.

drop function if exists public.kza_risk_evaluate(text, text);

create or replace function public.kza_risk_evaluate(
  p_subject_type text,
  p_subject_value text,
  p_max_tier text default 'hard'
) returns jsonb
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
  v_cap_shadow boolean := coalesce(p_max_tier, 'hard') = 'shadow';
begin
  if p_subject_type not in ('user', 'ip', 'email_hash') or coalesce(trim(p_subject_value), '') = '' then
    raise exception 'invalid subject' using errcode = 'invalid_parameter_value';
  end if;
  if coalesce(p_max_tier, 'hard') not in ('shadow', 'hard') then
    raise exception 'invalid tier cap' using errcode = 'invalid_parameter_value';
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
    if v_cap_shadow then
      v_shadow := true; v_action := 'shadow_ban_7d'; v_until := now() + interval '7 days';
    else
      v_shadow := false; v_action := 'ban_24h'; v_until := now() + interval '24 hours';
    end if;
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
      v_until, 'KZA_AUTO', true, v_until, 'KZA_RISK', v_shadow,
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

  return jsonb_build_object('score', v_score, 'band', v_band, 'action', v_action,
                            'already_banned', v_has_ban, 'tier_cap', coalesce(p_max_tier, 'hard'));
end $$;

revoke all on function public.kza_risk_evaluate(text, text, text) from public, anon, authenticated;

create or replace function public.kza_risk_sweep(p_min_score numeric default 50, p_limit integer default 200)
returns jsonb
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
  r record;
  v_threat boolean;
  v_out jsonb := '[]'::jsonb;
begin
  for r in
    select subject_type, subject_value, count(*) as signals, public.kza_risk_score(subject_type, subject_value) as score
      from public.kza_risk_signals
     where created_at > now() - interval '90 days'
     group by subject_type, subject_value
    having public.kza_risk_score(subject_type, subject_value) >= p_min_score
       and count(*) >= 2
     order by score desc
     limit p_limit
  loop
    select exists (
      select 1 from public.kza_risk_signals s
       where s.subject_type = r.subject_type
         and s.subject_value = r.subject_value
         and s.signal like 'threat\_%'
         and s.created_at > now() - interval '90 days'
    ) into v_threat;

    v_out := v_out || jsonb_build_object(
      'subject', r.subject_type || ':' || r.subject_value,
      'score', r.score,
      'verdict', public.kza_risk_evaluate(r.subject_type, r.subject_value,
                                          case when v_threat then 'hard' else 'shadow' end)
    );
  end loop;

  return jsonb_build_object('evaluated', jsonb_array_length(v_out), 'results', v_out);
end $$;

revoke all on function public.kza_risk_sweep(numeric, integer) from public, anon, authenticated;

-- Every 15 minutes. pg_cron is already enabled on this project.
select cron.unschedule('kza_risk_sweep') where exists (select 1 from cron.job where jobname = 'kza_risk_sweep');
select cron.schedule('kza_risk_sweep', '*/15 * * * *', $$select public.kza_risk_sweep()$$);
