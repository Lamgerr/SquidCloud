import React, { useCallback, useRef } from 'react';
import { entranceDelay } from './tokens';
import { EntryIcon } from './file-icons';

/**
 * Cells for the file browser. Folders and files share one grid — folders first,
 * no section headings. Icons come from the file-type theme (./file-icons).
 */

export interface CellProps {
  id: string;
  name: string;
  isFolder: boolean;
  list: boolean;
  selected: boolean;
  menuOpen: boolean;
  index: number;
  when?: string;
  exactWhen?: string;
  size?: string;
  shared?: boolean;
  mime?: string | null;
  onSelect: () => void;
  onOpen: () => void;
  onMenu: (point: { x: number; y: number; pointer: boolean }) => void;
  onMenuFromButton: (el: HTMLElement) => void;
}

const LONG_PRESS_MS = 500;

export const Cell: React.FC<CellProps> = ({
  id, name, isFolder, list, selected, menuOpen, index, when, exactWhen, size, shared, mime,
  onSelect, onOpen, onMenu, onMenuFromButton,
}) => {
  const pressTimer = useRef<ReturnType<typeof setTimeout>>();
  const longPressed = useRef(false);
  const touch = useRef(false);

  const clearTimer = useCallback(() => {
    if (pressTimer.current) clearTimeout(pressTimer.current);
    pressTimer.current = undefined;
  }, []);

  const onPointerDown = (e: React.PointerEvent) => {
    touch.current = e.pointerType !== 'mouse';
    longPressed.current = false;
    if (e.pointerType === 'mouse') return;
    const { clientX, clientY } = e;
    clearTimer();
    pressTimer.current = setTimeout(() => {
      longPressed.current = true;
      onMenu({ x: clientX, y: clientY, pointer: true });
    }, LONG_PRESS_MS);
  };

  /* Files open on a single click — the preview is the point of the grid.
     Folders still need the second click so a stray click cannot descend. */
  const onClick = () => {
    if (longPressed.current) { longPressed.current = false; return; }
    if (touch.current || !isFolder) { onSelect(); onOpen(); return; }
    onSelect();
  };

  const onKeyDown = (e: React.KeyboardEvent) => {
    if (e.key === 'Enter') { e.preventDefault(); onOpen(); return; }
    if (e.key === ' ') {
      e.preventDefault();
      if (!isFolder) onSelect();
      return;
    }
    if (e.key === 'ContextMenu' || (e.shiftKey && e.key === 'F10')) {
      e.preventDefault();
      const r = e.currentTarget.getBoundingClientRect();
      onMenu({ x: r.left, y: r.bottom, pointer: false });
    }
  };

  const glyphSize = list ? 28 : 72;

  return (
    <div
      className="df-cell df-in"
      data-menu={menuOpen ? 'true' : undefined}
      style={{ ['--df-d' as string]: `${entranceDelay(index)}ms` }}
    >
      <button
        type="button"
        data-kbd-item=""
        data-ctx-id={id}
        aria-selected={selected || undefined}
        className="df-cellb"
        data-list={list ? 'true' : undefined}
        data-selected={selected ? 'true' : undefined}
        onClick={onClick}
        onDoubleClick={() => { if (!touch.current) onOpen(); }}
        onPointerDown={onPointerDown}
        onPointerUp={clearTimer}
        onPointerLeave={clearTimer}
        onPointerCancel={clearTimer}
        onKeyDown={onKeyDown}
        onContextMenu={(e) => {
          e.preventDefault();
          e.stopPropagation();
          onMenu({ x: e.clientX, y: e.clientY, pointer: true });
        }}
      >
        <span style={{ position: 'relative', display: 'inline-flex', flex: 'none' }}>
          <EntryIcon size={glyphSize} name={name} mime={mime} isFolder={isFolder} className="df-glyph" />
          {shared && (
            <svg
              aria-label="Shared"
              width={list ? 11 : 14}
              height={list ? 11 : 14}
              viewBox="0 0 24 24"
              fill="none"
              stroke="#AEAEB2"
              strokeWidth="1.8"
              strokeLinecap="round"
              strokeLinejoin="round"
              style={{ position: 'absolute', right: -2, bottom: -2 }}
            >
              <path d="M12 15V4.5M8 8l4-4 4 4" />
              <path d="M7 11.5H5.5A1.5 1.5 0 0 0 4 13v5a1.5 1.5 0 0 0 1.5 1.5h13A1.5 1.5 0 0 0 20 18v-5a1.5 1.5 0 0 0-1.5-1.5H17" />
            </svg>
          )}
        </span>
        <span className="df-name" title={name}>{name}</span>
        {list && (
          <>
            <span className="df-when" title={exactWhen}>{when || '—'}</span>
            <span className="df-size">{isFolder ? '—' : (size || '—')}</span>
          </>
        )}
      </button>

      <button
        type="button"
        className="df-b df-more"
        aria-label={`Actions for ${name}`}
        aria-haspopup="menu"
        data-ctx-more={id}
        onClick={(e) => {
          e.stopPropagation();
          onMenuFromButton(e.currentTarget);
        }}
      >
        ⋯
      </button>
    </div>
  );
};
