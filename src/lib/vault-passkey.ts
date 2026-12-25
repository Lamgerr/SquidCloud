/**
 * Vault passkeys (WebAuthn + PRF).
 *
 * A passkey unlocks the vault by *wrapping the vault keys*, not by replacing
 * them: the authenticator derives a 32-byte secret through the PRF extension,
 * we stretch that into a key-encryption key, and that KEK seals a small payload
 * holding the vault master key and the legacy vault key. Nothing secret leaves
 * the device and no server-side schema change is needed — the wrapped payload
 * is stored in `user_encryption_settings.settings.vault`.
 *
 * The password path keeps working exactly as before, so a user who loses the
 * authenticator (or a browser without PRF) is never locked out.
 */
import { supabase } from '@/integrations/supabase/client';
import { getV4Master, setV4Master } from './e2e-v4-session';
import { getVaultKeyRaw, unlockVaultWithRaw } from './zk-vault-session';

const RP_NAME = 'SquidCloud';
const SETTINGS_ROW = 'vault';
const PRF_INFO = 'squidcloud-vault-passkey|v1';

export interface StoredVaultPasskey {
  id: string;
  credentialId: string;      // base64url
  prfSalt: string;           // base64, same for every passkey of a user
  wrapped: string;           // base64 AES-GCM ciphertext
  iv: string;                // base64
  label: string;
  createdAt: string;
  lastUsedAt?: string;
}

export interface VaultPasskeySettings {
  passkeys: StoredVaultPasskey[];
  /** Bumped when the payload format changes. */
  version: number;
}

const enc = new TextEncoder();

const b64 = (bytes: Uint8Array): string => {
  let s = '';
  for (let i = 0; i < bytes.length; i++) s += String.fromCharCode(bytes[i]);
  return btoa(s);
};
const b64url = (bytes: Uint8Array): string => b64(bytes).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
const unb64 = (s: string): Uint8Array => {
  const raw = atob(s);
  const out = new Uint8Array(raw.length);
  for (let i = 0; i < raw.length; i++) out[i] = raw.charCodeAt(i);
  return out;
};
const unb64url = (s: string): Uint8Array => unb64(s.replace(/-/g, '+').replace(/_/g, '/') + '='.repeat((4 - (s.length % 4)) % 4));

/* ── Capability ───────────────────────────────────────────── */

export function passkeySupported(): boolean {
  return typeof window !== 'undefined'
    && typeof window.PublicKeyCredential !== 'undefined'
    && typeof navigator?.credentials?.create === 'function';
}

/** Platform authenticator present (Touch ID, Windows Hello, Android biometrics). */
export async function hasPlatformAuthenticator(): Promise<boolean> {
  if (!passkeySupported()) return false;
  try {
    return await (window.PublicKeyCredential as any).isUserVerifyingPlatformAuthenticatorAvailable();
  } catch {
    return false;
  }
}

/** PRF is what makes a passkey able to derive a key. Not every authenticator has it. */
export async function prfSupported(): Promise<boolean> {
  if (!passkeySupported()) return false;
  const caps = (window.PublicKeyCredential as any).getClientCapabilities;
  if (typeof caps !== 'function') return true;   // pre-capabilities browsers: discover on enroll
  try {
    const c = await caps.call(window.PublicKeyCredential);
    return c?.extensions?.includes('prf') ?? true;
  } catch {
    return true;
  }
}

/* ── Key wrapping ─────────────────────────────────────────── */

async function kekFromPrf(prfOutput: Uint8Array, userId: string): Promise<CryptoKey> {
  const base = await crypto.subtle.importKey('raw', prfOutput as any, 'HKDF', false, ['deriveKey']);
  return crypto.subtle.deriveKey(
    {
      name: 'HKDF',
      hash: 'SHA-256',
      salt: enc.encode(`sq-passkey|${userId}`) as any,
      info: enc.encode(PRF_INFO) as any,
    },
    base,
    { name: 'AES-GCM', length: 256 },
    false,
    ['encrypt', 'decrypt'],
  );
}

interface VaultPayload {
  v: 1;
  master: string | null;   // base64 vault master key (v4 files)
  vault: string | null;    // base64 legacy vault key (pre-v4 vault files)
}

