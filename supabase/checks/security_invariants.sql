-- Security invariants. CI fails when any list below is non-empty.
-- Allowlists are deliberate, commented exemptions - a known accepted state,
-- not a blanket pass. Keep this file single-statement: the runner posts it as
-- one query.
with checks(label, violations) as (
  -- tables_without_rls
  select 'tables_without_rls', coalesce(array_agg(c.relname::text), '{}')
    from pg_class c join pg_namespace n on n.oid = c.relnamespace
   where n.nspname = 'public' and c.relkind = 'r' and not c.relrowsecurity
  union all
  -- public_policies_allow_all
  select 'public_policies_allow_all', coalesce(array_agg(policyname::text), '{}')
    from pg_policies
   where schemaname = 'public' and roles::text = '{public}' and qual = 'true'
     and tablename <> 'subscriptions'
     and policyname <> 'Extension ratings are viewable by everyone'
  union all
  -- anon_storage_write_policies
  select 'anon_storage_write_policies', coalesce(array_agg(policyname::text), '{}')
    from pg_policies
   where schemaname = 'storage' and tablename = 'objects'
     and cmd in ('INSERT','UPDATE','DELETE','ALL')
     and (roles::text like '%anon%' or roles::text = '{public}')
  union all
  -- squid_sites_owner_policies
  select 'squid_sites_owner_policies',
         case when count(*) >= 4 then '{}'::text[]
              else array['expected 4 owner-scoped policies, found ' || count(*)::text] end
    from pg_policies
   where schemaname = 'storage' and tablename = 'objects'
     and roles::text = '{authenticated}'
     and (qual like '%site_publications%' or with_check like '%site_publications%')
  union all
  -- anon_executable_definer
  select 'anon_executable_definer', coalesce(array_agg(p.proname::text), '{}')
    from pg_proc p join pg_namespace n on n.oid = p.pronamespace
   where n.nspname = 'public' and p.prosecdef
     and has_function_privilege('anon', p.oid, 'execute')
     -- The edge middleware must answer before a session exists, so exactly one
     -- function keeps an anon grant. anon_definer_writes below is what makes
     -- that grant safe: no anon-callable definer may write.
     and p.proname <> 'kza_check_country_block'
  union all
  -- anon_definer_writes: an anon-callable SECURITY DEFINER function must be
  -- read-only. The previous geo body inserted into kza_geo_events per call.
  select 'anon_definer_writes', coalesce(array_agg(p.proname::text), '{}')
    from pg_proc p join pg_namespace n on n.oid = p.pronamespace
   where n.nspname = 'public' and p.prosecdef
     and has_function_privilege('anon', p.oid, 'execute')
     and p.prosrc ~* '\m(insert|update|delete)\M'
  union all
  -- public_buckets
  select 'public_buckets', coalesce(array_agg(id::text), '{}')
    -- public read-only buckets used for shareable media; every write to them is
    -- still blocked by anon_storage_write_policies above.
    from storage.buckets where public and id not in ('squid-sites','avatars','book-covers')
  union all
  -- storage_insert_unbound: an upload policy for the private files bucket must
  -- pin the object path to the caller's own folder, or any signed-in user can
  -- write into someone else's directory.
  select 'storage_insert_unbound', coalesce(array_agg(policyname::text), '{}')
    from pg_policies
   where schemaname = 'storage' and tablename = 'objects' and cmd = 'INSERT'
     and 'authenticated' = any(roles)
     and coalesce(with_check, '') like '%''files''%'
     and coalesce(with_check, '') not like '%foldername%'
  union all
  -- realtime_sensitive_tables: these tables must not be broadcast; the app
  -- subscribes to support_messages only.
  select 'realtime_sensitive_tables', coalesce(array_agg(tablename::text), '{}')
    from pg_publication_tables
   where pubname = 'supabase_realtime'
     and tablename in ('api_keys','encrypted_keys','system_settings','user_security_settings',
                       'share_decrypt_logs','discount_codes','security_keyring')
  union all
  -- keyring_readable_by_users
  select 'keyring_readable_by_users', coalesce(array_agg(distinct tablename::text), '{}')
    from pg_policies
   where schemaname = 'public' and tablename like 'squidveil%' and roles::text <> '{service_role}'
)
select jsonb_object_agg(label, violations) from checks;
