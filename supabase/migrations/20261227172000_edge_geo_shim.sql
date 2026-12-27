-- Edge middleware calls kza_check_country_block over PostgREST with the anon
-- key, so dropping the overloads in 20261227170000 took the site down: the
-- middleware fails closed to "Unable to verify region" when the RPC errors.
-- The function stays, but only as a read-only delegate to the single decision
-- path, and only this surface carries the anon grant.
create or replace function public.kza_check_country_block(p_country text, p_ip text default null)
returns jsonb
language sql
security definer
set search_path = public, pg_temp
as $$
  -- No writes here: the previous body inserted into kza_geo_events on every
  -- call, which let an unauthenticated caller drive rows into that table.
  select public.kza_geo_evaluate(p_country, 'session')
$$;

revoke all on function public.kza_check_country_block(text, text) from public;
grant execute on function public.kza_check_country_block(text, text) to anon, authenticated, service_role;
