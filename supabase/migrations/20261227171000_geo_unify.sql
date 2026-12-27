-- One geo decision instead of two disagreeing ones. Sentinel applied allowlist
-- semantics unconditionally while the signup guard applied geo_mode, so a user
-- in an unlisted country could sign up and then be flagged BLACK on first use.
-- Now both call kza_geo_evaluate, which takes the context explicitly.
--
-- signup:  unknown country fails closed when geo_fail_closed is set, because a
--          new account with no resolvable region is a suspicious account.
-- session: explicit block rows only, unknown allowed, because an intel outage
--          must not lock existing users out of their own files.

drop function if exists public.kza_geo_evaluate(text);

create or replace function public.kza_geo_evaluate(
  p_country text,
  p_context text default 'session'
) returns jsonb
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
  v_country text := upper(nullif(btrim(coalesce(p_country, '')), ''));
  v_mode text := 'blocklist';
  v_fail_closed boolean := false;
  v_rule record;
  v_allow_count int;
  v_ctx text := lower(coalesce(p_context, 'session'));
begin
  if v_ctx not in ('signup', 'session') then
    raise exception 'invalid context' using errcode = 'invalid_parameter_value';
  end if;

  select coalesce(value #>> '{}', 'blocklist') into v_mode from kza_settings where key = 'geo_mode';
  select coalesce(value #>> '{}', 'false')::boolean into v_fail_closed from kza_settings where key = 'geo_fail_closed';

  if v_country is null or v_country = 'UNKNOWN' or length(v_country) <> 2 then
    return jsonb_build_object(
      'blocked', (v_ctx = 'signup' and v_fail_closed),
      'reason', 'Unknown region', 'country', null, 'mode', v_mode, 'context', v_ctx);
  end if;

  select action, reason into v_rule from kza_geo_fence where country_code = v_country limit 1;

  if v_rule.action = 'block' then
    return jsonb_build_object('blocked', true, 'reason', coalesce(v_rule.reason, 'Region not supported'),
                              'country', v_country, 'mode', v_mode, 'context', v_ctx);
  end if;

  -- Sessions only honour explicit blocks; the allowlist gates new accounts.
  if v_ctx = 'signup' and v_mode = 'allowlist' then
    select count(*) into v_allow_count from kza_geo_fence where action = 'allow';
    if v_allow_count > 0 and v_rule.action is distinct from 'allow' then
      return jsonb_build_object('blocked', true, 'reason', 'Region not supported',
                                'country', v_country, 'mode', v_mode, 'context', v_ctx);
    end if;
  end if;

  return jsonb_build_object('blocked', false, 'reason', v_rule.reason, 'country', v_country,
                            'mode', v_mode, 'context', v_ctx);
end $$;

revoke all on function public.kza_geo_evaluate(text, text) from public, anon, authenticated;
grant execute on function public.kza_geo_evaluate(text, text) to service_role;

-- Signup gating becomes the real gate, so enable it; sessions stay fail-open.
insert into public.kza_settings (key, value) values ('geo_mode', '"allowlist"'::jsonb)
  on conflict (key) do update set value = excluded.value;
insert into public.kza_settings (key, value) values ('geo_fail_closed', 'true'::jsonb)
  on conflict (key) do update set value = excluded.value;

-- The allowlist only knew the original eight markets. Traffic already arrives
-- from the countries below, and under the old split logic those users were
-- signed up and then flagged BLACK. A `severity` column here tracks the block
-- tier, not the row's own action, hence 'block' on allow rows.
insert into public.kza_geo_fence (country_code, action, reason, severity)
select v.code, 'allow', v.reason, 'block'
  from (values
    ('NL','Netherlands'), ('BE','Belgium'), ('ES','Spain'), ('BR','Brazil'),
    ('SE','Sweden'), ('FI','Finland'), ('IT','Italy'), ('PT','Portugal'),
    ('IE','Ireland'), ('DK','Denmark'), ('NO','Norway'), ('CH','Switzerland'),
    ('AT','Austria'), ('PL','Poland'), ('JP','Japan'), ('KR','South Korea'),
    ('NZ','New Zealand'), ('MX','Mexico')
  ) as v(code, reason)
 where not exists (select 1 from public.kza_geo_fence f where upper(f.country_code) = v.code);