/* ── Storage ──────────────────────────────────────────────── */

async function readSettings(): Promise<Record<string, any>> {
  const { data: { user } } = await supabase.auth.getUser();
  if (!user) throw new Error('Sign in to manage vault passkeys');
  const { data } = await supabase
    .from('user_encryption_settings')
    .select('settings')
    .eq('user_id', user.id)
    .maybeSingle();
  const settings = (data?.settings as Record<string, any>) || {};
  return settings;
}

async function writeVaultSettings(patch: Partial<VaultPasskeySettings>): Promise<void> {
  const { data: { user } } = await supabase.auth.getUser();
  if (!user) throw new Error('Sign in to manage vault passkeys');
  const settings = await readSettings();
  const vault = { version: 1, passkeys: [], ...(settings[SETTINGS_ROW] || {}), ...patch };
  const next = { ...settings, [SETTINGS_ROW]: vault };
  const { error } = await supabase
    .from('user_encryption_settings')
    .upsert({ user_id: user.id, settings: next }, { onConflict: 'user_id' });
  if (error) throw new Error(`Could not save passkey: ${error.message}`);
}

export async function listVaultPasskeys(): Promise<StoredVaultPasskey[]> {
  const settings = await readSettings();
  const passkeys = settings?.[SETTINGS_ROW]?.passkeys;
  return Array.isArray(passkeys) ? (passkeys as StoredVaultPasskey[]) : [];
}

export async function removeVaultPasskey(id: string): Promise<void> {
  const passkeys = await listVaultPasskeys();
  await writeVaultSettings({ passkeys: passkeys.filter(p => p.id !== id) });
}

/* ── Enrolment ────────────────────────────────────────────── */

function relyingPartyId(): string {
  return window.location.hostname;
}

/**
 * Register a passkey for the currently unlocked vault.
 * Requires an unlocked vault: the payload we wrap is the live key material.
 */
export async function enrolVaultPasskey(label: string): Promise<StoredVaultPasskey> {
  if (!passkeySupported()) throw new Error('This browser cannot create passkeys');
  const master = getV4Master();
  const vault = getVaultKeyRaw();
  if (!master && !vault) throw new Error('Unlock the vault with your password first');

  const { data: { user } } = await supabase.auth.getUser();
  if (!user) throw new Error('Sign in to add a passkey');

  const existing = await listVaultPasskeys();
  // One PRF salt per user: `get()` then evaluates it for whichever credential
  // the user picks, so unlock never needs to know the credential up front.
  const prfSalt = existing[0]?.prfSalt ?? b64(crypto.getRandomValues(new Uint8Array(32)));

  const credential = await navigator.credentials.create({
    publicKey: {
      rp: { id: relyingPartyId(), name: RP_NAME },
      user: {
        id: enc.encode(user.id) as any,
        name: user.email || user.id,
        displayName: user.email || 'SquidCloud user',
      },
      challenge: crypto.getRandomValues(new Uint8Array(32)) as any,
      pubKeyCredParams: [{ type: 'public-key', alg: -7 }, { type: 'public-key', alg: -257 }],
      authenticatorSelection: { userVerification: 'required', residentKey: 'preferred' },
      timeout: 60_000,
      attestation: 'none',
      extensions: { prf: { eval: { first: unb64(prfSalt) as any } } } as any,
    },
  }) as PublicKeyCredential | null;
  if (!credential) throw new Error('Passkey creation was cancelled');

  const ext: any = credential.getExtensionResults?.() || {};
  if (ext.prf && ext.prf.enabled === false) {
    throw new Error('This authenticator does not support secure key derivation (PRF)');
  }

  // create() rarely returns the PRF output; a same-device assertion does.
  const prfOutput = await assertPrf(credential.rawId, prfSalt);
  const kek = await kekFromPrf(prfOutput, user.id);

  const payload: VaultPayload = {
    v: 1,
    master: master ? b64(master) : null,
    vault: vault ? b64(vault) : null,
  };
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const wrapped = await crypto.subtle.encrypt(
    { name: 'AES-GCM', iv: iv as any },
    kek,
    enc.encode(JSON.stringify(payload)) as any,
  );

  const record: StoredVaultPasskey = {
    id: crypto.randomUUID(),
    credentialId: b64url(new Uint8Array(credential.rawId)),
    prfSalt,
    wrapped: b64(new Uint8Array(wrapped)),
    iv: b64(iv),
    label: label.trim() || describeAuthenticator(credential) || 'Passkey',
    createdAt: new Date().toISOString(),
  };
  await writeVaultSettings({ passkeys: [...existing, record] });
  return record;
}

