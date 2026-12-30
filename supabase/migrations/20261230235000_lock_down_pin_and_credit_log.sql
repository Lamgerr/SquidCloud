-- The PIN authorization table is only written by trusted server code.
-- Client INSERT let an authenticated caller mint its own PIN bypass.
drop policy if exists "Users can insert own pin operation authorizations" on public.pin_operation_authorizations;
drop policy if exists "Users can delete own pin operation authorizations" on public.pin_operation_authorizations;
revoke insert, update, delete on public.pin_operation_authorizations from public, anon, authenticated;

-- Credit logs are written by the definer RPC/edge functions; a client INSERT
-- with CHECK (true) could forge usage and distort admin metrics.
drop policy if exists "System can insert credit logs" on public.api_credit_log;
revoke insert, update, delete on public.api_credit_log from public, anon, authenticated;
