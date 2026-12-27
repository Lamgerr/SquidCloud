import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { formatDistanceToNow } from 'date-fns';
import { formatBytes, type FileItem as FileItemType, type FolderItem } from '@/lib/api';
import { Check, ChevronDown } from '@/lib/icon-map';
import {
  DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu';
import { Cell } from './FileCells';
import { useIconTheme } from './file-icons';
import { ItemContextMenu, type MenuState, type MenuItem } from '@/components/ItemContextMenu';
import {
  FolderOpen, Code2, Download, Share2, FolderInput, Info,
  MessageSquare, Code, CheckSquare, Square, Trash2, FolderPlus,
  LayoutGrid, LayoutList, Eye, ArrowUpDown, RotateCw,
} from '@/lib/icon-map';

const Ico = (Icon: React.FC<{ className?: string }>) => <Icon className="dfx-glyph" />;
import { FILES_CSS } from './tokens';

/**
 * The "My Files" page: header, folders-then-files grid or list, and every menu
 * that belongs to an item. All data and handlers come from the dashboard —
 * nothing here invents an action.
 */

export interface FilesPageProps {
  loading: boolean;
  error: string | null;
  currentFolder: string;
  folderName: string;
  searchQuery: string;
  filteredFolders: FolderItem[];
  filteredFiles: FileItemType[];
  viewMode: 'grid' | 'list' | 'compact';
  setViewMode: (v: 'grid' | 'list' | 'compact') => void;
  sortBy: string;
  onSortChange: (v: string) => void;
  onGoBack: () => void;
  onNavigateToFolder?: (path: string) => void;
  onOpenFolder: (f: FolderItem) => void;
  onOpenFolderInCbCode: (f: FolderItem) => void;
  onFileClick: (f: FileItemType) => void;
  onOpenFileInCbCode: (f: FileItemType) => void;
  onFileDownload: (f: FileItemType) => void;
  onFileDelete: (f: FileItemType) => void;
  onFileShare: (f: FileItemType) => void;
  onFileMoveToFolder: (f: FileItemType) => void;
  onFolderDelete: (f: FolderItem) => void;
  onFolderMove: (f: FolderItem) => void;
  onFolderShare: (f: FolderItem) => void;
  onRefresh: () => void;
  selectionMode: boolean;
  selectedFiles: Set<string>;
  onToggleSelection: () => void;
  onToggleSelect: (id: string) => void;
  onSelectAll: () => void;
  onCreateFolder: () => void;
  onUpload: () => void;
  onClearSearch: () => void;
  onNotes?: (f: FileItemType) => void;
  onEmbed?: (f: FileItemType) => void;
  onViewInfo: (f: FileItemType) => void;
  /** Owner of the rows on screen; actions that change them are hidden for files
      shared with this account. */
  currentUserId?: string;
}

const BATCH = 48;

const SORT_LABELS: Record<string, string> = {
  'date-desc': 'Newest',
  'date-asc': 'Oldest',
  'name-asc': 'Name A–Z',
  'name-desc': 'Name Z–A',
  'size-desc': 'Largest',
  'size-asc': 'Smallest',
};

const typeLabel = (file: FileItemType) => {
  const ext = file.name.split('.').pop();
  if (ext && ext !== file.name && ext.length <= 5) return ext.toUpperCase();
  return file.type ? file.type.split('/').pop()?.toUpperCase() || 'File' : 'File';
};

/** Short form so the list column never needs to clip: "4d ago", not "4 days ago". */
const compactAgo = (d: Date): string => {
  const seconds = (Date.now() - d.getTime()) / 1000;
  if (seconds < 45) return 'just now';
  const minutes = seconds / 60;
  if (minutes < 60) return `${Math.max(1, Math.round(minutes))}m ago`;
  const hours = minutes / 60;
  if (hours < 24) return `${Math.round(hours)}h ago`;
  const days = hours / 24;
  if (days < 7) return `${Math.round(days)}d ago`;
  if (days < 30) return `${Math.round(days / 7)}w ago`;
  if (days < 365) return `${Math.round(days / 30)}mo ago`;
  return `${Math.round(days / 365)}y ago`;
};

const whenOf = (iso?: string) => {
  const d = new Date(iso || Date.now());
  if (Number.isNaN(d.getTime())) return { rel: '', exact: '' };
  const future = d.getTime() > Date.now();
  return {
    rel: future
      ? formatDistanceToNow(d, { addSuffix: true }).replace('about ', '')
      : compactAgo(d),
    exact: d.toLocaleString(),
  };
};

type Entry =
  | { kind: 'folder'; id: string; folder: FolderItem }
  | { kind: 'file'; id: string; file: FileItemType };

export const FilesPage: React.FC<FilesPageProps> = (p) => {
  const {
    loading, error, currentFolder, folderName, searchQuery,
    filteredFolders, filteredFiles, viewMode, setViewMode, sortBy, onSortChange,
    onGoBack, onNavigateToFolder, onOpenFolder, onOpenFolderInCbCode, onFileClick, onOpenFileInCbCode,
    onFileDownload, onFileDelete, onFileShare, onFileMoveToFolder,
    onFolderDelete, onFolderMove, onFolderShare, onRefresh,
    selectionMode, selectedFiles, onToggleSelection, onToggleSelect, onSelectAll,
    onCreateFolder, onUpload, onClearSearch, onNotes, onEmbed, onViewInfo,
    currentUserId,
  } = p;

  const list = viewMode === 'list';
  const palette = useIconTheme();
  const [menu, setMenu] = useState<MenuState>(null);
  const closeMenu = useCallback(() => setMenu(null), []);
  const [kbdIndex, setKbdIndex] = useState(-1);
  const [anchor, setAnchor] = useState<string | null>(null);
  const opened = useRef<{ id: string; at: number }>({ id: '', at: 0 });
  const gridRef = useRef<HTMLDivElement>(null);
  const lastMouseMove = useRef(0);
  const [visible, setVisible] = useState(BATCH);
  const sentinelRef = useRef<HTMLDivElement>(null);

  /* Folders first, then files, in one flow. */
  const entries: Entry[] = useMemo(() => [
    ...filteredFolders.map(f => ({ kind: 'folder' as const, id: f.id, folder: f })),
    ...filteredFiles.map(f => ({ kind: 'file' as const, id: f.id, file: f })),
  ], [filteredFolders, filteredFiles]);

  const resetKey = `${currentFolder}|${searchQuery}|${viewMode}`;
  useEffect(() => { setVisible(BATCH); }, [resetKey]);

  useEffect(() => {
    const sentinel = sentinelRef.current;
    if (!sentinel || !entries.length) return;
    const io = new IntersectionObserver((rows) => {
      if (rows[0]?.isIntersecting) {
        setVisible(v => Math.min(v + BATCH, entries.length));
      }
    }, { rootMargin: '600px' });
    io.observe(sentinel);
    return () => io.disconnect();
  }, [entries.length, visible]);

  /* ── Menus ───────────────────────────────────────────── */
  const fileMenu = (file: FileItemType, point: { x: number; y: number; pointer: boolean }) => {
    const when = whenOf(file.created_at).rel;
    /* The menu reads the row it was opened on: a shared file offers its sharing
       state instead of a bare "Share…", and only the owner gets the actions
       that move or delete the object. */
    const isShared = !!file.shared || !!file.is_public;
    const owned = !currentUserId || !file.user_id || file.user_id === currentUserId;
    const selected = selectedFiles.has(file.id);
    setMenu({
      ...point,
      id: file.id,
      title: when ? `${typeLabel(file)}, ${when}` : typeLabel(file),
      items: [
        { label: 'Open', icon: Ico(Eye), hint: '↵', run: () => onFileClick(file) },
        { label: 'Open in CbCode', icon: Ico(Code2), run: () => onOpenFileInCbCode(file) },
        { label: 'Download', icon: Ico(Download), hint: '⌘D', run: () => onFileDownload(file), divider: true },
        isShared
          ? { label: 'Manage sharing…', icon: Ico(Share2), hint: file.is_public ? 'Public' : 'Shared', run: () => onFileShare(file) }
          : { label: 'Share…', icon: Ico(Share2), run: () => onFileShare(file) },
        ...(owned ? [{ label: 'Move to…', icon: Ico(FolderInput), run: () => onFileMoveToFolder(file) }] : []),
        { label: 'Get Info', icon: Ico(Info), hint: '⌘I', run: () => onViewInfo(file), divider: true },
        ...(onNotes ? [{ label: 'Notes', icon: Ico(MessageSquare), run: () => onNotes(file) }] : []),
        ...(onEmbed ? [{ label: 'Embed…', icon: Ico(Code), run: () => onEmbed(file) }] : []),
        {
          label: selected ? 'Deselect' : 'Select',
          icon: Ico(selected ? CheckSquare : Square),
          hint: '⌘ Click',
          run: () => onToggleSelect(file.id),
        },
        ...(owned ? [{ label: 'Move to Trash', icon: Ico(Trash2), hint: '⌫', tone: 'danger' as const, run: () => onFileDelete(file), divider: true }] : []),
      ] as MenuItem[],
    });
  };

  const folderMenu = (folder: FolderItem, point: { x: number; y: number; pointer: boolean }) => {
    const when = whenOf(folder.created_at).rel;
    setMenu({
      ...point,
      id: folder.id,
      title: when ? `Folder, ${when}` : 'Folder',
      items: [
        { label: 'Open', icon: Ico(FolderOpen), hint: '↵', run: () => onOpenFolder(folder) },
        { label: 'Open in CbCode', icon: Ico(Code2), run: () => onOpenFolderInCbCode(folder) },
        { label: 'Share…', icon: Ico(Share2), run: () => onFolderShare(folder), divider: true },
        { label: 'Move to…', icon: Ico(FolderInput), run: () => onFolderMove(folder) },
        { label: 'Delete', icon: Ico(Trash2), tone: 'danger' as const, run: () => onFolderDelete(folder), divider: true },
      ] as MenuItem[],
    });
  };

  const areaMenu = (point: { x: number; y: number; pointer: boolean }) => {
    setMenu({
      ...point,
      title: 'This folder',
      items: [
        { label: 'New folder', icon: Ico(FolderPlus), hint: '⌘⇧N', run: () => onCreateFolder() },
        {
          label: list ? 'View as grid' : 'View as list',
          icon: Ico(list ? LayoutGrid : LayoutList),
          hint: '⌘1',
          run: () => setViewMode(list ? 'grid' : 'list'),
          divider: true,
        },
        ...(total > 0 ? [{ label: 'Select all', icon: Ico(CheckSquare), hint: '⌘A', run: () => onSelectAll() }] : []),
        ...(selectedFiles.size > 0 ? [{ label: `Deselect ${selectedFiles.size}`, icon: Ico(Square), run: () => onToggleSelection() }] : []),
      ] as MenuItem[],
    });
  };

  /* A folder opens on a single click (as it always has); the click, the double
     click and Enter all land here, so collapse repeats. */
  const openFolderOnce = (folder: FolderItem) => {
    const now = Date.now();
    if (opened.current.id === folder.id && now - opened.current.at < 400) return;
    opened.current = { id: folder.id, at: now };
    onOpenFolder(folder);
  };

  const menuFromButton = (entryId: string, el: HTMLElement) => {
    const r = el.getBoundingClientRect();
    const point = { x: r.left, y: r.bottom, pointer: false };
    const folder = filteredFolders.find(f => f.id === entryId);
    if (folder) return folderMenu(folder, point);
    const file = filteredFiles.find(f => f.id === entryId);
    if (file) return fileMenu(file, point);
  };

  /* ── Keyboard: arrows move, Enter opens ──────────────── */
  useEffect(() => {
    const handler = (e: KeyboardEvent) => {
      const target = e.target as HTMLElement;
      if (target.tagName === 'INPUT' || target.tagName === 'TEXTAREA' || target.isContentEditable) return;
      if (!['ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight', 'Enter'].includes(e.key)) return;
      if (target.closest?.('[role="menu"], [role="dialog"], [role="alertdialog"], [role="listbox"], [role="tablist"], [role="combobox"], select')) return;
      if (e.key === 'Enter') {
        const control = target.closest?.('button, a[href], summary, [role="button"], [role="checkbox"], [role="switch"], [role="menuitem"]');
        if (control && !control.hasAttribute('data-kbd-item')) return;
      }
      if (Date.now() - lastMouseMove.current < 800) {
        if (kbdIndex >= 0) setKbdIndex(-1);
        return;
      }
      const total = entries.length;
      if (!total) return;

      const cols = list ? 1 : Math.max(1, Math.floor((gridRef.current?.clientWidth || 1200) / 152));
      let next = kbdIndex < 0 ? 0 : kbdIndex;
      switch (e.key) {
        case 'ArrowRight': e.preventDefault(); next = Math.min(total - 1, next + 1); break;
        case 'ArrowLeft': e.preventDefault(); next = Math.max(0, next - 1); break;
        case 'ArrowDown': e.preventDefault(); next = Math.min(total - 1, next + cols); break;
        case 'ArrowUp': e.preventDefault(); next = Math.max(0, next - cols); break;
        case 'Enter': {
          e.preventDefault();
          const entry = entries[next];
          if (!entry) return;
          if (entry.kind === 'folder') onOpenFolder(entry.folder);
          else onFileClick(entry.file);
          return;
        }
      }
      setKbdIndex(next);
      const nodes = gridRef.current?.querySelectorAll<HTMLElement>('[data-kbd-item]');
      const node = nodes?.[next];
      if (node) {
        node.focus({ preventScroll: true });
        node.scrollIntoView({ block: 'nearest', behavior: 'smooth' });
      }
    };
    document.addEventListener('keydown', handler);
    return () => document.removeEventListener('keydown', handler);
  }, [entries, kbdIndex, list, onOpenFolder, onFileClick]);

  const onMouseMove = useCallback(() => {
    lastMouseMove.current = Date.now();
    setKbdIndex(-1);
  }, []);

  const shown = entries.slice(0, visible);
  const total = entries.length;
  const isEmpty = !loading && !error && total === 0;

  return (
    <div className="df-root">
      <style>{FILES_CSS}</style>

      <div
        className="df-main"
        onMouseMove={onMouseMove}
        onContextMenu={(e) => {
          const el = e.target as HTMLElement;
          if (el.closest('[data-ctx-id], [data-ctx-more], [role="menu"]')) return;
          e.preventDefault();
          areaMenu({ x: e.clientX, y: e.clientY, pointer: true });
        }}
      >
        <header className="df-head">
          <div className="df-head-l">
            {currentFolder && (
              <button type="button" className="df-tool df-tool-ico" onClick={onGoBack} aria-label="Back" title="Back">
                <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor"
                  strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                  <path d="M14.5 6.5L9 12l5.5 5.5" />
                </svg>
              </button>
            )}
            <div className="df-head-t">
              {currentFolder && (
                <nav className="df-crumbs" aria-label="Folder path">
                  <button type="button" onClick={() => onNavigateToFolder?.('')}>All files</button>
                  {currentFolder.split('/').filter(Boolean).map((seg, i, all) => {
                    const path = all.slice(0, i + 1).join('/');
                    const last = i === all.length - 1;
                    return (
                      <span key={path}>
                        <span className="df-crumb-sep" aria-hidden="true">/</span>
                        <button
                          type="button"
                          aria-current={last ? 'page' : undefined}
                          onClick={() => onNavigateToFolder?.(path)}
                        >
                          {seg}
                        </button>
                      </span>
                    );
                  })}
                </nav>
              )}
              <h1 key={`t-${currentFolder}`} className="df-title df-in-title">{folderName}</h1>
              <p className="df-sub">
                {loading ? 'Loading…' : `${total} ${total === 1 ? 'item' : 'items'}`}
                <span aria-hidden="true">·</span>
                {SORT_LABELS[sortBy] || 'Newest'}
              </p>
            </div>
          </div>

          <div className="df-tools">
            <DropdownMenu>
              <DropdownMenuTrigger asChild>
                <button
                  type="button"
                  className="df-tool df-tool-label"
                  aria-label={`Sort by ${SORT_LABELS[sortBy] || 'name'}`}
                >
                  <ArrowUpDown size={13} aria-hidden="true" />
                  {SORT_LABELS[sortBy] || 'Sort'}
                  <ChevronDown size={11} className="df-tool-chev" aria-hidden="true" />
                </button>
              </DropdownMenuTrigger>
              <DropdownMenuContent align="end" className="w-44">
                {Object.entries(SORT_LABELS).map(([value, label]) => (
                  <DropdownMenuItem key={value} onClick={() => onSortChange(value)} className="text-[13px]">
                    {label}
                    {sortBy === value && <Check className="ml-auto h-3.5 w-3.5" />}
                  </DropdownMenuItem>
                ))}
              </DropdownMenuContent>
            </DropdownMenu>

            <button
              type="button"
              className="df-tool df-tool-label"
              onClick={onToggleSelection}
              aria-pressed={selectionMode}
              title={selectionMode ? 'Exit selection' : 'Select files'}
            >
              {selectionMode ? <CheckSquare size={13} aria-hidden="true" /> : <Square size={13} aria-hidden="true" />}
              {selectionMode ? 'Done' : 'Select'}
            </button>

            <div className="df-seg" role="group" aria-label="View">
              <button
                type="button"
                className="df-tool df-tool-ico"
                onClick={() => setViewMode('grid')}
                aria-pressed={!list}
                aria-label="Grid view"
                title="Grid view"
              >
                <LayoutGrid size={14} aria-hidden="true" />
              </button>
              <button
                type="button"
                className="df-tool df-tool-ico"
                onClick={() => setViewMode('list')}
                aria-pressed={list}
                aria-label="List view"
                title="List view"
              >
                <LayoutList size={14} aria-hidden="true" />
              </button>
            </div>

            <button type="button" className="df-tool df-tool-ico" onClick={onRefresh} aria-label="Refresh" title="Refresh">
              <RotateCw size={14} aria-hidden="true" />
            </button>
          </div>
        </header>

        {error && (
          <div className="df-error" role="alert">
            <span>{error}</span>
            <button type="button" className="df-b" onClick={onRefresh}>Retry</button>
          </div>
        )}

        {!error && loading && (
          <div className="df-grid" data-list={list ? 'true' : undefined} aria-busy="true" aria-live="polite">
            {Array.from({ length: 12 }).map((_, i) => (
              <div key={i} className="df-skel" style={{ height: list ? 44 : 148, animationDelay: `${i * 60}ms` }} />
            ))}
            <span className="sr-only">Loading files…</span>
          </div>
        )}

        {!error && !loading && total > 0 && (
          <div key={`g-${currentFolder}-${viewMode}`} ref={gridRef}>
            {list && (
              <div className="df-listhead" aria-hidden="true" style={{ marginTop: 32 }}>
                <span />
                <span>Name</span>
                <span>Added</span>
                <span style={{ textAlign: 'right' }}>Size</span>
                <span />
              </div>
            )}
            <div className="df-grid" data-list={list ? 'true' : undefined} style={list ? { marginTop: 0 } : undefined}>
              {shown.map((entry, i) => {
                if (entry.kind === 'folder') {
                  const f = entry.folder;
                  const fWhen = f.created_at ? whenOf(f.created_at) : null;
                  return (
                    <Cell
                      key={f.id}
                      id={f.id}
                      name={f.name}
                      isFolder
                      list={list}
                      index={i}
                      selected={anchor === f.id}
                      menuOpen={menu?.id === f.id}
                      when={fWhen?.rel}
                      exactWhen={fWhen?.exact}
                      onSelect={() => openFolderOnce(f)}
                      onOpen={() => openFolderOnce(f)}
                      onMenu={(pt) => folderMenu(f, pt)}
                      onMenuFromButton={(el) => menuFromButton(f.id, el)}
                    />
                  );
                }
                const file = entry.file;
                const when = whenOf(file.created_at);
                const isSelected = selectedFiles.has(file.id);
                return (
                  <Cell
                    key={file.id}
                    id={file.id}
                    name={file.name}
                    isFolder={false}
                    list={list}
                    index={i}
                    selected={isSelected || anchor === file.id}
                    menuOpen={menu?.id === file.id}
                    shared={file.shared}
                    mime={file.type}
                    when={when.rel}
                    exactWhen={when.exact}
                    size={formatBytes(file.size)}
                    onSelect={() => {
                      setAnchor(file.id);
                      if (selectionMode) onToggleSelect(file.id);
                    }}
                    onOpen={() => {
                      if (selectionMode) onToggleSelect(file.id);
                      else onFileClick(file);
                    }}
                    onMenu={(pt) => fileMenu(file, pt)}
                    onMenuFromButton={(el) => menuFromButton(file.id, el)}
                  />
                );
              })}
            </div>

            {visible < total && (
              <div ref={sentinelRef} aria-hidden="true" style={{ height: 1 }} />
            )}
            {visible < total && (
              <div style={{ display: 'flex', justifyContent: 'center', padding: '16px 0' }}>
                <button type="button" className="df-b" style={{ fontSize: 10 }} onClick={() => setVisible(v => Math.min(v + BATCH, total))}>
                  Show more ({total - visible} left)
                </button>
              </div>
            )}
          </div>
        )}

        {isEmpty && (
          <div className="df-empty">
            <img
              className="df-empty-art"
              src={`/icons/pebble/folder-${palette.key}.svg`}
              width={64}
              height={64}
              alt=""
              draggable={false}
            />
            <p className="df-empty-title">
              {searchQuery ? `No results for “${searchQuery}”` : currentFolder ? 'This folder is empty' : 'Nothing here yet'}
            </p>
            <p className="df-empty-hint">
              {searchQuery
                ? 'Try another name, or clear the search to see everything.'
                : 'Drop files anywhere on this page, or upload to get started.'}
            </p>
            <button type="button" className="df-empty-cta" onClick={searchQuery ? onClearSearch : onUpload}>
              {searchQuery ? 'Clear search' : 'Upload files'}
            </button>
          </div>
        )}

        <div className="df-foot" aria-hidden="true" />
      </div>

      <ItemContextMenu menu={menu} onClose={closeMenu} />
    </div>
  );
};

export default FilesPage;
