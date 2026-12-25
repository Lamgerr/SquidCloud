/** Server-side vault verifiers for the signed-in user.
 *
 *  A brand-new account has neither a wrapped master key nor a passphrase
 *  hash, so there is nothing to unlock — the UI has to offer *creation*
 *  instead, or the user is asked for a password they never set. */
import { supabase } from '@/integrations/supabase/client';

export interface VaultMeta {
  encryptedMasterKey: string | null;
  kdfSalt: string | null;
  kdfIterations: number;
  accountKeyHash: string | null;
  accountKeySalt: string | null;
  /** True when at least one verifier exists and a password can be checked. */
  exists: boolean;
}

const str = (v: unknown): string | null => (typeof v === 'string' && v ? v : null);

async function vaultOp(op: string): Promise<Record<string, unknown>> {
  const { data: { session } } = await supabase.auth.getSession();
  if (!session) return {};
  try {
    const res = await fetch('/api/internal/vault', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${session.access_token}` },
      body: JSON.stringify({ op }),
    });
    if (!res.ok) return {};
    return (await res.json()) as Record<string, unknown>;
  } catch {
    return {};
  }
}

export async function getVaultMeta(): Promise<VaultMeta> {
  const [master, pass] = await Promise.all([vaultOp('vault-master-meta'), vaultOp('vault-pass-meta')]);
  const encryptedMasterKey = str(master.encrypted_master_key);
  const kdfSalt = str(master.kdf_salt);
  const accountKeyHash = str(pass.account_key_hash);
  const accountKeySalt = str(pass.account_key_salt);
  return {
    encryptedMasterKey,
    kdfSalt,
    kdfIterations: Number(master.kdf_iterations) || 100000,
    accountKeyHash,
    accountKeySalt,
    exists: Boolean((encryptedMasterKey && kdfSalt) || (accountKeyHash && accountKeySalt)),
  };
}
