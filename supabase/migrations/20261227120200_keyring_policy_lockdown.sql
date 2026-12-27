-- squidveil_* hold session keys and sealed refs. The `{public} USING (true)`
-- policies were inert only because table grants are service_role-only, which
-- makes one future GRANT an instant keyring leak. Scan grants can never widen
-- access that no policy allows.
drop policy if exists "service_role_all_sessions" on public.squidveil_sessions;
drop policy if exists "service_role_all_refs" on public.squidveil_refs;
drop policy if exists "service_role_all_audit" on public.squidveil_audit_log;

create policy "service_role sessions" on public.squidveil_sessions
for all to service_role using (true) with check (true);
create policy "service_role refs" on public.squidveil_refs
for all to service_role using (true) with check (true);
create policy "service_role audit" on public.squidveil_audit_log
for all to service_role using (true) with check (true);
