import React, { useEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { useNavigate } from 'react-router-dom';
import { cn } from '@/lib/utils';
import { motion, useReducedMotion } from 'framer-motion';
import { useKeyboardShortcutsContext } from '@/components/KeyboardShortcuts';
import {
  FileStack, Users, Trash2, Activity,
  Settings, Settings2, Star, Folder, Keyboard, LogOut, User,
  Inbox, Zap, Plus, Check, Briefcase, Bug,
  type Icon,
} from '@/lib/icon-map';
import SwitchAccountSheet from '@/components/SwitchAccountSheet';
import {
  PALETTES, PALETTE_ORDER, setIconTheme, useIconTheme,
} from '@/components/dashboard/file-icons';
import { DF, SPRING } from '@/components/dashboard/tokens';

/**
 * Desktop sidebar.
 *
 * 188px expanded / 68px collapsed, 20px 12px padding, 36px rows. A single
 * highlight pill slides between rows with a shared framer-motion layoutId.
 * The account row at the bottom opens one menu holding the workspace switcher
 * and every account action.
 */

export interface SidebarWorkspace {
  id: string;
  name: string;
}

interface SidebarProps {
  activeTab: string;
  onTabChange: (tab: string) => void;
  sidebarCollapsed: boolean;
  onToggleCollapse: () => void;
  user: { id?: string; email?: string } | null;
  profile: { full_name?: string | null; is_premium?: boolean; tier?: string | null } | null;
  bookmarks: Array<{ id?: string; name: string; path?: string; type?: string }>;
  onSearchOpen: () => void;
  onSignOut: () => void;
  currentFolder: string;
  onNavigateToFolder: (path: string) => void;
  workspaces?: SidebarWorkspace[];
  activeWorkspaceId?: string | null;
  onSwitchWorkspace?: (id: string) => void;
  onCreateWorkspace?: () => void;
  canAdministerWorkspace?: boolean;
  onOpenCollaborators?: () => void;
  onOpenWorkspaceSettings?: () => void;
  onReportBug?: () => void;
}

type NavDef = { id: string; label: string; icon: Icon; hint?: string };

/* Files first: it is where the workspace lands and where most work happens.
   The three clusters are the mental model — find, automate, administer —
   so the rail stays scannable as tabs are added. */
const NAV_GROUPS: { label: string; items: NavDef[] }[] = [
  {
    label: 'Library',
    items: [
      { id: 'files', label: 'My files', icon: Folder, hint: 'G F' },
      { id: 'shared', label: 'Shared', icon: Users, hint: 'G S' },
      { id: 'trash', label: 'Trash', icon: Trash2, hint: 'G T' },
    ],
  },
  {
    label: 'Automate',
    items: [
      { id: 'scripts', label: 'SquidActions', icon: Zap, hint: 'G A' },
      { id: 'file-requests', label: 'File Requests', icon: Inbox, hint: 'G R' },
    ],
  },
  {
    label: 'Workspace',
    items: [
      { id: 'analytics', label: 'Analytics', icon: Activity, hint: 'G N' },
      { id: 'settings', label: 'Settings', icon: Settings, hint: 'G ,' },
    ],
  },
];

const ICON_TAP = { type: 'spring' as const, stiffness: 600, damping: 16 };

function Row({
  item, active, collapsed, reduce, onSelect,
}: {
  item: NavDef; active: boolean; collapsed: boolean; reduce: boolean; onSelect: (id: string) => void;
}) {
  return (
    <button
      type="button"
      data-sb-item=""
      onClick={() => onSelect(item.id)}
      title={collapsed ? item.label : undefined}
      aria-label={collapsed ? item.label : undefined}
      aria-current={active ? 'page' : undefined}
      className={cn('sb-row', collapsed && 'sb-row-icon', active && 'sb-row-on')}
    >
      {active && (
        <motion.span
          layoutId="sb-pill"
          className="sb-pill"
          transition={reduce ? { duration: 0 } : SPRING}
          aria-hidden="true"
        />
      )}
      <motion.span className="sb-ico" whileTap={reduce ? undefined : { scale: 0.78 }} transition={ICON_TAP}>
        <item.icon size={18} strokeWidth={1.5} />
      </motion.span>
      {!collapsed && <span className="sb-label">{item.label}</span>}
      {!collapsed && item.hint && <span className="sb-hint" aria-hidden="true">{item.hint}</span>}
    </button>
  );
}

export const EnterpriseSidebar: React.FC<SidebarProps> = ({
  activeTab, onTabChange, sidebarCollapsed, onToggleCollapse,
  user, profile, bookmarks, onSearchOpen: _onSearchOpen, onSignOut,
  currentFolder: _currentFolder, onNavigateToFolder,
  workspaces = [], activeWorkspaceId = null, onSwitchWorkspace,
  onCreateWorkspace, canAdministerWorkspace = false,
  onOpenCollaborators, onOpenWorkspaceSettings, onReportBug,
}) => {
  const navigate = useNavigate();
  const { setOverlayOpen } = useKeyboardShortcutsContext();
  const reduce = !!useReducedMotion();
  const collapsed = sidebarCollapsed;
  const [switchOpen, setSwitchOpen] = useState(false);
  const [accountOpen, setAccountOpen] = useState(false);
  const accountRef = useRef<HTMLDivElement>(null);
  const navRef = useRef<HTMLElement>(null);
  const fileIcons = useIconTheme();

  /* Display scale: persisted choice overrides the automatic large-screen step. */
  const [scale, setScale] = useState<string>(() => {
    try { return localStorage.getItem('sq.ui.scale') || ''; } catch { return ''; }
  });
  useEffect(() => {
    const root = document.documentElement;
    if (scale) root.setAttribute('data-scale', scale);
    else root.removeAttribute('data-scale');
    try {
      if (scale) localStorage.setItem('sq.ui.scale', scale);
      else localStorage.removeItem('sq.ui.scale');
    } catch { /* private mode */ }
    // AppTheme re-reads the computed zoom on resize.
    window.dispatchEvent(new Event('resize'));
  }, [scale]);

  const planLabel = profile?.is_premium
    ? (profile?.tier === 'supporter-plus' ? 'Supporter+' : 'Supporter')
    : 'Free';
  useEffect(() => {
    if (!accountOpen) return;
    const onDown = (e: PointerEvent) => {
      const t = e.target as Node;
      if (accountRef.current?.contains(t)) return;
      if ((t as HTMLElement).closest?.('[aria-haspopup="menu"]')) return;
      setAccountOpen(false);
    };
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') setAccountOpen(false); };
    document.addEventListener('pointerdown', onDown);
    document.addEventListener('keydown', onKey);
    return () => {
      document.removeEventListener('pointerdown', onDown);
      document.removeEventListener('keydown', onKey);
    };
  }, [accountOpen]);

  const displayName = profile?.full_name || user?.email?.split('@')[0] || 'User';
  const initial = displayName.charAt(0).toUpperCase();
  const activeWorkspace = workspaces.find(w => w.id === activeWorkspaceId);

  const onNavKeyDown = (e: React.KeyboardEvent<HTMLElement>) => {
    if (!['ArrowDown', 'ArrowUp', 'Home', 'End'].includes(e.key)) return;
    const items = Array.from(navRef.current?.querySelectorAll<HTMLElement>('[data-sb-item]') ?? []);
    if (!items.length) return;
    const i = items.indexOf(document.activeElement as HTMLElement);
    let next = i;
    if (e.key === 'ArrowDown') next = i < 0 ? 0 : Math.min(items.length - 1, i + 1);
    else if (e.key === 'ArrowUp') next = i < 0 ? items.length - 1 : Math.max(0, i - 1);
    else if (e.key === 'Home') next = 0;
    else next = items.length - 1;
    e.preventDefault();
    e.stopPropagation();
    items[next]?.focus();
  };

  return (
    <aside
      aria-label="Workspace sidebar"
      className="sb-rail"
      style={{ width: collapsed ? 68 : 188 }}
    >
      <style>{SB_CSS}</style>

      <button
        type="button"
        onClick={onToggleCollapse}
        aria-label={collapsed ? 'Expand sidebar' : 'Collapse sidebar'}
        aria-expanded={!collapsed}
        title={collapsed ? 'Expand sidebar' : 'Collapse sidebar'}
        className="sb-toggle"
      >
        <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor"
          strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
          <rect x="3.5" y="4.5" width="17" height="15" rx="3.2" />
          <path d="M9.75 4.5v15" />
        </svg>
      </button>

      <nav ref={navRef} aria-label="Primary" onKeyDown={onNavKeyDown} className="sb-nav">
        {NAV_GROUPS.map((group) => (
          <div key={group.label} className="sb-group">
            {!collapsed && <div className="sb-group-l">{group.label}</div>}
            {group.items.map((item) => (
              <Row key={item.id} item={item} active={activeTab === item.id} collapsed={collapsed}
                onSelect={onTabChange} reduce={reduce} />
            ))}
          </div>
        ))}

        {onReportBug && (
          <button
            type="button"
            onClick={onReportBug}
            title={collapsed ? 'Report a bug' : undefined}
            aria-label={collapsed ? 'Report a bug' : undefined}
            className={cn('sb-row', collapsed && 'sb-row-icon')}
          >
            <span className="sb-ico"><Bug size={18} strokeWidth={1.5} /></span>
            {!collapsed && <span className="sb-label">Report a bug</span>}
          </button>
        )}

        {bookmarks.length > 0 && (
          <>
            {!collapsed && <span className="sb-sec">Saved</span>}
            {bookmarks.map((b) => (
              <button
                key={b.id || b.path || b.name}
                type="button"
                data-sb-item=""
                onClick={() => onNavigateToFolder(b.path || '')}
                title={collapsed ? b.name : undefined}
                aria-label={collapsed ? b.name : undefined}
                className={cn('sb-row', collapsed && 'sb-row-icon')}
              >
                <span className="sb-ico">
                  {b.type === 'folder' ? <Folder size={18} strokeWidth={1.5} /> : <FileStack size={18} strokeWidth={1.5} />}
                </span>
                {!collapsed && <span className="sb-label">{b.name}</span>}
              </button>
            ))}
          </>
        )}
      </nav>

      <div className="sb-foot">
        <button
          type="button"
          aria-label={`Account menu, ${displayName}`}
          aria-haspopup="menu"
          aria-expanded={accountOpen}
          title={collapsed ? displayName : undefined}
          onClick={() => setAccountOpen(v => !v)}
          className={cn('sb-row sb-account', collapsed && 'sb-row-icon', accountOpen && 'sb-row-on')}
        >
          <span className="sb-ico">
            <span className="sb-avatar" aria-hidden="true">{initial}</span>
          </span>
          {!collapsed && (
            <>
              <span className="sb-label">{displayName}</span>
              <svg className="sb-caret" width="11" height="11" viewBox="0 0 24 24" fill="none"
                stroke="currentColor" strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"
                style={{ transform: accountOpen ? 'rotate(180deg)' : 'none', transition: 'transform .2s' }}>
                <path d="M6 9.5l6 6 6-6" />
              </svg>
            </>
          )}
        </button>

        {accountOpen && createPortal(
          <div
            ref={accountRef}
            role="menu"
            aria-label="Account"
            className="sb-panel"
            style={{ left: (collapsed ? 68 : 188) + 10 }}
          >
            <div className="sb-panel-head">
              <span className="sb-avatar h-7 w-7 text-[12px]" aria-hidden="true">{initial}</span>
              <div className="min-w-0 flex-1">
                <p className="truncate text-[13px] font-medium text-foreground">{profile?.full_name || 'User'}</p>
                <p className="truncate text-[11.5px] text-muted-foreground">{user?.email}</p>
              </div>
              <span className="sb-plan">{planLabel}</span>
            </div>

            <p className="sb-sec-sm">Workspace</p>
            <div className="sb-ws-list">
              {workspaces.map((w) => (
                <button
                  key={w.id}
                  type="button"
                  role="menuitem"
                  onClick={() => { onSwitchWorkspace?.(w.id); setAccountOpen(false); }}
                  aria-current={w.id === activeWorkspaceId ? 'true' : undefined}
                  className={cn('sb-item', w.id === activeWorkspaceId && 'sb-item-on')}
                >
                  <Briefcase className="h-3.5 w-3.5 shrink-0 opacity-70" />
                  <span className="min-w-0 flex-1 truncate">{w.name}</span>
                  {w.id === activeWorkspaceId && <Check className="h-3.5 w-3.5 shrink-0" />}
                </button>
              ))}
              {workspaces.length === 0 && <p className="sb-item sb-item-muted">Default workspace</p>}
            </div>

            {activeWorkspace && canAdministerWorkspace && (
              <>
                <button type="button" role="menuitem" className="sb-item"
                  onClick={() => { setAccountOpen(false); onOpenCollaborators?.(); }}>
                  <Users className="h-3.5 w-3.5 shrink-0 opacity-70" /><span>Collaborators</span>
                </button>
                <button type="button" role="menuitem" className="sb-item"
                  onClick={() => { setAccountOpen(false); onOpenWorkspaceSettings?.(); }}>
                  <Settings2 className="h-3.5 w-3.5 shrink-0 opacity-70" /><span>Workspace settings</span>
                </button>
              </>
            )}
            <button type="button" role="menuitem" className="sb-item"
              onClick={() => { setAccountOpen(false); onCreateWorkspace?.(); }}>
              <Plus className="h-3.5 w-3.5 shrink-0 opacity-70" /><span>Create workspace</span>
            </button>
            <button type="button" role="menuitem" className="sb-item"
              onClick={() => { setAccountOpen(false); navigate('/pricing'); }}>
              <Star className="h-3.5 w-3.5 shrink-0 opacity-70" />
              <span>{profile?.is_premium ? 'Manage plan' : 'Upgrade plan'}</span>
            </button>

            <div className="sb-div" />

            <div className="sb-field">
              <p className="sb-sec-sm">Display size</p>
              <div className="sb-seg">
                {([['compact', 'S'], ['default', 'M'], ['large', 'L'], ['xlarge', 'XL']] as const).map(([v, label]) => (
                  <button key={v} type="button" onClick={() => setScale(v === 'default' ? '' : v)}
                    aria-pressed={(scale || 'default') === v}
                    className={cn('sb-seg-btn', (scale || 'default') === v && 'sb-seg-on')}>
                    {label}
                  </button>
                ))}
              </div>
            </div>

            <div className="sb-field">
              <p className="sb-sec-sm">File icons</p>
              <div className="sb-swatches" role="radiogroup" aria-label="File icon colour">
                {PALETTE_ORDER.map((key) => {
                  const palette = PALETTES[key];
                  const active = fileIcons.key === key;
                  return (
                    <button
                      key={key}
                      type="button"
                      role="radio"
                      aria-checked={active}
                      aria-label={palette.label}
                      title={palette.label}
                      onClick={() => setIconTheme(key)}
                      className={cn('sb-swatch', active && 'sb-swatch-on')}
                      style={{ background: `linear-gradient(150deg, ${palette.light}, ${palette.base} 55%, ${palette.deep})` }}
                    />
                  );
                })}
              </div>
              <p className="sb-swatch-label">
                <img src={`/icons/pebble/folder-${fileIcons.key}.svg`} width={14} height={14} alt="" />
                {fileIcons.label}
              </p>
            </div>

            <div className="sb-div" />

            <button type="button" role="menuitem" className="sb-item"
              onClick={() => { setAccountOpen(false); setOverlayOpen(true); }}>
              <Keyboard className="h-3.5 w-3.5 shrink-0 opacity-70" /><span>Keyboard shortcuts</span>
            </button>
            <button type="button" role="menuitem" className="sb-item"
              onClick={() => { setAccountOpen(false); setSwitchOpen(true); }}>
              <User className="h-3.5 w-3.5 shrink-0 opacity-70" /><span>Switch account</span>
            </button>
            <button type="button" role="menuitem" className="sb-item sb-item-danger"
              onClick={() => { setAccountOpen(false); onSignOut(); }}>
              <LogOut className="h-3.5 w-3.5 shrink-0" /><span>Sign out</span>
            </button>
          </div>,
          document.body,
        )}
      </div>

      <SwitchAccountSheet open={switchOpen} onOpenChange={setSwitchOpen} />
    </aside>
  );
};

export default EnterpriseSidebar;

const SB_CSS = `
.sb-rail {
  display: flex; flex-shrink: 0; flex-direction: column;
  padding: 18px 10px 14px;
  background: rgba(255,255,255,.014);
  border-right: 1px solid ${DF.hairline};
  color: ${DF.text}; font: 13px/1.4 var(--font-ui);
  transition: width .45s var(--ease-out);
  user-select: none; -webkit-user-select: none;
}
.sb-toggle {
  align-self: flex-start; display: inline-flex; align-items: center; justify-content: center;
  width: 32px; min-width: 32px; height: 32px; margin: 0 0 18px 4px;
  border: 0; border-radius: 8px; background: transparent; color: ${DF.textDim};
  cursor: pointer;
  transition: transform .45s var(--ease-out), background-color .2s, color .2s;
}
.sb-toggle:hover { background: ${DF.hover}; color: ${DF.text}; }
.sb-toggle:active { transform: scale(.93); }
.sb-toggle:focus-visible { outline: 1px solid rgba(255,255,255,.3); outline-offset: 1px; }
.sb-nav { display: flex; flex-direction: column; gap: 14px; overflow-y: auto; overflow-x: hidden; }
.sb-nav::-webkit-scrollbar { width: 0; height: 0; }
.sb-group { display: flex; flex-direction: column; gap: 1px; }
.sb-group-l {
  padding: 0 9px; margin-bottom: 4px;
  font: 500 var(--text-label)/1.2 var(--font-mono);
  letter-spacing: var(--tracking-label); text-transform: uppercase;
  color: rgba(255,255,255,.28);
}
.sb-row {
  position: relative; display: flex; align-items: center; gap: 11px;
  width: 100%; height: 32px; min-height: 32px; padding: 0 9px;
  border: 0; border-radius: var(--radius-control); background: transparent; color: ${DF.textDim};
  font: inherit; text-align: left; cursor: pointer;
  transition: color var(--dur-state) var(--ease-out), background-color var(--dur-state) var(--ease-out);
}
.sb-row:hover { color: ${DF.text}; background: rgba(255,255,255,.035); }
.sb-row:focus-visible { outline: 2px solid var(--color-focus); outline-offset: -2px; }
.sb-row-on { color: ${DF.text}; }
.sb-row-on .sb-label { font-weight: 500; }
.sb-row-icon { justify-content: center; padding: 0; }
/* The active tab is marked by a paper edge, not a filled pill: the eye can
   find it from anywhere in the rail without a second surface. */
.sb-pill {
  position: absolute; inset: 0; border-radius: var(--radius-control);
  background: rgba(255,255,255,.055);
}
.sb-pill::before {
  content: ''; position: absolute; left: 0; top: 50%; transform: translateY(-50%);
  width: 2px; height: 15px; border-radius: 2px; background: var(--color-accent);
}
/* Shortcut hint: the rail teaches its own navigation on hover/focus. */
.sb-hint {
  position: relative; z-index: 1; margin-left: auto; flex: none;
  font: 400 10px/1 var(--font-mono); letter-spacing: .04em;
  color: rgba(255,255,255,.22); opacity: 0;
  transition: opacity var(--dur-state) var(--ease-out);
}
.sb-row:hover .sb-hint, .sb-row:focus-visible .sb-hint { opacity: 1; }
.sb-ico { position: relative; z-index: 1; display: grid; place-items: center; flex: none; }
.sb-row-on .sb-ico { color: ${DF.text}; }
.sb-label {
  position: relative; z-index: 1; flex: 1; min-width: 0; overflow: hidden;
  white-space: nowrap; text-overflow: ellipsis; font-size: 13px; letter-spacing: -.003em;
}
.sb-div { height: 1px; margin: 10px 8px; background: ${DF.hairline}; flex: none; }
.sb-sec {
  margin: 16px 0 6px; padding: 0 9px;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 9.5px; letter-spacing: .14em; text-transform: uppercase;
  color: rgba(255,255,255,.3);
}
.sb-foot { position: relative; }
.sb-panel {
  position: fixed; bottom: 10px; z-index: 130;
  width: 286px;
  /* html is zoomed by --sq-scale, so vh has to be divided by it or the panel
     grows past the bottom of the window. */
  max-height: calc(100vh / var(--sq-scale, 1) - 20px);
  overflow-y: auto; overscroll-behavior: contain;
  padding: 6px; border-radius: 14px;
  border: 1px solid rgba(255,255,255,.09);
  background: rgba(20,20,21,.94);
  -webkit-backdrop-filter: blur(22px) saturate(1.3); backdrop-filter: blur(22px) saturate(1.3);
  box-shadow: inset 0 1px 0 rgba(255,255,255,.05), 0 24px 60px -24px rgba(0,0,0,.85);
  animation: sb-panel-in .16s cubic-bezier(.2,.8,.2,1);
}
.sb-panel::-webkit-scrollbar { width: 6px; }
.sb-panel::-webkit-scrollbar-thumb { border-radius: 3px; background: rgba(255,255,255,.14); }
@keyframes sb-panel-in { from { opacity: 0; transform: translateY(6px) scale(.985); } to { opacity: 1; transform: none; } }
.sb-panel-head { display: flex; align-items: center; gap: 10px; padding: 8px 8px 10px; }
.sb-plan {
  flex: none; padding: 1px 6px; border-radius: 5px; border: 1px solid rgba(255,255,255,.1);
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 9px; letter-spacing: .1em; text-transform: uppercase; color: rgba(255,255,255,.5);
}
.sb-sec-sm {
  margin: 8px 0 4px; padding: 0 8px;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 9.5px; letter-spacing: .12em; text-transform: uppercase; color: rgba(255,255,255,.32);
}
.sb-ws-list { max-height: 148px; overflow-y: auto; }
.sb-ws-list::-webkit-scrollbar { width: 5px; }
.sb-ws-list::-webkit-scrollbar-thumb { border-radius: 3px; background: rgba(255,255,255,.12); }
.sb-item {
  display: flex; align-items: center; gap: 9px; width: 100%;
  padding: 7px 8px; border: 0; border-radius: 8px; background: transparent;
  color: rgba(255,255,255,.72); font: inherit; font-size: 12.5px; text-align: left; cursor: pointer;
  transition: background-color .15s, color .15s;
}
.sb-item:hover { background: rgba(255,255,255,.06); color: #fff; }
.sb-item-on { background: rgba(255,255,255,.075); color: #fff; }
.sb-item-muted { color: rgba(255,255,255,.4); cursor: default; }
.sb-item-danger { color: rgba(229,121,111,.9); }
.sb-item-danger:hover { background: rgba(229,121,111,.12); color: #ff9d93; }
.sb-field { padding: 2px 8px 6px; }
.sb-seg { display: flex; gap: 2px; padding: 2px; border-radius: 8px; background: rgba(255,255,255,.05); }
.sb-seg-btn {
  flex: 1; height: 24px; border: 0; border-radius: 6px; background: transparent;
  color: rgba(255,255,255,.55); font: inherit; font-size: 11px; cursor: pointer;
  transition: background-color .15s, color .15s;
}
.sb-seg-btn:hover { color: #fff; }
.sb-seg-on { background: rgba(255,255,255,.14); color: #fff; }
.sb-swatches { display: flex; flex-wrap: wrap; gap: 7px; padding: 2px 0; }
.sb-swatch {
  width: 18px; height: 18px; border-radius: 50%; border: 0; cursor: pointer;
  box-shadow: 0 0 0 1px rgba(255,255,255,.12);
  transition: transform .15s, box-shadow .15s;
}
.sb-swatch:hover { transform: scale(1.12); }
.sb-swatch-on { box-shadow: 0 0 0 2px #141415, 0 0 0 3.5px rgba(255,255,255,.75); }
.sb-swatch-label { margin-top: 6px; display: flex; align-items: center; gap: 6px; font-size: 11px; color: rgba(255,255,255,.45); }
.sb-menu {
  /* Radix publishes the space its collision logic measured; honouring it keeps
     the menu inside the window instead of guessing a height. */
  max-height: var(--radix-dropdown-menu-content-available-height, 70vh);
  overflow-y: auto; overscroll-behavior: contain;
}
.sb-menu::-webkit-scrollbar { width: 6px; }
.sb-menu::-webkit-scrollbar-thumb { border-radius: 3px; background: rgba(255,255,255,.14); }
.sb-foot { margin-top: auto; padding-top: 8px; border-top: 1px solid ${DF.hairline}; }
.sb-account { color: ${DF.text}; }
.sb-caret { position: relative; z-index: 1; opacity: .45; flex: none; }
.sb-avatar {
  display: grid; place-items: center; width: 22px; height: 22px; border-radius: 50%;
  background: rgba(255,255,255,.13); color: ${DF.text};
  font-size: 10.5px; font-weight: 550; line-height: 1; letter-spacing: 0;
}
@media (prefers-reduced-motion: reduce) {
  .sb-rail, .sb-row, .sb-toggle { transition-duration: 0.01ms !important; }
}
`;
