-- Reproducible verification queries for docs/NEXTGEN-BACKEND-BLUEPRINT.md §13.
-- Read-only. Run against production with the Supabase MCP `execute_sql` tool or
-- `supabase db query --linked --file docs/sql/nextgen-verification.sql`.
-- Every query returns counts or policy text only: no filenames, no keys, no
-- content, no user identifiers.

-- 1 · posture ---------------------------------------------------------------
select
  (select count(*) from pg_tables t
     where schemaname = 'public'
       and not exists (select 1 from pg_class c
                       join pg_namespace n on n.oid = c.relnamespace
                       where n.nspname = 'public' and c.relname = t.tablename
                         and c.relrowsecurity)) as tables_rls_off,
  (select count(*) from pg_proc p join pg_namespace n on n.oid = p.pronamespace
     where n.nspname = 'public' and p.prosecdef) as definer_fns,
  (select count(*) from pg_proc p join pg_namespace n on n.oid = p.pronamespace
     where n.nspname = 'public' and p.prosecdef
       and coalesce(array_to_string(p.proconfig, ','), '') like '%search_path%') as definer_pinned;

-- 2 · C1: the own-profile UPDATE path must be a pinning policy only ----------
select policyname, permissive, roles::text, qual, with_check
  from pg_policies
 where schemaname = 'public' and tablename = 'profiles' and cmd = 'UPDATE';

-- 3 · H2: admin config must not be readable by every signed-in user ---------
select policyname, cmd, qual
  from pg_policies
 where schemaname = 'public' and tablename = 'api_admin_config';

-- 4 · C3: escrow must trend to zero ----------------------------------------
select count(*) as vault_rows,
       min(created_at) as oldest,
       max(created_at) as newest,
       count(*) filter (where created_at > now() - interval '14 days') as last_14d,
       count(*) filter (where created_at > now() - interval '48 hours') as last_48h
  from public.file_key_vault;

-- 5 · C3/F1: no file may carry a key in the files table --------------------
--    Shape only: length and version, never the value.
select length(encryption_key) as len, count(*) as n,
       count(*) filter (where encryption_key_version >= 4) as v4_plus,
       count(*) filter (where encrypted_key is not null and encrypted_key <> '') as has_wrapped
  from public.files
 where encryption_key is not null and encryption_key <> ''
 group by 1 order by n desc;

-- 6 · F2/H3: plaintext metadata still in tags ------------------------------
select count(*) as files_total,
       count(*) filter (where tags is not null and array_length(tags, 1) > 0) as with_tags
  from public.files;

-- 7 · F4/M6: registry coverage ---------------------------------------------
select count(*) as registry_rows,
       count(*) filter (where required_auth_level in ('any', 'none')) as anonymous_rows
  from public.kza_prel_registry;

-- 8 · new uploads must not write a key or an escrow row --------------------
--    Run twice, a day apart: both numbers must be 0.
select count(*) filter (where created_at > now() - interval '24 hours') as new_files_24h,
       count(*) filter (where created_at > now() - interval '24 hours'
                          and encryption_key is not null and encryption_key <> '')
         as new_with_key
  from public.files;

-- Targets, from the blueprint's P2:
--   tables_rls_off = 0 · definer_pinned = definer_fns · profiles UPDATE = 1 pinning row
--   vault_rows → 0 · files with encryption_key → 0 · new_with_key = 0 every day
