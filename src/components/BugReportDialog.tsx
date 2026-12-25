import React, { useEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { AnimatePresence, motion, useReducedMotion } from 'framer-motion';
import { Bug, Check, ClipboardPaste, X } from '@/lib/icon-map';
import { supabase } from '@/integrations/supabase/client';
import { collectDiagnostics, diagnosticsSummary, type DiagnosticsSnapshot } from '@/lib/diagnostics';

const MAX_LENGTH = 4000;
const MIN_LENGTH = 12;

interface BugReportDialogProps {
  open: boolean;
  onClose: () => void;
}

type Status = 'idle' | 'sending' | 'sent' | 'error';

const CSS = `
.brd-scrim{position:fixed;inset:0;z-index:1200;display:grid;place-items:center;padding:20px;
  background:rgba(6,7,7,.78);backdrop-filter:blur(6px)}
.brd-sheet{width:100%;max-width:460px;border-radius:16px;border:1px solid rgba(255,255,255,.1);
  background:#101211;box-shadow:0 24px 60px rgba(0,0,0,.6);padding:22px;color:#f2f1ec;
  font-family:inherit}
.brd-head{display:flex;align-items:flex-start;justify-content:space-between;gap:12px;margin-bottom:16px}
.brd-title{display:flex;align-items:center;gap:9px;margin:0;font-size:15px;font-weight:520;letter-spacing:-.01em}
.brd-title svg{color:#8f8d85}
.brd-x{display:grid;place-items:center;width:28px;height:28px;border-radius:8px;border:0;
  background:transparent;color:#8f8d85;cursor:pointer;transition:background .16s,color .16s}
.brd-x:hover{background:rgba(255,255,255,.07);color:#f2f1ec}
.brd-sub{margin:-8px 0 16px;font-size:12.5px;line-height:1.6;color:#9c9a92}
.brd-input{width:100%;min-height:132px;resize:vertical;padding:12px;border-radius:11px;
  border:1px solid rgba(255,255,255,.12);background:rgba(255,255,255,.035);color:#f2f1ec;
  font:inherit;font-size:13px;line-height:1.6;outline:none;transition:border-color .16s,box-shadow .16s}
.brd-input::placeholder{color:#6f6d66}
.brd-input:focus{border-color:rgba(255,255,255,.4);box-shadow:0 0 0 3px rgba(255,255,255,.06)}
.brd-meta{display:flex;align-items:center;justify-content:space-between;gap:12px;margin-top:8px;
  font-size:11px;color:#75736c}
.brd-actions{display:flex;justify-content:flex-end;gap:8px;margin-top:18px}
.brd-btn{display:inline-flex;align-items:center;justify-content:center;gap:7px;height:40px;padding:0 16px;
  border-radius:10px;border:1px solid transparent;font:inherit;font-size:12.5px;cursor:pointer;
  transition:opacity .16s,background .16s,border-color .16s}
.brd-btn[data-variant="primary"]{background:#f2f1ec;color:#0b0d0c;font-weight:520}
.brd-btn[data-variant="primary"]:hover:not(:disabled){opacity:.9}
.brd-btn[data-variant="ghost"]{background:transparent;border-color:rgba(255,255,255,.14);color:#c9c7c0}
.brd-btn[data-variant="ghost"]:hover{background:rgba(255,255,255,.06);color:#f2f1ec}
.brd-btn:disabled{opacity:.45;cursor:default}
.brd-spin{width:13px;height:13px;border-radius:50%;border:1.5px solid rgba(0,0,0,.25);
  border-top-color:#0b0d0c;animation:brd-spin .7s linear infinite}
@keyframes brd-spin{to{transform:rotate(360deg)}}
.brd-note{margin:12px 0 0;font-size:12px;line-height:1.55;color:#d98b6a}
.brd-sent{display:flex;flex-direction:column;align-items:center;gap:12px;padding:18px 4px 8px;text-align:center}
.brd-tick{display:grid;place-items:center;width:40px;height:40px;border-radius:50%;
  background:rgba(134,195,161,.13);border:1px solid rgba(134,195,161,.3);color:#86c3a1}
.brd-sent p{margin:0;font-size:13px;line-height:1.6;color:#c9c7c0}
.brd-attach{display:flex;align-items:center;gap:8px;margin-top:14px;padding:10px 12px;border-radius:10px;
  border:1px solid rgba(255,255,255,.08);background:rgba(255,255,255,.028);
  font-size:11.5px;line-height:1.5;color:#8f8d85}
.brd-attach svg{flex:none;color:#75736c}
`;

export const BugReportDialog: React.FC<BugReportDialogProps> = ({ open, onClose }) => {
  const reduce = !!useReducedMotion();
  const [text, setText] = useState('');
  const [status, setStatus] = useState<Status>('idle');
  const [error, setError] = useState('');
  const [snapshot, setSnapshot] = useState<DiagnosticsSnapshot | null>(null);
  const areaRef = useRef<HTMLTextAreaElement>(null);

  useEffect(() => {
    if (!open) return;
    setStatus('idle');
    setError('');
    const timer = window.setTimeout(() => areaRef.current?.focus(), 60);
    let live = true;
    collectDiagnostics().then((next) => {
      if (live) setSnapshot(next);
    });
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => {
      live = false;
      window.clearTimeout(timer);
      window.removeEventListener('keydown', onKey);
    };
  }, [open, onClose]);

  const trimmed = text.trim();
  const canSend = trimmed.length >= MIN_LENGTH && status !== 'sending';

  const submit = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!canSend) return;
    setStatus('sending');
    setError('');
    try {
      const diagnostics = await collectDiagnostics();
      const { data, error: fnError } = await supabase.functions.invoke('report-bug', {
        body: {
          description: trimmed,
          page: diagnostics.route,
          diagnostics,
        },
      });
      if (fnError) throw new Error(fnError.message || 'Could not send the report.');
      if (data && typeof data.error === 'string') throw new Error(data.error);
      setStatus('sent');
      setText('');
    } catch (err) {
      setStatus('error');
      setError(err instanceof Error ? err.message : 'Could not send the report.');
    }
  };

  if (typeof document === 'undefined') return null;

  return createPortal(
    <>
      <style>{CSS}</style>
      <AnimatePresence>
        {open && (
          <motion.div
            className="brd-scrim"
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            transition={{ duration: reduce ? 0 : 0.16 }}
            onMouseDown={(event) => {
              if (event.target === event.currentTarget) onClose();
            }}
          >
            <motion.div
              className="brd-sheet"
              role="dialog"
              aria-modal="true"
              aria-labelledby="brd-title"
              initial={reduce ? { opacity: 0 } : { opacity: 0, y: 8, scale: 0.99 }}
              animate={{ opacity: 1, y: 0, scale: 1 }}
              exit={reduce ? { opacity: 0 } : { opacity: 0, y: 6, scale: 0.995 }}
              transition={{ duration: reduce ? 0 : 0.2, ease: [0.2, 0.8, 0.2, 1] }}
            >
              <div className="brd-head">
                <h2 className="brd-title" id="brd-title">
                  <Bug size={16} strokeWidth={1.6} />
                  Report a bug
                </h2>
                <button type="button" className="brd-x" onClick={onClose} aria-label="Close">
                  <X size={15} strokeWidth={1.8} />
                </button>
              </div>

              {status === 'sent' ? (
                <>
                  <div className="brd-sent">
                    <span className="brd-tick" aria-hidden="true"><Check size={18} strokeWidth={2} /></span>
                    <p>
                      Thanks — the report is in our inbox. If it needs a reply we will email the address on
                      your account.
                    </p>
                  </div>
                  <div className="brd-actions">
                    <button type="button" className="brd-btn" data-variant="primary" onClick={onClose}>
                      Done
                    </button>
                  </div>
                </>
              ) : (
                <form onSubmit={submit}>
                  <p className="brd-sub">
                    Tell us what broke and what you expected. The page you are on is attached automatically.
                  </p>
                  <textarea
                    ref={areaRef}
                    className="brd-input"
                    value={text}
                    onChange={(event) => setText(event.target.value.slice(0, MAX_LENGTH))}
                    placeholder="What happened? Include the steps you took and anything odd you saw."
                    aria-label="Bug description"
                    maxLength={MAX_LENGTH}
                  />
                  <div className="brd-meta">
                    <span>{MIN_LENGTH} characters minimum</span>
                    <span>{text.length}/{MAX_LENGTH}</span>
                  </div>
                  <div className="brd-attach">
                    <ClipboardPaste size={14} strokeWidth={1.6} />
                    <span>
                      {snapshot
                        ? `Attached automatically: ${diagnosticsSummary(snapshot)}`
                        : 'Collecting console and device details…'}
                    </span>
                  </div>
                  {status === 'error' && <p className="brd-note" role="alert">{error}</p>}
                  <div className="brd-actions">
                    <button type="button" className="brd-btn" data-variant="ghost" onClick={onClose}>
                      Cancel
                    </button>
                    <button type="submit" className="brd-btn" data-variant="primary" disabled={!canSend}>
                      {status === 'sending' ? <span className="brd-spin" aria-hidden="true" /> : null}
                      {status === 'sending' ? 'Sending…' : 'Send report'}
                    </button>
                  </div>
                </form>
              )}
            </motion.div>
          </motion.div>
        )}
      </AnimatePresence>
    </>,
    document.body,
  );
};

export default BugReportDialog;
