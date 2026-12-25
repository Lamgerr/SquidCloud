import React, { useEffect, useState } from 'react';
import { AnimatePresence, motion } from 'framer-motion';
import { Fingerprint, Lock, Shield } from '@/lib/icon-map';
import { unlockVault } from '@/lib/zk-vault-session';
import { hasVaultPasskey, passkeySupported, unlockVaultWithPasskey } from '@/lib/vault-passkey';
import { verifyVaultPassword } from '@/lib/zk-vault-verify';
import { verifyKeyHash, base64ToArrayBuffer } from '@/services/byok-encryption';
import { deriveKeyFromPassword, unwrapKey } from '@/lib/key-derivation';
import { setV4Master } from '@/lib/e2e-v4-session';
import { exportMasterKey } from '@/lib/vault-master';
import { supabase } from '@/integrations/supabase/client';
import { useShake } from '@/hooks/use-shake';

interface Props {
  open: boolean;
  userId: string;
  onClose: () => void;
  onUnlocked?: () => void;
  reason?: string;
}

export default function VaultUnlockDialog({ open, userId, onClose, onUnlocked, reason }: Props) {
  const [password, setPassword] = useState('');
  const [busy, setBusy] = useState<'passkey' | 'password' | null>(null);
  const [error, setError] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [passkeyReady, setPasskeyReady] = useState(false);
  const { trigger: shake, shakeClass } = useShake();

  useEffect(() => {
    if (!open) return;
    let alive = true;
    setError(''); setPassword(''); setBusy(null); setShowPassword(false);
    (async () => {
      const ready = passkeySupported() && await hasVaultPasskey();
      if (alive) { setPasskeyReady(ready); setShowPassword(!ready); }
    })();
    return () => { alive = false; };
  }, [open]);

  const finish = () => { setPassword(''); onUnlocked?.(); onClose(); };

  const unlockWithPasskey = async () => {
    setBusy('passkey'); setError('');
    try {
      const ok = await unlockVaultWithPasskey();
      if (!ok) { setShowPassword(true); throw new Error('No passkey is enrolled for this account'); }
      finish();
    } catch (e: any) {
      const msg = String(e?.message || '');
      setError(/cancel|abort|not allowed/i.test(msg) ? 'Passkey prompt was cancelled' : (msg || 'Could not unlock with this passkey'));
      shake();
    } finally { setBusy(null); }
  };

  const submit = async () => {
    if (!password) return;
    setBusy('password'); setError('');
    try {
      // The real vault passphrase is the BYOK account key passphrase stored
      // in user_encryption_settings (Argon2 hash). `vaults` is a legacy table.
      const { data: { session } } = await supabase.auth.getSession();
      if (!session) throw new Error('Not signed in');
      const post = async (op: string) => {
        const r = await fetch('/api/internal/vault', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${session.access_token}` },
          body: JSON.stringify({ op }),
        });
        if (!r.ok) throw new Error(`Vault verification failed (${r.status})`);
        return r.json();
      };

      let ok = false;
      // 1. Real vault: master key wrapped with a password-derived key.
      const master = await post('vault-master-meta');
      if (master.encrypted_master_key && master.kdf_salt) {
        try {
          const [wrapped, iv] = String(master.encrypted_master_key).split(':');
          const { key: passwordKey } = await deriveKeyFromPassword(
            password, base64ToArrayBuffer(master.kdf_salt), Number(master.kdf_iterations) || 100000,
          );
          const masterKey = await unwrapKey(wrapped, iv, passwordKey);
          setV4Master(await exportMasterKey(masterKey));
          ok = true;
        } catch { ok = false; }
      }
      // 2. BYOK account-key hash fallback.
      if (!ok) {
        const meta = await post('vault-pass-meta');
        if (meta.account_key_hash && meta.account_key_salt) {
          ok = await verifyKeyHash(password, base64ToArrayBuffer(meta.account_key_salt), meta.account_key_hash);
        }
      }
      // 3. Legacy vaults table fallback.
      if (!ok) ok = await verifyVaultPassword(userId, password);
      if (!ok) throw new Error('Incorrect vault password');
      await unlockVault(password, userId);
      finish();
    } catch (e: any) {
      shake();
      setError(String(e?.message || '').includes('Incorrect') ? 'Incorrect vault password' : 'Could not unlock the vault');
    } finally { setBusy(null); }
  };

  return (
    <AnimatePresence>
      {open && (
        <motion.div className="vu-root" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }}>
          <motion.div className={`vu-card vu-glass ${shakeClass}`}
            initial={{ opacity: 0, scale: 0.9, y: 16 }} animate={{ opacity: 1, scale: 1, y: 0 }}
            exit={{ opacity: 0, scale: 0.94, y: 8 }} transition={{ type: 'spring', stiffness: 420, damping: 28 }}>
            <div className="vu-ico">{passkeyReady && !showPassword ? <Fingerprint size={20} /> : <Lock size={20} />}</div>
            <h2>Unlock your vault</h2>
            <p>{reason || 'This file is encrypted. Unlock the vault to continue.'}</p>

            {passkeyReady && !showPassword && (
              <>
                <button className="vu-passkey" onClick={unlockWithPasskey} disabled={busy !== null}>
                  <Fingerprint size={17} />
                  <span>{busy === 'passkey' ? 'Waiting for your passkey…' : 'Unlock with passkey'}</span>
                </button>
                {error && <span className="vu-err">{error}</span>}
                <button className="vu-link" onClick={() => { setShowPassword(true); setError(''); }} disabled={busy !== null}>
                  Use vault password instead
                </button>
              </>
            )}

            {showPassword && (
              <>
                <input type="password" value={password} autoFocus placeholder="Vault password"
                  onChange={e => setPassword(e.target.value)} onKeyDown={e => e.key === 'Enter' && submit()} />
                {error && <span className="vu-err">{error}</span>}
                <div className="vu-actions">
                  <button onClick={onClose}>Cancel</button>
                  <button className="vu-primary" onClick={submit} disabled={busy !== null || !password}>
                    {busy === 'password' ? 'Unlocking…' : 'Unlock'}
                  </button>
                </div>
                {passkeyReady && (
                  <button className="vu-link" onClick={() => { setShowPassword(false); setError(''); }} disabled={busy !== null}>
                    Use a passkey instead
                  </button>
                )}
              </>
            )}

            <span className="vu-foot"><Shield size={12} /> Keys stay on this device</span>
          </motion.div>
          <style>{CSS}</style>
        </motion.div>
      )}
    </AnimatePresence>
  );
}

const CSS = `
.vu-root{position:fixed;inset:0;z-index:2147483600;display:grid;place-items:center;
  background:rgba(3,4,3,.76);backdrop-filter:blur(8px);padding:20px}
.vu-card{width:min(380px,100%);border-radius:22px;padding:26px;display:grid;justify-items:center;gap:10px;text-align:center;
  color:var(--sa-text,#e8e7e1);font-family:var(--sa-f,-apple-system,system-ui,sans-serif)}
.vu-glass{background:linear-gradient(180deg,var(--sa-bg-4,#1b201d),var(--sa-bg-2,#0e1110));
  border:1px solid var(--sa-line,#1f2221);
  box-shadow:inset 0 1px 0 rgba(232,231,225,.07),0 30px 70px -24px rgba(0,0,0,.95)}
.vu-ico{width:44px;height:44px;display:grid;place-items:center;border-radius:14px;
  border:1px solid var(--sa-line,#1f2221);background:var(--sa-bg-3,#141816);color:var(--sa-text,#e8e7e1)}
.vu-card h2{margin:0;font-size:18px;font-weight:500;letter-spacing:-.02em}
.vu-card p{margin:0;font-size:13px;line-height:1.5;color:var(--sa-mute,#8d8f89)}
.vu-card input{width:100%;height:46px;padding:0 14px;margin-top:6px;border:1px solid var(--sa-line,#1f2221);
  border-radius:999px;background:var(--sa-bg,#090b0a);color:var(--sa-text,#e8e7e1);outline:none;font:400 14px/1 inherit}
.vu-card input:focus{border-color:var(--sa-text,#e8e7e1)}
.vu-passkey{width:100%;height:46px;margin-top:6px;display:inline-flex;align-items:center;justify-content:center;gap:9px;
  border:1px solid rgba(232,231,225,.18);border-radius:999px;cursor:pointer;font-size:13.5px;font-weight:500;
  color:#0b0c0b;background:#e8e7e1;transition:transform .16s ease,background .16s ease}
.vu-passkey:hover{background:#f4f3ee}
.vu-passkey:active{transform:scale(.985)}
.vu-passkey:disabled{opacity:.6;cursor:default}
.vu-link{border:0;background:none;color:var(--sa-mute,#8d8f89);font-size:12px;cursor:pointer;padding:2px 4px;
  text-decoration:underline;text-underline-offset:3px;text-decoration-color:rgba(232,231,225,.22)}
.vu-link:hover{color:var(--sa-text,#e8e7e1)}
.vu-link:disabled{opacity:.5;cursor:default}
.vu-err{font-size:12px;color:#e8a0a0}
.vu-actions{display:flex;gap:8px;width:100%;margin-top:8px}
.vu-actions button{flex:1;height:40px;border:1px solid var(--sa-line,#1f2221);border-radius:999px;
  background:transparent;color:var(--sa-mute,#8d8f89);cursor:pointer;font-size:13px;transition:color .18s,background .18s}
.vu-actions button:hover{color:var(--sa-text,#e8e7e1);background:var(--sa-bg-3,#141816)}
.vu-actions .vu-primary{background:linear-gradient(180deg,var(--sa-bg-4,#1b201d),var(--sa-bg-3,#141816));
  color:var(--sa-text,#e8e7e1);box-shadow:inset 0 1px 0 rgba(232,231,225,.07)}
.vu-actions button:disabled{opacity:.4}
.vu-foot{display:inline-flex;align-items:center;gap:6px;font-size:10px;color:var(--sa-dim,#62655f);margin-top:4px}
`;
