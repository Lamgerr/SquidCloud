-- No plaintext key material in files.encryption_key — enforced, not hashed.
--
-- The previous trigger silently replaced any raw value with a salted SHA-256
-- fingerprint. That made a server-side key look harmless in the database while
-- the upload path still escrowed the real key elsewhere, and it turned
-- files.encryption_key into a key-fingerprint column (1 097 rows at the time of
-- writing). Its severity was invisible precisely because it never failed.
--
-- This version accepts only labels and fingerprints. Anything long enough to be
-- key material raises a check violation before the row is written, so a legacy
-- client that still ships a raw AES key fails loudly at the boundary instead of
-- succeeding into an escrow row.
--
-- Allowed values are mirrored in src/lib/e2e-upload-policy.ts (KEY_LABEL_PATTERN).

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

  if v_value ~ '^(e2e_v4|managed_key|byok_encrypted|sha256:[0-9a-f]{64}|v3_(byok|unique|custom)_.+|shaok:.+|v4:[A-Za-z0-9_-]+)$' then
    return new;
  end if;

  raise exception
    'plaintext_key_material_rejected'
    using
      errcode = 'check_violation',
      detail  = format('files.encryption_key carried %s characters that are not a known label', length(v_value)),
      hint    = 'Keep file keys client-side (v4 envelope or BYOK). See docs/NEXTGEN-BACKEND-BLUEPRINT.md §5.';
end;
$function$;

comment on function public.hash_file_encryption_key() is
  'Label allowlist for files.encryption_key. Raises on raw key material; never hashes a secret into a fingerprint, because a fingerprint is still a durable correlation handle.';

-- Existing fingerprint rows stay until the P2 backfill; this migration only
-- stops new ones from being created by accident.
