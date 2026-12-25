import React, { useCallback, useEffect, useState } from 'react';
import { motion } from 'framer-motion';
import { Fingerprint, Lock, Plus, ShieldCheck, Trash2 } from '@/lib/icon-map';
import { useToast } from '@/hooks/use-toast';
import { Spinner } from '@/components/custom/squid-app';
import {
  enrolVaultPasskey,
  listVaultPasskeys,
  passkeySupported,
  removeVaultPasskey,
  hasPlatformAuthenticator,
  type StoredVaultPasskey,
} from '@/lib/vault-passkey';

interface Props {
  unlocked: boolean;
  onUnlock: () => void;
}

const fmt = (iso?: string) => {
  if (!iso) return '—';
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? '—' : d.toLocaleDateString(undefined, { month: 'short', day: 'numeric', year: 'numeric' });
};

/**
 * Vault passkeys live in Account → Encryption: enrolment, listing, removal and
 * the password fallback are all here, so a user never has to guess where the
 * key that opens their files is managed.
 */
const VaultPasskeyCard: React.FC<Props> = ({ unlocked, onUnlock }) => {
  const { toast } = useToast();
  const [passkeys, setPasskeys] = useState<StoredVaultPasskey[]>([]);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState<string | null>(null);
  const [adding, setAdding] = useState(false);
  const [label, setLabel] = useState('');
  const [supported, setSupported] = useState(true);
  const [platform, setPlatform] = useState(false);

  const load = useCallback(async () => {
    try {
      const list = await listVaultPasskeys();
      setPasskeys(list);
    } catch {
      setPasskeys([]);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load();
    (async () => {
      setSupported(passkeySupported());
      setPlatform(await hasPlatformAuthenticator());
    })();
  }, [load]);

  const add = async () => {
    setBusy('add');
    try {
      const created = await enrolVaultPasskey(label || 'Passkey');
      setPasskeys(prev => [...prev, created]);
      setAdding(false);
      setLabel('');
      toast({ title: 'Passkey added', description: 'You can now unlock the vault without typing a password.' });
    } catch (e: any) {
      toast({ title: 'Could not add passkey', description: e?.message || 'Try again', variant: 'destructive' });
    } finally { setBusy(null); }
  };

  const remove = async (id: string) => {
    setBusy(id);
    try {
      await removeVaultPasskey(id);
      setPasskeys(prev => prev.filter(p => p.id !== id));
      toast({ title: 'Passkey removed' });
    } catch (e: any) {
      toast({ title: 'Could not remove passkey', description: e?.message, variant: 'destructive' });
    } finally { setBusy(null); }
  };

  const active = passkeys.length > 0;
  const canAdd = supported && unlocked;

  return (
    <section className="tv-pod vpk">
      <div className="tv-pod-h">
        <h3 className="tv-pod-t">
          <Fingerprint className="h-4 w-4" />
          <span>Vault passkey</span>
        </h3>
        <div className="tv-row-r">
          <span className="vpk-rec"><ShieldCheck size={12} /> Recommended</span>
          <span className={`tv-badge${active ? ' ok' : ''}`}>
            <span className="tv-dot" />
            {active ? 'On' : 'Off'}
          </span>
        </div>
      </div>

      <div className="tv-pod-b flush">
        <div className="vpk-lede">
          A passkey unlocks your vault with Touch ID, Windows Hello or your phone — no password to remember
          or type. Your vault password always keeps working as a fallback.
        </div>

        {loading ? (
          <div className="vpk-empty"><Spinner size={16} /></div>
        ) : (
          <>
            {passkeys.map(p => (
              <div className="vpk-row" key={p.id}>
                <span className="vpk-glyph"><Fingerprint size={16} /></span>
                <div className="vpk-meta">
                  <b>{p.label}</b>
                  <span>Added {fmt(p.createdAt)}{p.lastUsedAt ? ` · last used ${fmt(p.lastUsedAt)}` : ''}</span>
                </div>
                <button
                  type="button"
                  className="tv-pill-btn sm danger"
                  onClick={() => remove(p.id)}
                  disabled={busy !== null}
                  aria-label={`Remove ${p.label}`}
                >
                  {busy === p.id ? <Spinner size={12} /> : <Trash2 className="h-3.5 w-3.5" />}
                  Remove
                </button>
              </div>
            ))}

            {!active && (
              <div className="vpk-empty">
                <span className="vpk-glyph lg"><Lock size={18} /></span>
                <p>No passkey yet. Add one and the vault opens with a glance instead of a password.</p>
              </div>
            )}

            {adding ? (
              <div className="vpk-add">
                <input
                  className="tv-input"
                  autoFocus
                  placeholder="Name this passkey (e.g. MacBook Touch ID)"
                  value={label}
                  onChange={(e) => setLabel(e.target.value)}
                  onKeyDown={(e) => { if (e.key === 'Enter') add(); if (e.key === 'Escape') setAdding(false); }}
                  maxLength={40}
                />
                <div className="vpk-add-actions">
                  <button type="button" className="tv-pill-btn sm" onClick={() => { setAdding(false); setLabel(''); }} disabled={busy !== null}>
                    Cancel
                  </button>
                  <motion.button
                    type="button" className="tv-pill-btn sm lead"
                    whileTap={{ scale: 0.97 }} onClick={add} disabled={busy !== null}
                  >
                    {busy === 'add' ? <Spinner size={12} /> : <Fingerprint className="h-3.5 w-3.5" />}
                    {busy === 'add' ? 'Waiting for your passkey…' : 'Create passkey'}
                  </motion.button>
                </div>
              </div>
            ) : (
              <div className="vpk-foot">
                <span className="vpk-hint">
                  {!supported
                    ? 'This browser cannot create passkeys. Use Safari 18+, Chrome 116+ or Edge.'
                    : !unlocked
                      ? 'Unlock the vault to add or remove passkeys.'
                      : platform
                        ? 'Your device supports biometric unlock.'
                        : 'A security key or your phone can be used too.'}
                </span>
                {unlocked ? (
                  <button type="button" className="tv-pill-btn sm lead" onClick={() => setAdding(true)} disabled={!canAdd}>
                    <Plus className="h-3.5 w-3.5" />
                    Add passkey
                  </button>
                ) : (
                  <button type="button" className="tv-pill-btn sm lead" onClick={onUnlock}>
                    <Lock className="h-3.5 w-3.5" />
                    Unlock vault
                  </button>
                )}
              </div>
            )}
          </>
        )}
      </div>

      <style>{CSS}</style>
    </section>
  );
};

const CSS = `
.vpk .tv-pod-b.flush{padding:0}
.vpk-lede{padding:16px 20px 14px;font-size:12.5px;line-height:1.55;color:var(--sa-mute,#8d8f89);
  border-bottom:1px solid var(--sa-line,#1f2221)}
.vpk-rec{display:inline-flex;align-items:center;gap:5px;height:22px;padding:0 9px;border-radius:999px;
  font:500 10px/1 var(--sa-mono,ui-monospace,monospace);letter-spacing:.1em;text-transform:uppercase;
  color:#b6d8c4;background:rgba(134,195,161,.10);border:1px solid rgba(134,195,161,.26)}
.vpk-row{display:flex;align-items:center;gap:14px;padding:14px 20px;border-bottom:1px solid var(--sa-line,#1f2221)}
.vpk-glyph{width:34px;height:34px;flex:none;display:grid;place-items:center;border-radius:11px;
  background:linear-gradient(180deg,var(--sa-bg-4,#1b201d),var(--sa-bg-3,#141816));
  border:1px solid var(--sa-line,#1f2221);color:var(--sa-text,#e8e7e1)}
.vpk-glyph.lg{width:44px;height:44px;border-radius:14px}
.vpk-meta{display:grid;gap:3px;min-width:0;flex:1}
.vpk-meta b{font-size:13.5px;font-weight:500;color:var(--sa-text,#e8e7e1);overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.vpk-meta span{font-size:11.5px;color:var(--sa-dim,#62655f)}
.vpk-empty{display:flex;align-items:center;gap:14px;padding:20px;color:var(--sa-mute,#8d8f89);font-size:12.5px}
.vpk-empty p{margin:0;line-height:1.55;max-width:52ch}
.vpk-foot{display:flex;align-items:center;justify-content:space-between;gap:14px;padding:14px 20px}
.vpk-hint{font-size:11.5px;color:var(--sa-dim,#62655f);max-width:46ch;line-height:1.5}
.vpk-add{display:grid;gap:10px;padding:16px 20px;border-top:1px solid var(--sa-line,#1f2221)}
.vpk-add-actions{display:flex;justify-content:flex-end;gap:8px}
`;

export default VaultPasskeyCard;
