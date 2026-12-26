-- Base grants for the vault tables.
--
-- RLS policies decide *which rows* a user sees; they do not decide whether the role
-- may touch the table at all. These tables were created by raw SQL, so the implicit
-- grants that the dashboard applies were missing and `authenticated` would have been
-- denied with 42501 before any policy ran. Verified against the live project: anon
-- gets 42501, which is the intended posture, but authenticated needs the grants below.
--
-- Deliberately narrow: no UPDATE/DELETE on vault_objects (refcount changes go through
-- commit so a tag cannot be dropped while a manifest still names it).

grant select, insert on public.vault_objects to authenticated;
grant select, insert, update, delete on public.vault_manifests to authenticated;

revoke all on public.vault_objects from anon;
revoke all on public.vault_manifests from anon;
