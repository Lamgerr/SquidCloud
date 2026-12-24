import React, { useCallback, useEffect, useLayoutEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { AnimatePresence, motion, useReducedMotion } from 'framer-motion';
import { DF, MENU_OUT } from '@/components/dashboard/tokens';

/**
 * Context menu for the file browser.
 *
 * Rendered in a portal with `position: fixed`, measured with `useLayoutEffect`
 * (never estimated), then placed so the corner nearest the pointer sits on the
 * pointer. Arrow keys / Enter / Escape work, focus returns to whatever opened
 * it, and dashboard shortcuts are swallowed while it is open.
 */

export interface MenuItem {
  label: string;
  run: () => void;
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

const ItemContextMenu: React.FC<Props> = ({ menu, onClose }) => {
  const reduce = !!useReducedMotion();
  const ref = useRef<HTMLDivElement>(null);
  const restoreFocus = useRef<HTMLElement | null>(null);
  const [layout, setLayout] = useState<{ left: number; top: number; origin: string; width: number } | null>(null);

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

    const vw = window.innerWidth;
    const vh = window.innerHeight;
    const w = el.offsetWidth;
    const h = el.offsetHeight;

    const fitsX = menu.x + w <= vw;
    const fitsLeft = menu.x - w >= 0;
    const fitsY = menu.y + h <= vh;
    const fitsUp = menu.y - h >= 0;

    let left: number;
    if (fitsX) left = menu.x;
    else if (fitsLeft) left = menu.x - w;
    else left = EDGE;

    let top: number;
    if (fitsY) top = menu.y;
    else if (fitsUp) top = menu.y - h;
    else top = EDGE;

    /* Keep the measured box on screen without changing which corner is used
       unless we already fell back to the clamped case. */
    left = Math.max(EDGE, Math.min(left, Math.max(EDGE, vw - w - EDGE)));
    top = Math.max(EDGE, Math.min(top, Math.max(EDGE, vh - h - EDGE)));

    const origin = `${fitsY ? 'top' : fitsUp ? 'bottom' : 'top'} ${fitsX ? 'left' : fitsLeft ? 'right' : 'left'}`;
    setLayout({ left, top, origin, width: w });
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

  return createPortal(
    <>
      {menu?.pointer && (
        <span
          className="df-ripple"
          aria-hidden="true"
          style={{ left: menu.x, top: menu.y, animation: reduce ? 'none' : undefined }}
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
            initial={reduce ? false : { opacity: 0, scale: 0.3 }}
            animate={{ opacity: 1, scale: 1 }}
            exit={reduce ? { opacity: 0 } : { opacity: 0, scale: 0.85 }}
            transition={reduce ? { duration: 0 } : MENU_OUT}
            style={{
              position: 'fixed',
              left: layout?.left ?? menu.x,
              top: layout?.top ?? menu.y,
              transformOrigin: layout?.origin ?? 'top left',
              width: 220,
              padding: 6,
              borderRadius: 14,
              display: 'flex',
              flexDirection: 'column',
              zIndex: 90,
              outline: 'none',
              background: 'rgba(70,70,74,.55)',
              backdropFilter: 'blur(28px) saturate(180%)',
              WebkitBackdropFilter: 'blur(28px) saturate(180%)',
              boxShadow: 'inset 0 1px 1px rgba(255,255,255,.22), inset 0 -1px 1px rgba(255,255,255,.06), 0 14px 40px rgba(0,0,0,.45)',
              /* Hidden until measured so the first paint never jumps. */
              visibility: layout ? 'visible' : 'hidden',
            }}
            onContextMenu={(e) => e.preventDefault()}
          >
            <div
              style={{
                padding: '4px 10px 8px',
                color: DF.menuHead,
                fontSize: 12,
                overflow: 'hidden',
                whiteSpace: 'nowrap',
                textOverflow: 'ellipsis',
              }}
              title={menu.title}
            >
              {menu.title}
            </div>
            {menu.items.map((item, i) => (
              <React.Fragment key={`${item.label}-${i}`}>
                {item.divider && (
                  <span
                    aria-hidden="true"
                    style={{ height: 1, margin: '4px 6px', background: DF.menuSep }}
                  />
                )}
                <motion.button
                  type="button"
                  role="menuitem"
                  onClick={() => { onClose(); item.run(); }}
                  initial={reduce ? false : { opacity: 0, x: -8 }}
                  animate={{ opacity: 1, x: 0 }}
                  transition={reduce ? { duration: 0 } : { duration: 0.45, ease: [0.3, 1.6, 0.45, 1], delay: i * 0.022 }}
                  style={{
                    minHeight: 32,
                    padding: '0 10px',
                    borderRadius: 8,
                    border: 0,
                    background: 'transparent',
                    color: DF.text,
                    font: 'inherit',
                    fontSize: 13,
                    textAlign: 'left',
                    cursor: 'pointer',
                    whiteSpace: 'nowrap',
                    overflow: 'hidden',
                    textOverflow: 'ellipsis',
                    transition: 'background-color .2s, color .2s, transform .2s',
                  }}
                  onMouseEnter={(e) => {
                    e.currentTarget.style.background = DF.text;
                    e.currentTarget.style.color = '#000';
                    e.currentTarget.style.transform = 'translateX(2px)';
                  }}
                  onMouseLeave={(e) => {
                    e.currentTarget.style.background = 'transparent';
                    e.currentTarget.style.color = DF.text;
                    e.currentTarget.style.transform = 'none';
                  }}
                >
                  {item.label}
                </motion.button>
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
