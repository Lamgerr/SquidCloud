/**
 * In-memory vault key session. The derived vault key never leaves this module's
 * closure — no localStorage/sessionStorage/IndexedDB. Lock drops it immediately.
 */
import { supabase } from '@/integrations/supabase/client';
import { appendKtl } from './zk/ktl';

const enc = new TextEncoder();
const ITER = 310_000;
const ITER_V2 = 600_000;
let key: CryptoKey | null = null;
let keyRaw: Uint8Array | null = null;   // retained only while unlocked, so a passkey can wrap it
let fallbackKey: CryptoKey | null = null; // legacy-derivation key, decrypt-only
let owner: string | null = null;

const toB64 = (b: Uint8Array): string => {
  let s = ''; for (let i = 0; i < b.length; i++) s += String.fromCharCode(b[i]); return btoa(s);
};
const fromB64 = (s: string): Uint8Array => {
  const raw = atob(s); const out = new Uint8Array(raw.length);
  for (let i = 0; i < raw.length; i++) out[i] = raw.charCodeAt(i); return out;
};

export const isVaultUnlocked = (): boolean => key !== null;
export const vaultOwner = (): string | null => owner;

async function importVaultKey(raw: Uint8Array, userId: string): Promise<void> {
  key = await crypto.subtle.importKey('raw', raw as any, { name: 'AES-GCM', length: 256 }, false, ['encrypt', 'decrypt']);
  keyRaw = new Uint8Array(raw);
  owner = userId;
}

async function deriveVaultKey(password: string, saltBytes: Uint8Array, iterations: number): Promise<Uint8Array> {
  const material = await crypto.subtle.importKey('raw', enc.encode(password), 'PBKDF2', false, ['deriveBits']);
  const bits = await crypto.subtle.deriveBits(
    { name: 'PBKDF2', salt: saltBytes as any, iterations, hash: 'SHA-256' },
    material, 256,
  );
  return new Uint8Array(bits);
}

/** Derive the vault key from the user's vault password after successful verification.
 *  New derivations use a random per-user salt stored in encryption settings
 *  @600k (v2, provisioned on first unlock); the legacy deterministic-salt
 *  key is retained decrypt-only so existing vault files stay readable. */
export async function unlockVault(password: string, userId: string): Promise<void> {
  const legacyBits = await deriveVaultKey(password, enc.encode(`squidcloud-vault|${userId}`), ITER);
  let settings: Record<string, any> = {};
  try {
    const { data } = await supabase.from('user_encryption_settings').select('settings').eq('user_id', userId).maybeSingle();
    settings = (data?.settings as Record<string, any>) || {};
  } catch { /* settings unreadable: legacy-only unlock */ }
  let primaryBits = legacyBits;
  const storedSalt = typeof settings.vault_kdf_salt === 'string' && settings.vault_kdf_salt ? settings.vault_kdf_salt : null;
  if (storedSalt) {
    primaryBits = await deriveVaultKey(password, fromB64(storedSalt), ITER_V2);
  } else {
    try {
      const saltB64 = toB64(crypto.getRandomValues(new Uint8Array(16)));
      const upgraded = { ...settings, vault_kdf_salt: saltB64, vault_kdf_iterations: ITER_V2, vault_kdf_version: 2 };
      const { error } = await supabase.from('user_encryption_settings')
        .upsert({ user_id: userId, settings: upgraded }, { onConflict: 'user_id' });
      if (!error) primaryBits = await deriveVaultKey(password, fromB64(saltB64), ITER_V2);
    } catch { /* keep legacy primary */ }
  }
  await importVaultKey(primaryBits, userId);
  fallbackKey = primaryBits === legacyBits
    ? null
    : await crypto.subtle.importKey('raw', legacyBits as any, { name: 'AES-GCM', length: 256 }, false, ['decrypt']);
}

/** Restore a vault key that was unwrapped from a passkey. */
export async function unlockVaultWithRaw(raw: Uint8Array, userId: string): Promise<void> {
  if (raw.length !== 32) throw new Error('Invalid vault key');
  fallbackKey = null;
  await importVaultKey(raw, userId);
}

/** Copy of the unlocked vault key, for wrapping with a passkey. Null when locked. */
export function getVaultKeyRaw(): Uint8Array | null {
  return keyRaw ? new Uint8Array(keyRaw) : null;
}

export function lockVault(): void {
  key = null;
  fallbackKey = null;
  if (keyRaw) keyRaw.fill(0);
  keyRaw = null;
  owner = null;
}

/** AAD binds user + per-file salt (the DB file id does not exist at encrypt time). */
const aad = (userId: string, saltB64: string) => enc.encode(`sq-vault-v1|${userId}|${saltB64}`);

export async function encryptVaultBytes(plain: ArrayBuffer, userId: string): Promise<{
  ciphertext: ArrayBuffer; salt: string; iv: string;
}> {
  if (!key) throw new Error('Vault is locked');
  const salt = crypto.getRandomValues(new Uint8Array(16));
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const saltB64 = toB64(salt);
  const ciphertext = await crypto.subtle.encrypt(
    { name: 'AES-GCM', iv: iv as any, additionalData: aad(userId, saltB64) as any },
    key, plain,
  );
  return { ciphertext, salt: saltB64, iv: toB64(iv) };
}

export async function decryptVaultBytes(
  ciphertext: ArrayBuffer, userId: string, saltB64: string, ivB64: string,
): Promise<ArrayBuffer> {
  if (!key) throw new Error('Vault is locked');
  try {
    return await crypto.subtle.decrypt(
      { name: 'AES-GCM', iv: fromB64(ivB64) as any, additionalData: aad(userId, saltB64) as any },
      key, ciphertext,
    );
  } catch (err) {
    if (!fallbackKey) throw err;
    return crypto.subtle.decrypt(
      { name: 'AES-GCM', iv: fromB64(ivB64) as any, additionalData: aad(userId, saltB64) as any },
      fallbackKey, ciphertext,
    );
  }
}

/** Persist the metadata needed to decrypt a vault file later. */
export async function saveVaultFileMeta(fileId: string, userId: string, salt: string, iv: string): Promise<void> {
  const { error } = await supabase.from('zk_files').insert({
    file_id: fileId, user_id: userId, file_salt: salt, iv, version: 1,
  });
  if (error) throw error;
  await appendKtl(userId, 'vault.file.encrypted', { file_id: fileId, version: 1 }).catch(() => {});
}

/** Returns null for legacy vault files (no metadata) — caller keeps old behavior. */
export async function getVaultFileMeta(fileId: string): Promise<{ salt: string; iv: string } | null> {
  const { data, error } = await supabase.from('zk_files')
    .select('file_salt, iv').eq('file_id', fileId).order('version', { ascending: false }).limit(1).maybeSingle();
  if (error || !data?.file_salt || !data?.iv) return null;
  return { salt: data.file_salt, iv: data.iv };
}

/** Delete metadata = crypto-shredding of an encrypted vault file. */
export async function shredVaultFile(fileId: string): Promise<void> {
  const { data: { user } } = await supabase.auth.getUser();
  const { error } = await supabase.from('zk_files').delete().eq('file_id', fileId);
  if (error) throw error;
  if (user) await appendKtl(user.id, 'vault.file.shredded', { file_id: fileId }).catch(() => {});
}
