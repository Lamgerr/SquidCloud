-- Applied via MCP 2026-12-26 (security audit H2). Idempotent.
-- "Anyone can read admin config" let every authenticated user SELECT all
-- rows of api_admin_config via PostgREST. Admin manage policy remains.
drop policy if exists "Anyone can read admin config" on public.api_admin_config;
