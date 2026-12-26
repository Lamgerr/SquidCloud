-- The v5 upload path creates rows whose encryption_key is the marker
-- 'v5_client_held': the key lives on the device and is never sent, so there is no
-- key material to store. This widens the label allowlist in
-- public.hash_file_encryption_key() by exactly that marker and the v5:<id> family,
-- so a future label cannot drift in silently.
--
-- Everything else is unchanged: raw key material still raises check_violation at the
-- boundary. Mirror of KEY_LABEL_PATTERN in src/lib/e2e-upload-policy.ts.
create or replace function public.hash_file_encryption_key()
returns trigger
language plpgsql
security definer
set search_path to 'public', 'extensions'
as $function$
declare
  v_value text := nullif(btrim(coalesce(new.encryption_key, '')), '');
begin
  if v_value is null then
    new.encryption_key := null;
    new.encryption_key_salt := null;
    return new;
  end if;

  if v_value ~ '^(e2e_v4|v5_client_held|v5:[A-Za-z0-9_-]+|managed_key|byok_encrypted|sha256:[0-9a-f]{64}|v3_(byok|unique|custom)_.+|shaok:.+|v4:[A-Za-z0-9_-]+)$' then
    return new;
  end if;

  raise exception
    'plaintext_key_material_rejected'
    using
      errcode = 'check_violation',
      detail  = format('files.encryption_key carried %s characters that are not a known label', length(v_value)),
      hint    = 'Keep file keys client-side (v4 envelope, v5 vault, or BYOK). See docs/NEXTGEN-BACKEND-BLUEPRINT.md §5.';
end;
$function$;

comment on function public.hash_file_encryption_key() is
  'Label allowlist for files.encryption_key. Raises on raw key material; v5 rows use the marker v5_client_held because their key never leaves the device.';
