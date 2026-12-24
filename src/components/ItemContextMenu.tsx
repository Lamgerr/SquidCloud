import React, { useEffect, useLayoutEffect, useRef } from 'react';
import { createPortal } from 'react-dom';
import { motion, useReducedMotion } from 'framer-motion';

export type MenuItem = { label: string; run: () => void; danger?: boolean; divider?: boolean };
export type MenuState = { x: number; y: number; title: string; items: MenuItem[] } | null;

export function ItemContextMenu({ menu, onClose }: { menu: MenuState; onClose: () => void }) {
  const ref = useRef<HTMLDivElement>(null);
  const reduce = useReducedMotion();

  // Keep the menu inside the viewport. offset sizes ignore the scale animation.
  useLayoutEffect(() => {
    const el = ref.current;
    if (!el || !menu) return;
    el.style.left = `${Math.max(8, Math.min(menu.x, window.innerWidth - el.offsetWidth - 8))}px`;
    el.style.top = `${Math.max(8, Math.min(menu.y, window.innerHeight - el.offsetHeight - 8))}px`;
    el.focus({ preventScroll: true });
  }, [menu]);

  useEffect(() => {
    if (!menu) return;
    const outside = (e: Event) => { if (!ref.current?.contains(e.target as Node)) onClose(); };
    const events = ['pointerdown', 'scroll', 'resize', 'blur'];
    events.forEach(n => window.addEventListener(n, outside, true));
    return () => events.forEach(n => window.removeEventListener(n, outside, true));
  }, [menu, onClose]);

  if (!menu) return null;

  const onKeyDown = (e: React.KeyboardEvent) => {
    e.stopPropagation(); // dashboard shortcuts must not fire behind the menu
    if (e.key === 'Escape' || e.key === 'Tab') return onClose();
    if (e.key !== 'ArrowDown' && e.key !== 'ArrowUp') return;
    e.preventDefault();
    const all = Array.from(ref.current!.querySelectorAll<HTMLButtonElement>('[role="menuitem"]'));
    const i = all.indexOf(document.activeElement as HTMLButtonElement);
    const next = e.key === 'ArrowDown' ? (i + 1) % all.length : (i <= 0 ? all.length : i) - 1;
    all[next]?.focus();
  };

  return createPortal(
    <motion.div
      key={`${menu.x}:${menu.y}`} ref={ref} role="menu" aria-label={menu.title} tabIndex={-1}
      onKeyDown={onKeyDown} onContextMenu={e => e.preventDefault()}
      initial={reduce ? false : { opacity: 0, scale: 0.85 }} animate={{ opacity: 1, scale: 1 }}
      transition={{ type: 'spring', stiffness: 520, damping: 26 }}
      className="fixed z-[200] w-56 origin-top-left rounded-2xl border border-white/10 bg-neutral-800/70 p-1.5 text-[13px] text-neutral-100 shadow-2xl outline-none backdrop-blur-2xl backdrop-saturate-150"
    >
      <div className="truncate px-2.5 py-1 text-xs text-neutral-300">{menu.title}</div>
      {menu.items.map(item => (
        <React.Fragment key={item.label}>
          {item.divider && <div role="separator" className="mx-2 my-1 h-px bg-white/10" />}
          <button
            type="button" role="menuitem"
            onClick={() => { onClose(); item.run(); }}
            className={`block h-8 w-full rounded-lg px-2.5 text-left outline-none hover:bg-white/15 focus-visible:bg-white/15 ${item.danger ? 'text-red-400' : ''}`}
          >
            {item.label}
          </button>
        </React.Fragment>
      ))}
    </motion.div>,
    document.body,
  );
}
