-- Per-IP caps let a bot rotate addresses. Add a share-wide ceiling so a single
-- share cannot be brute-forced at unbounded rate, while keeping the per-IP cap
-- so one attacker cannot lock a share for everyone quickly.
create or replace function public.share_attempt_allowed_share(p_share_id text, p_limit int default 50, p_window interval default '15 minutes')
returns boolean
language plpgsql
security definer
set search_path = public
as $$
declare v_failures int;
begin
  select count(*) into v_failures from share_access_attempts
   where share_id = p_share_id and success = false and attempted_at > now() - p_window;
  return v_failures < p_limit;
end $$;
revoke all on function public.share_attempt_allowed_share(text, int, interval) from anon, authenticated;
grant execute on function public.share_attempt_allowed_share(text, int, interval) to service_role;