function describeAuthenticator(credential: PublicKeyCredential): string {
  const transports = (credential.response as any)?.getTransports?.() as string[] | undefined;
  if (!transports?.length) return '';
  if (transports.includes('internal')) return 'This device';
  if (transports.includes('hybrid')) return 'Phone or tablet';
  if (transports.includes('usb')) return 'Security key';
  return '';
}

async function assertPrf(credentialId: ArrayBuffer, prfSaltB64: string): Promise<Uint8Array> {
  const assertion = await navigator.credentials.get({
    publicKey: {
      challenge: crypto.getRandomValues(new Uint8Array(32)) as any,
      allowCredentials: [{ type: 'public-key', id: credentialId }],
      userVerification: 'required',
      timeout: 60_000,
      extensions: { prf: { eval: { first: unb64(prfSaltB64) as any } } } as any,
    },
  }) as PublicKeyCredential | null;
  const ext: any = assertion?.getExtensionResults?.() || {};
  const first = ext?.prf?.results?.first;
  if (!first) throw new Error('This authenticator did not return a PRF secret');
  return new Uint8Array(first);
}

/* ── Unlock ───────────────────────────────────────────────── */

/** Unlock the vault with a passkey. Returns false when none is enrolled. */
export async function unlockVaultWithPasskey(): Promise<boolean> {
  if (!passkeySupported()) return false;
  const passkeys = await listVaultPasskeys();
  if (!passkeys.length) return false;

  const { data: { user } } = await supabase.auth.getUser();
  if (!user) throw new Error('Sign in to unlock your vault');

  const prfSalt = passkeys[0].prfSalt;
  const assertion = await navigator.credentials.get({
    publicKey: {
      challenge: crypto.getRandomValues(new Uint8Array(32)) as any,
      allowCredentials: passkeys.map(p => ({ type: 'public-key' as const, id: unb64url(p.credentialId) as any })),
      userVerification: 'required',
      timeout: 60_000,
      extensions: { prf: { eval: { first: unb64(prfSalt) as any } } } as any,
    },
  }) as PublicKeyCredential | null;
  if (!assertion) throw new Error('Passkey prompt was cancelled');

  const usedId = b64url(new Uint8Array(assertion.rawId));
  const record = passkeys.find(p => p.credentialId === usedId) || passkeys[0];

  const ext: any = assertion.getExtensionResults?.() || {};
  const prfOutput = ext?.prf?.results?.first;
  if (!prfOutput) throw new Error('This authenticator did not return a PRF secret');

  const kek = await kekFromPrf(new Uint8Array(prfOutput), user.id);
  let plain: ArrayBuffer;
  try {
    plain = await crypto.subtle.decrypt(
      { name: 'AES-GCM', iv: unb64(record.iv) as any },
      kek,
      unb64(record.wrapped) as any,
    );
  } catch {
    throw new Error('This passkey cannot unlock the vault on this account');
  }

  const payload = JSON.parse(new TextDecoder().decode(plain)) as VaultPayload;
  if (payload.master) setV4Master(unb64(payload.master));
  if (payload.vault) await unlockVaultWithRaw(unb64(payload.vault), user.id);

  const passkeysNext = passkeys.map(p =>
    p.id === record.id ? { ...p, lastUsedAt: new Date().toISOString() } : p,
  );
  await writeVaultSettings({ passkeys: passkeysNext }).catch(() => {});
  return true;
}

/** True when at least one passkey is enrolled — cheap check for the unlock UI. */
export async function hasVaultPasskey(): Promise<boolean> {
  try {
    return (await listVaultPasskeys()).length > 0;
  } catch {
    return false;
  }
}
