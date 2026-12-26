-- Applied via MCP 2026-12-26 (security audit C1 follow-up). Idempotent.
-- A third permissive owner-update policy ("Users can update their own
-- profile", roles public, no WITH CHECK restriction) survived the first
-- C1 migration and kept the privilege-escalation path open. Drop it; the
-- pinned policy from 20261226170000 is now the only owner-update path.
drop policy if exists "Users can update their own profile" on public.profiles;
