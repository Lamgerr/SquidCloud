/** First-run vault creation.
 *
 *  Writes the verifier the unlock dialog checks first (a master key wrapped
 *  with a password-derived key), then opens the session so the upload that
 *  triggered this can continue without a second prompt. */
import { initializeMasterKey } from '@/services/secure-key-manager';
import { base64ToArrayBuffer, deriveKeyFromPassword, unwrapKey } from '@/lib/key-derivation';
import { setV4Master } from './e2e-v4-session';
import { exportMasterKey } from './vault-master';
import { unlockVault } from './zk-vault-session';
import { getVaultMeta } from './vault-state';

export const MIN_MASTER_PASSWORD = 8;

export async function createVault(password: string, userId: string): Promise<void> {
  if (password.length < MIN_MASTER_PASSWORD) {
    throw new Error(`Master password must be at least ${MIN_MASTER_PASSWORD} characters`);
  }
  await initializeMasterKey(password);

  const meta = await getVaultMeta();
  if (meta.encryptedMasterKey && meta.kdfSalt) {
    const [wrapped, iv] = String(meta.encryptedMasterKey).split(':');
    const { key: passwordKey } = await deriveKeyFromPassword(
      password, base64ToArrayBuffer(meta.kdfSalt), meta.kdfIterations,
    );
    const masterKey = await unwrapKey(wrapped, iv, passwordKey);
    setV4Master(await exportMasterKey(masterKey));
  }

  await unlockVault(password, userId);
}
