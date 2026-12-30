-- Global credit/stats helpers are service-role jobs, not user APIs.
-- The PIN authorization grant has no caller and would let an authenticated
-- client mint its own PIN bypass without a successful PIN check.
revoke execute on function public.reset_all_api_credits() from public, anon, authenticated;
revoke execute on function public.get_credit_usage_stats(integer) from public, anon, authenticated;
revoke execute on function public.grant_pin_operation_authorization(text, integer) from public, anon, authenticated;
revoke execute on function public.assert_pin_authorized_operation(text) from public, anon, authenticated;

grant execute on function public.reset_all_api_credits() to service_role;
grant execute on function public.get_credit_usage_stats(integer) to service_role;
