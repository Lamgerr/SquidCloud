import React, { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { useNavigate } from 'react-router-dom';
import { AnimatePresence, motion, useReducedMotion } from 'framer-motion';
import { useAuth } from '@/contexts/AuthContext';
import { useSignals } from '@/hooks/useSignals';
import { Bell, Check, ChevronRight, Inbox, Trash2 } from '@/lib/icon-map';
import { DF } from '@/components/dashboard/tokens';
import { cn } from '@/lib/utils';

/**
 * The signals bell and its panel.
 *
 * The panel is a fixed, measured portal rather than an auto-placed popover:
 * the bell sits in the topbar's right corner, where auto-placement pushes the
 * panel past the window edge. Right-aligned to the bell, clamped to the
 * viewport, flipped above when there is no room below.
 */

const WIDTH = 372;
const EDGE = 10;
const GAP = 8;

const pageZoom = (): number => {
  const z = Number.parseFloat(getComputedStyle(document.documentElement).zoom);
  return Number.isFinite(z) && z > 0 ? z : 1;
};

const PANEL_CSS = `
.sg-panel {
  position: fixed; z-index: 95; display: flex; flex-direction: column;
  overflow: hidden; border-radius: 16px; outline: none;
  background: #141716; border: 1px solid rgba(255,255,255,.09);
  box-shadow: 0 26px 60px rgba(0,0,0,.66); color: ${DF.text};
}
.sg-panel-head {
  display: flex; align-items: center; gap: 10px;
  padding: 12px 12px 11px 14px; border-bottom: 1px solid ${DF.divider};
}
.sg-panel-mark {
  display: inline-flex; align-items: center; justify-content: center;
  width: 26px; height: 26px; flex: none; border-radius: 8px;
  background: rgba(255,255,255,.06); color: ${DF.text};
}
.sg-panel-mark > svg { width: 14px; height: 14px; }
.sg-panel-title { display: flex; flex-direction: column; gap: 1px; min-width: 0; flex: 1 1 auto; }
.sg-panel-title b { font-size: 12.5px; font-weight: 600; letter-spacing: -.005em; }
.sg-panel-title span { font-size: 10.5px; color: ${DF.textDim}; letter-spacing: .01em; }
.sg-panel-act {
  display: inline-flex; align-items: center; gap: 5px; flex: none;
  height: 26px; padding: 0 8px; border: 0; border-radius: 7px;
  background: transparent; color: ${DF.textDim};
  font: inherit; font-size: 11px; font-weight: 500; cursor: pointer;
  transition: background-color .16s, color .16s;
}
.sg-panel-act > svg { width: 12px; height: 12px; }
.sg-panel-act:hover { background: ${DF.hover}; color: ${DF.text}; }
.sg-panel-act:focus-visible { outline: 2px solid var(--color-focus); outline-offset: 1px; }

.sg-panel-scroll { overflow-y: auto; overscroll-behavior: contain; }
.sg-panel-row {
  position: relative; display: flex; align-items: flex-start; gap: 10px;
  width: 100%; padding: 11px 12px 11px 16px; border: 0;
  border-bottom: 1px solid ${DF.hairline};
  background: transparent; color: inherit; font: inherit; text-align: left;
  cursor: pointer; transition: background-color .16s;
}
.sg-panel-row:last-child { border-bottom: 0; }
.sg-panel-row:hover { background: ${DF.hover}; }
.sg-panel-row:focus-visible { outline: 2px solid var(--color-focus); outline-offset: -2px; }
.sg-rail { position: absolute; left: 6px; top: 14px; bottom: 14px; width: 2px; border-radius: 2px; }
.sg-rail[data-sev="info"] { background: rgba(255,255,255,.20); }
.sg-rail[data-sev="warning"] { background: #D8A64C; }
.sg-rail[data-sev="urgent"] { background: #FF6B5E; }
.sg-panel-body { min-width: 0; flex: 1 1 auto; }
.sg-panel-line { display: flex; align-items: baseline; gap: 8px; }
.sg-panel-line b {
  flex: 1 1 auto; min-width: 0; font-size: 12px; font-weight: 500; letter-spacing: -.004em;
  color: ${DF.textDim}; overflow: hidden; white-space: nowrap; text-overflow: ellipsis;
}
.sg-panel-row[data-unread="true"] .sg-panel-line b { color: ${DF.text}; font-weight: 600; }
.sg-panel-time { flex: none; font-size: 10px; color: rgba(255,255,255,.38); font-variant-numeric: tabular-nums; }
.sg-panel-text {
  margin: 2px 0 0; font-size: 11px; line-height: 1.45; color: ${DF.textDim};
  display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden;
}
.sg-panel-meta { display: flex; align-items: center; gap: 6px; margin-top: 6px; }
.sg-chip {
  padding: 1px 5px; border-radius: 4px; background: rgba(255,255,255,.05);
  font-size: 9px; letter-spacing: .06em; text-transform: uppercase; color: rgba(255,255,255,.42);
}
.sg-panel-clear {
  align-self: center; flex: none; display: inline-flex; align-items: center; justify-content: center;
  width: 24px; height: 24px; border: 0; border-radius: 7px; background: transparent;
  color: rgba(255,255,255,.28); cursor: pointer; opacity: 0;
  transition: opacity .16s, color .16s, background-color .16s;
}
.sg-panel-row:hover .sg-panel-clear,
.sg-panel-row:focus-within .sg-panel-clear,
.sg-panel-clear:focus-visible { opacity: 1; }
.sg-panel-clear > svg { width: 13px; height: 13px; }
.sg-panel-clear:hover { background: rgba(255,107,94,.14); color: #FF9C92; }
.sg-panel-clear:focus-visible { outline: 2px solid var(--color-focus); outline-offset: 1px; }

.sg-panel-empty { display: flex; flex-direction: column; align-items: center; gap: 6px; padding: 34px 20px 30px; text-align: center; }
.sg-panel-empty > svg { width: 22px; height: 22px; color: rgba(255,255,255,.24); }
.sg-panel-empty b { font-size: 12px; font-weight: 500; color: ${DF.text}; }
.sg-panel-empty span { font-size: 10.5px; color: ${DF.textDim}; }

.sg-panel-foot {
  display: flex; align-items: center; justify-content: center; gap: 5px;
  width: 100%; height: 36px; border: 0; border-top: 1px solid ${DF.divider};
  background: transparent; color: ${DF.textDim};
  font: inherit; font-size: 11.5px; font-weight: 500; cursor: pointer;
  transition: background-color .16s, color .16s;
}
.sg-panel-foot > svg { width: 12px; height: 12px; transition: transform .16s; }
.sg-panel-foot:hover { background: ${DF.hover}; color: ${DF.text}; }
.sg-panel-foot:hover > svg { transform: translateX(2px); }
.sg-panel-foot:focus-visible { outline: 2px solid var(--color-focus); outline-offset: -2px; }

.sg-bell-dot {
  position: absolute; top: -3px; right: -3px; display: inline-flex; align-items: center; justify-content: center;
  min-width: 15px; height: 15px; padding: 0 4px; border-radius: 999px;
  background: #FF5F52; color: #fff; font-size: 9px; font-weight: 700; line-height: 1;
  font-variant-numeric: tabular-nums;
}
`;

export function SignalsBell({ className, iconClassName }: { className?: string; iconClassName?: string }) {
  const { user } = useAuth();
  const { signals, unreadCount, timeAgo, markRead, markAllRead, clear } = useSignals(user?.id);
  const navigate = useNavigate();
  const reduce = !!useReducedMotion();
  const [open, setOpen] = useState(false);
  const triggerRef = useRef<HTMLButtonElement>(null);
  const panelRef = useRef<HTMLDivElement>(null);
  const [layout, setLayout] = useState<{ left: number; top: number } | null>(null);

  const recent = useMemo(() => signals.slice(0, 20), [signals]);

  const close = useCallback((restore = true) => {
    setOpen(false);
    if (restore) triggerRef.current?.focus({ preventScroll: true });
  }, []);

  useLayoutEffect(() => {
    if (!open) { setLayout(null); return; }
    const el = panelRef.current;
    const anchor = triggerRef.current;
    if (!el || !anchor) return;

    const z = pageZoom();
    const vw = window.innerWidth / z;
    const vh = window.innerHeight / z;
    const rect = anchor.getBoundingClientRect();
    const bottom = rect.bottom / z;
    const w = el.offsetWidth;
    const h = el.offsetHeight;

    const left = Math.max(EDGE, Math.min(rect.right / z - w, vw - w - EDGE));
    const top = bottom + GAP + h <= vh - EDGE
      ? bottom + GAP
      : Math.max(EDGE, rect.top / z - GAP - h);

    setLayout({ left, top });
  }, [open, recent.length]);

  useEffect(() => {
    if (!open) return;
    const t = window.setTimeout(() => panelRef.current?.focus({ preventScroll: true }), 0);

    const onPointerDown = (e: PointerEvent) => {
      const target = e.target as Node;
      if (panelRef.current?.contains(target) || triggerRef.current?.contains(target)) return;
      close(false);
    };
    const onKey = (e: KeyboardEvent) => {
      if (e.key !== 'Escape') return;
      e.preventDefault();
      e.stopImmediatePropagation();
      close();
    };
    const onResize = () => close(false);

    window.addEventListener('pointerdown', onPointerDown, true);
    window.addEventListener('keydown', onKey, true);
    window.addEventListener('resize', onResize);
    return () => {
      window.clearTimeout(t);
      window.removeEventListener('pointerdown', onPointerDown, true);
      window.removeEventListener('keydown', onKey, true);
      window.removeEventListener('resize', onResize);
    };
  }, [open, close]);

  const handleItemClick = async (s: (typeof signals)[number]) => {
    if (!s.read_at) void markRead(s.id);
    close();
    if (s.link) navigate(s.link);
  };

  return (
    <>
      <style>{PANEL_CSS}</style>
      <button
        ref={triggerRef}
        type="button"
        className={cn(
          'relative flex items-center justify-center w-9 h-9 rounded-lg',
          'transition-colors duration-150',
          'hover:bg-accent/70 active:scale-[0.96]',
          'focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary/30',
          'text-muted-foreground hover:text-foreground',
          className,
        )}
        aria-label={unreadCount > 0 ? `Signals, ${unreadCount} unread` : 'Signals'}
        aria-expanded={open}
        aria-haspopup="dialog"
        onClick={() => (open ? close() : setOpen(true))}
      >
        <Bell className={cn('w-[18px] h-[18px]', iconClassName)} />
        {unreadCount > 0 && <span className="sg-bell-dot">{unreadCount > 99 ? '99+' : unreadCount}</span>}
      </button>

      {typeof document !== 'undefined' && createPortal(
        <AnimatePresence>
          {open && (
            <motion.div
              ref={panelRef}
              key="signals-panel"
              role="dialog"
              aria-label="Signals"
              tabIndex={-1}
              className="sg-panel"
              initial={reduce ? false : { opacity: 0, y: -4, scale: 0.985 }}
              animate={{ opacity: 1, y: 0, scale: 1 }}
              exit={reduce ? { opacity: 0 } : { opacity: 0, y: -3, scale: 0.99 }}
              transition={reduce ? { duration: 0 } : { duration: 0.18, ease: [0.16, 1, 0.3, 1] }}
              style={{
                left: layout?.left ?? 0,
                top: layout?.top ?? 0,
                width: WIDTH,
                maxWidth: 'calc(100vw - 16px)',
                maxHeight: 'min(70vh, 520px)',
                transformOrigin: 'top right',
                visibility: layout ? 'visible' : 'hidden',
              }}
            >
              <div className="sg-panel-head">
                <span className="sg-panel-mark" aria-hidden="true"><Bell /></span>
                <span className="sg-panel-title">
                  <b>Signals</b>
                  <span>{unreadCount > 0 ? `${unreadCount} unread` : 'All caught up'}</span>
                </span>
                {unreadCount > 0 && (
                  <button type="button" className="sg-panel-act" onClick={() => void markAllRead()}>
                    <Check />
                    Mark all read
                  </button>
                )}
              </div>

              <div className="sg-panel-scroll">
                {recent.length === 0 ? (
                  <div className="sg-panel-empty">
                    <Inbox />
                    <b>No signals yet</b>
                    <span>Shares, views and downloads land here.</span>
                  </div>
                ) : (
                  recent.map((s) => (
                    <div
                      key={s.id}
                      role="button"
                      tabIndex={0}
                      className="sg-panel-row"
                      data-unread={!s.read_at}
                      onClick={() => void handleItemClick(s)}
                      onKeyDown={(e) => {
                        if (e.key === 'Enter' || e.key === ' ') {
                          e.preventDefault();
                          void handleItemClick(s);
                        }
                      }}
                    >
                      <span className="sg-rail" data-sev={s.severity} aria-hidden="true" />
                      <div className="sg-panel-body">
                        <div className="sg-panel-line">
                          <b title={s.title}>{s.title}</b>
                          <span className="sg-panel-time">{timeAgo(s.created_at)}</span>
                        </div>
                        {s.body && <p className="sg-panel-text">{s.body}</p>}
                        <div className="sg-panel-meta">
                          <span className="sg-chip">{s.service_id}</span>
                          <span className="sg-chip">{s.type.replace(/_/g, ' ')}</span>
                        </div>
                      </div>
                      <button
                        type="button"
                        className="sg-panel-clear"
                        aria-label={`Clear ${s.title}`}
                        onClick={(e) => {
                          e.stopPropagation();
                          void clear(s.id);
                        }}
                      >
                        <Trash2 />
                      </button>
                    </div>
                  ))
                )}
              </div>

              <button
                type="button"
                className="sg-panel-foot"
                onClick={() => {
                  close();
                  navigate('/signals');
                }}
              >
                View all signals
                <ChevronRight />
              </button>
            </motion.div>
          )}
        </AnimatePresence>,
        document.body,
      )}
    </>
  );
}
