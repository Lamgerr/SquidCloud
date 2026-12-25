import React, { useCallback, useEffect, useLayoutEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { AnimatePresence, motion, useReducedMotion } from 'framer-motion';
import { DF } from '@/components/dashboard/tokens';

/**
 * Context menu for the file browser.
 *
 * Rendered in a portal with `position: fixed`, measured with `useLayoutEffect`
 * (never estimated), then placed so the corner nearest the pointer sits on the
 * pointer. Arrow keys / Enter / Escape work, focus returns to whatever opened
 * it, and dashboard shortcuts are swallowed while it is open.
 *
 * The shell scales the document with `zoom` on <html>, so this portal lives in
 * the zoomed coordinate space while pointer coordinates arrive in visual
 * pixels. Anchors and viewport measures are divided by the live zoom before
 * use; without that the menu drifts further from the pointer the further it is
 * opened down or across the page.
 */

export interface MenuItem {
  label: string;
  run: () => void;
  /** Leading glyph — a rendered icon, not a name, so callers keep tree-shaking. */
  icon?: React.ReactNode;
  /** Trailing hint: a shortcut or a count, set in mono at the right edge. */
  hint?: string;
  /** Destructive rows read red on hover, never at rest. */
  tone?: 'default' | 'danger';
  divider?: boolean;
}

export interface MenuState {
  x: number;
  y: number;
  title: string;
  items: MenuItem[];
  /** Id of the right-clicked cell — it scales up while its menu is open. */
  id?: string;
  /** Opened by a pointer, so draw the ripple at the pointer. */
  pointer?: boolean;
}

interface Props {
  menu: MenuState | null;
  onClose: () => void;
}

const EDGE = 8;
const GAP = 2;
const WIDTH = 264;

/** Live page zoom (the shell sets one on <html>); 1 when there is none. */
const pageZoom = (): number => {
  const z = Number.parseFloat(getComputedStyle(document.documentElement).zoom);
  return Number.isFinite(z) && z > 0 ? z : 1;
};

const MENU_CSS = `
.dfx {
  position: fixed; z-index: 90; outline: none;
  padding: 5px; border-radius: 13px;
  background: #191C1A;
  border: 1px solid rgba(255,255,255,.09);
  box-shadow: 0 22px 44px rgba(0,0,0,.6);
  color: ${DF.text};
}
.dfx-title {
  padding: 4px 9px 7px; font-size: 11px; font-weight: 500; letter-spacing: .01em;
  color: ${DF.menuHead}; opacity: .8;
  overflow: hidden; white-space: nowrap; text-overflow: ellipsis;
}
.dfx-sep { display: block; height: 1px; margin: 4px 5px; background: rgba(255,255,255,.09); }
.dfx-item {
  display: flex; align-items: center; gap: 10px; width: 100%;
  min-height: 31px; padding: 0 11px 0 9px; border: 0; border-radius: 8px;
  background: transparent; color: inherit; font: inherit; font-size: 13px;
  letter-spacing: -.005em; text-align: left; cursor: default;
  white-space: nowrap; overflow: hidden;
  transition: background-color .12s ease, transform .12s ease, color .12s ease;
}
.dfx-item:hover, .dfx-item:focus-visible {
  background: rgba(255,255,255,.10); outline: none;
}
.dfx-item:active { background: rgba(255,255,255,.17); transform: scale(.99); }
.dfx-ico { display: inline-flex; flex: none; width: 16px; height: 16px; align-items: center; justify-content: center;
  color: rgba(232,231,225,.62); transition: color .12s ease; }
.dfx-ico > * { width: 15px; height: 15px; }
.dfx-label { flex: 1 1 auto; min-width: 0; overflow: hidden; text-overflow: ellipsis; }
.dfx-hint { flex: none; margin-left: 14px; font: 500 10.5px/1 var(--sa-mono, ui-monospace, monospace);
  letter-spacing: .04em; color: rgba(232,231,225,.42); }
.dfx-item:hover .dfx-ico, .dfx-item:focus-visible .dfx-ico { color: rgba(232,231,225,.9); }
.dfx-item[data-tone="danger"] { color: rgba(255,138,128,.92); }
.dfx-item[data-tone="danger"] .dfx-ico { color: rgba(255,138,128,.78); }
.dfx-item[data-tone="danger"]:hover, .dfx-item[data-tone="danger"]:focus-visible {
  background: rgba(255,80,70,.16); color: #ff9c92;
}
.dfx-item[data-tone="danger"]:hover .dfx-ico, .dfx-item[data-tone="danger"]:focus-visible .dfx-ico { color: #ff9c92; }
`;

const ItemContextMenu: React.FC<Props> = ({ menu, onClose }) => {
  const reduce = !!useReducedMotion();
  const ref = useRef<HTMLDivElement>(null);
  const restoreFocus = useRef<HTMLElement | null>(null);
  const [layout, setLayout] = useState<{ left: number; top: number; origin: string } | null>(null);

  /* Remember who opened the menu so focus can go back there on close. */
  useEffect(() => {
    if (menu) {
      restoreFocus.current = document.activeElement as HTMLElement | null;
    } else if (restoreFocus.current) {
      const el = restoreFocus.current;
      restoreFocus.current = null;
      if (el.isConnected) el.focus({ preventScroll: true });
    }
  }, [menu]);

  useLayoutEffect(() => {
    if (!menu) { setLayout(null); return; }
    const el = ref.current;
    if (!el) return;

    const z = pageZoom();
    const vw = window.innerWidth / z;
    const vh = window.innerHeight / z;
    const w = el.offsetWidth;
    const h = el.offsetHeight;
    const x = menu.x / z + GAP;
    const y = menu.y / z + GAP;

    const fitsX = x + w <= vw - EDGE;
    const fitsLeft = x - w >= EDGE;
    const fitsY = y + h <= vh - EDGE;
    const fitsUp = y - h >= EDGE;

    let left = fitsX ? x : fitsLeft ? x - w : EDGE;
    let top = fitsY ? y : fitsUp ? y - h : EDGE;

    left = Math.max(EDGE, Math.min(left, Math.max(EDGE, vw - w - EDGE)));
    top = Math.max(EDGE, Math.min(top, Math.max(EDGE, vh - h - EDGE)));

    const origin = `${fitsY ? 'top' : fitsUp ? 'bottom' : 'top'} ${fitsX ? 'left' : fitsLeft ? 'right' : 'left'}`;
    setLayout({ left, top, origin });
  }, [menu]);

  const onKey = useCallback((e: KeyboardEvent) => {
    if (!menu) return;
    const rows = Array.from(ref.current?.querySelectorAll<HTMLElement>('[role="menuitem"]') ?? []);
    const i = rows.indexOf(document.activeElement as HTMLElement);

    /* Every other key is swallowed while the menu owns the screen, so the
       dashboard's shortcuts (tabs, view switch, …) never fire behind it. */
    if (e.key === 'Escape') {
      e.preventDefault();
      e.stopImmediatePropagation();
      onClose();
      return;
    }
    if (e.key === 'Tab') return;

    if (e.key === 'ArrowDown' || e.key === 'ArrowUp' || e.key === 'Home' || e.key === 'End') {
      e.preventDefault();
      e.stopImmediatePropagation();
      if (!rows.length) return;
      let next = i;
      if (e.key === 'ArrowDown') next = i < 0 ? 0 : (i + 1) % rows.length;
      else if (e.key === 'ArrowUp') next = i <= 0 ? rows.length - 1 : i - 1;
      else if (e.key === 'Home') next = 0;
      else next = rows.length - 1;
      rows[next]?.focus();
      return;
    }
    if (e.key === 'Enter' || e.key === ' ') {
      e.preventDefault();
      e.stopImmediatePropagation();
      const target = i >= 0 ? rows[i] : rows[0];
      target?.click();
      return;
    }
    e.stopImmediatePropagation();
  }, [menu, onClose]);

  useEffect(() => {
    if (!menu) return;
    /* The container takes focus so the first arrow press lands on the first row. */
    const t = window.setTimeout(() => ref.current?.focus({ preventScroll: true }), 0);

    const onPointerDown = (e: PointerEvent) => {
      if (!ref.current?.contains(e.target as Node)) onClose();
    };
    const onScroll = () => onClose();
    const onBlur = () => onClose();

    window.addEventListener('keydown', onKey, true);
    window.addEventListener('pointerdown', onPointerDown, true);
    window.addEventListener('scroll', onScroll, true);
    window.addEventListener('resize', onBlur);
    window.addEventListener('blur', onBlur);
    return () => {
      window.clearTimeout(t);
      window.removeEventListener('keydown', onKey, true);
      window.removeEventListener('pointerdown', onPointerDown, true);
      window.removeEventListener('scroll', onScroll, true);
      window.removeEventListener('resize', onBlur);
      window.removeEventListener('blur', onBlur);
    };
  }, [menu, onKey, onClose]);

  if (typeof document === 'undefined') return null;

  const z = pageZoom();

  return createPortal(
    <>
      <style>{MENU_CSS}</style>
      {menu?.pointer && (
        <span
          className="df-ripple"
          aria-hidden="true"
          style={{ left: menu.x / z, top: menu.y / z, animation: reduce ? 'none' : undefined }}
        />
      )}
      <AnimatePresence>
        {menu && (
          <motion.div
            ref={ref}
            key="df-ctx"
            role="menu"
            aria-label={menu.title}
            tabIndex={-1}
            className="dfx"
            initial={reduce ? false : { opacity: 0, scale: 0.94, y: 3 }}
            animate={{ opacity: 1, scale: 1, y: 0 }}
            exit={reduce ? { opacity: 0 } : { opacity: 0, scale: 0.97, y: 2 }}
            transition={reduce ? { duration: 0 } : { duration: 0.18, ease: [0.16, 1, 0.3, 1] }}
            style={{
              left: layout?.left ?? menu.x / z,
              top: layout?.top ?? menu.y / z,
              transformOrigin: layout?.origin ?? 'top left',
              width: WIDTH,
              /* Hidden until measured so the first paint never jumps. */
              visibility: layout ? 'visible' : 'hidden',
            }}
            onContextMenu={(e) => e.preventDefault()}
          >
            <div className="dfx-title" title={menu.title}>{menu.title}</div>
            {menu.items.map((item, i) => (
              <React.Fragment key={`${item.label}-${i}`}>
                {item.divider && <span aria-hidden="true" className="dfx-sep" />}
                <button
                  type="button"
                  role="menuitem"
                  className="dfx-item"
                  data-tone={item.tone ?? 'default'}
                  onClick={() => { onClose(); item.run(); }}
                >
                  <span className="dfx-ico" aria-hidden="true">{item.icon}</span>
                  <span className="dfx-label">{item.label}</span>
                  {item.hint && <span className="dfx-hint">{item.hint}</span>}
                </button>
              </React.Fragment>
            ))}
          </motion.div>
        )}
      </AnimatePresence>
    </>,
    document.body,
  );
};

export { ItemContextMenu };
export default ItemContextMenu;
