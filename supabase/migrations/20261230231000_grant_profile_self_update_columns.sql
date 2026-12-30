-- Policies already restrict writes to auth.uid() = id, but the table-level
-- UPDATE grant was missing, so every profile save returned 403. Grant only the
-- columns the app actually edits; subscription/role/MFA columns stay closed.
grant update (full_name, display_name, repo_count, onboarding_complete)
  on public.profiles to authenticated;
