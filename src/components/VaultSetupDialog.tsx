import React, { useEffect, useState } from 'react';
import { AnimatePresence, motion } from 'framer-motion';
import { KeyRound, Shield } from '@/lib/icon-map';
import { createVault, MIN_MASTER_PASSWORD } from '@/lib/vault-setup';
import { useShake } from '@/hooks/use-shake';
import { VAULT_DIALOG_CSS } from './vault-dialog-css';

interface Props {
  open: boolean;
  userId: string;
  onClose: () => void;
  onCreated: () => void;
  reason?: string;
}

/** First-run counterpart to VaultUnlockDialog: new accounts have no verifier
 *  yet, so they choose the master password instead of being asked for one. */
export default function VaultSetupDialog({ open, userId, onClose, onCreated, reason }: Props) {
  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const { trigger: shake, shakeClass } = useShake();

  useEffect(() => {
    if (!open) return;
    setPassword(''); setConfirm(''); setBusy(false); setError('');
  }, [open]);

  const tooShort = password.length > 0 && password.length < MIN_MASTER_PASSWORD;
  const mismatch = confirm.length > 0 && password !== confirm;
  const canSubmit = !busy && password.length >= MIN_MASTER_PASSWORD && password === confirm;

  const submit = async () => {
    if (!canSubmit) return;
    setBusy(true); setError('');
    try {
      await createVault(password, userId);
      setPassword(''); setConfirm('');
      onCreated();
    } catch (e) {
      shake();
      setError(e instanceof Error && e.message ? e.message : 'Could not create your master password');
    } finally {
      setBusy(false);
    }
  };

  return (
    <AnimatePresence>
      {open && (
        <motion.div className="vu-root" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }}>
          <motion.div className={`vu-card vu-glass ${shakeClass}`}
            initial={{ opacity: 0, scale: 0.9, y: 16 }} animate={{ opacity: 1, scale: 1, y: 0 }}
            exit={{ opacity: 0, scale: 0.94, y: 8 }} transition={{ type: 'spring', stiffness: 420, damping: 28 }}>
            <div className="vu-ico"><KeyRound size={20} /></div>
            <h2>Create your master password</h2>
            <p>{reason || 'Your files are encrypted on this device. Choose the password that unlocks them.'}</p>

            <input type="password" value={password} autoFocus placeholder="Master password"
              disabled={busy}
              onChange={e => setPassword(e.target.value)} />
            <input type="password" value={confirm} placeholder="Confirm master password"
              disabled={busy}
              onChange={e => setConfirm(e.target.value)}
              onKeyDown={e => e.key === 'Enter' && submit()} />

            {tooShort && <span className="vu-err">Use at least {MIN_MASTER_PASSWORD} characters</span>}
            {mismatch && <span className="vu-err">Passwords don't match</span>}
            {error && <span className="vu-err">{error}</span>}

            <div className="vu-warn">
              <Shield size={13} />
              <span>We never see this password and cannot reset it. If you lose it, encrypted files cannot be recovered.</span>
            </div>

            <div className="vu-actions">
              <button onClick={onClose} disabled={busy}>Cancel</button>
              <button className="vu-primary" onClick={submit} disabled={!canSubmit}>
                {busy ? 'Creating…' : 'Create vault'}
              </button>
            </div>

            <span className="vu-foot"><Shield size={12} /> Keys stay on this device</span>
          </motion.div>
          <style>{VAULT_DIALOG_CSS}</style>
        </motion.div>
      )}
    </AnimatePresence>
  );
}
