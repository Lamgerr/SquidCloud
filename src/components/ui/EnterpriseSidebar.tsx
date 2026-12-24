import React, { useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { cn } from '@/lib/utils';
import { motion, useReducedMotion } from 'framer-motion';
import { useKeyboardShortcutsContext } from '@/components/KeyboardShortcuts';
import {
  FileStack, Users, Trash2, Activity,
  Settings, Settings2, Star, Folder, Keyboard, LogOut, User,
  Inbox, Zap, Lock, Plus, Check, Briefcase,
  type Icon,
} from '@/lib/icon-map';
import {
  DropdownMenu, DropdownMenuContent, DropdownMenuItem,
  DropdownMenuSeparator, DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu';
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
}

type NavDef = { id: string; label: string; icon: Icon };

/* Files first: it is where the workspace lands and where most work happens. */
const NAV: NavDef[] = [
  { id: 'files', label: 'My files', icon: Folder },
  { id: 'shared', label: 'Shared', icon: Users },
  { id: 'trash', label: 'Trash', icon: Trash2 },
  { id: 'analytics', label: 'Analytics', icon: Activity },
  { id: 'secrets', label: 'Secrets', icon: Lock },
  { id: 'scripts', label: 'SquidActions', icon: Zap },
  { id: 'file-requests', label: 'File Requests', icon: Inbox },
  { id: 'settings', label: 'Settings', icon: Settings },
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
    </button>
  );
}

export const EnterpriseSidebar: React.FC<SidebarProps> = ({
  activeTab, onTabChange, sidebarCollapsed, onToggleCollapse,
  user, profile, bookmarks, onSearchOpen: _onSearchOpen, onSignOut,
  currentFolder: _currentFolder, onNavigateToFolder,
  workspaces = [], activeWorkspaceId = null, onSwitchWorkspace,
  onCreateWorkspace, canAdministerWorkspace = false,
  onOpenCollaborators, onOpenWorkspaceSettings,
}) => {
  const navigate = useNavigate();
  const { setOverlayOpen } = useKeyboardShortcutsContext();
  const reduce = !!useReducedMotion();
  const collapsed = sidebarCollapsed;
  const [switchOpen, setSwitchOpen] = useState(false);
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
        {NAV.map((item) => (
          <Row key={item.id} item={item} active={activeTab === item.id} collapsed={collapsed}
            onSelect={onTabChange} reduce={reduce} />
        ))}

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
        <DropdownMenu>
          <DropdownMenuTrigger asChild>
            <button
              type="button"
              aria-label={`Account menu, ${displayName}`}
              title={collapsed ? displayName : undefined}
              className={cn('sb-row sb-account', collapsed && 'sb-row-icon')}
            >
              <span className="sb-ico">
                <span className="sb-avatar" aria-hidden="true">{initial}</span>
              </span>
              {!collapsed && (
                <>
                  <span className="sb-label">{displayName}</span>
                  <svg className="sb-caret" width="11" height="11" viewBox="0 0 24 24" fill="none"
                    stroke="currentColor" strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                    <path d="M6 9.5l6 6 6-6" />
                  </svg>
                </>
              )}
            </button>
          </DropdownMenuTrigger>
          <DropdownMenuContent align={collapsed ? 'center' : 'start'} side="right" sideOffset={12} className="w-64">
            <div className="px-2 py-1.5">
              <p className="truncate text-[13px] font-medium text-foreground">{profile?.full_name || 'User'}</p>
              <p className="truncate text-[12px] text-muted-foreground">{user?.email}</p>
              <p className="mt-1 inline-flex rounded border border-border px-1.5 py-px font-mono text-[10px] uppercase tracking-[0.12em] text-muted-foreground">{planLabel} plan</p>
            </div>

            {/* Workspace switcher — moved here from the top bar. */}
            <DropdownMenuSeparator />
            <p className="px-2 pb-1 pt-1.5 font-mono text-[10px] uppercase tracking-[0.12em] text-muted-foreground">
              Workspace
            </p>
            <div className="max-h-56 overflow-y-auto px-1">
              {workspaces.map((w) => (
                <button
                  key={w.id}
                  type="button"
                  onClick={() => onSwitchWorkspace?.(w.id)}
                  aria-current={w.id === activeWorkspaceId ? 'true' : undefined}
                  className={cn(
                    'flex w-full items-center gap-2 rounded-lg px-2 py-1.5 text-left text-[13px] transition-colors',
                    w.id === activeWorkspaceId ? 'bg-accent text-foreground' : 'text-muted-foreground hover:bg-accent/50 hover:text-foreground',
                  )}
                >
                  <Briefcase className="h-3.5 w-3.5 shrink-0" />
                  <span className="min-w-0 flex-1 truncate">{w.name}</span>
                  {w.id === activeWorkspaceId && <Check className="h-3.5 w-3.5 shrink-0" />}
                </button>
              ))}
              {workspaces.length === 0 && (
                <p className="px-2 py-1.5 text-[12px] text-muted-foreground">Default workspace</p>
              )}
            </div>
            {activeWorkspace && canAdministerWorkspace && (
              <>
                <DropdownMenuItem className="cursor-pointer gap-2 text-[13px]" onClick={onOpenCollaborators}>
                  <Users className="h-3.5 w-3.5" /><span>Collaborators</span>
                </DropdownMenuItem>
                <DropdownMenuItem className="cursor-pointer gap-2 text-[13px]" onClick={onOpenWorkspaceSettings}>
                  <Settings2 className="h-3.5 w-3.5" /><span>Workspace settings</span>
                </DropdownMenuItem>
              </>
            )}
            <DropdownMenuItem className="cursor-pointer gap-2 text-[13px]" onClick={onCreateWorkspace}>
              <Plus className="h-3.5 w-3.5" /><span>Create workspace</span>
            </DropdownMenuItem>

            <DropdownMenuSeparator />
            <DropdownMenuItem className="cursor-pointer gap-2 text-[13px]" onClick={() => navigate('/pricing')}>
              <Star className="h-3.5 w-3.5" /><span>{profile?.is_premium ? 'Manage plan' : 'Upgrade plan'}</span>
            </DropdownMenuItem>

            {/* Display size — the user's zoom preference. */}
            <div className="px-2 py-1.5">
              <p className="mb-1.5 font-mono text-[10px] uppercase tracking-[0.12em] text-muted-foreground">Display size</p>
              <div className="flex gap-1 rounded-full border border-border bg-muted/40 p-0.5">
                {([['compact', 'S'], ['default', 'M'], ['large', 'L'], ['xlarge', 'XL']] as const).map(([v, label]) => (
                  <button key={v} type="button" onClick={() => setScale(v === 'default' ? '' : v)}
                    aria-pressed={(scale || 'default') === v}
                    className={cn('h-7 flex-1 rounded-full text-[11px] transition-colors',
                      (scale || 'default') === v ? 'bg-foreground text-background' : 'text-muted-foreground hover:bg-foreground/5 hover:text-foreground')}>
                    {label}
                  </button>
                ))}
              </div>
            </div>

            {/* File icons — colours every folder and file icon in My Files. */}
            <div className="px-2 py-1.5">
              <p className="mb-1.5 font-mono text-[10px] uppercase tracking-[0.12em] text-muted-foreground">File icons</p>
              <div className="flex items-center gap-1" role="radiogroup" aria-label="File icon colour">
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
                      className={cn(
                        'h-[18px] w-[18px] rounded-full transition-transform hover:scale-110',
                        active ? 'ring-2 ring-foreground ring-offset-2 ring-offset-background' : 'ring-1 ring-border',
                      )}
                      style={{ background: `linear-gradient(150deg, ${palette.light}, ${palette.base} 55%, ${palette.deep})` }}
                    />
                  );
                })}
              </div>
              <p className="mt-1.5 flex items-center gap-1.5 text-[11px] text-muted-foreground">
                <img src={`/icons/pebble/folder-${fileIcons.key}.svg`} width={14} height={14} alt="" className="opacity-90" />
                {fileIcons.label}
              </p>
            </div>

            <DropdownMenuItem className="cursor-pointer gap-2 text-[13px]" onClick={() => setOverlayOpen(true)}>
              <Keyboard className="h-3.5 w-3.5" /><span>Shortcuts</span>
            </DropdownMenuItem>
            <DropdownMenuItem className="cursor-pointer gap-2 text-[13px]" onClick={() => setSwitchOpen(true)}>
              <User className="h-3.5 w-3.5" /><span>Switch account</span>
            </DropdownMenuItem>
            <DropdownMenuSeparator />
            <DropdownMenuItem className="cursor-pointer gap-2 text-[13px] text-destructive focus:bg-destructive/10 focus:text-destructive" onClick={onSignOut}>
              <LogOut className="h-3.5 w-3.5" /><span>Sign out</span>
            </DropdownMenuItem>
          </DropdownMenuContent>
        </DropdownMenu>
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
  color: ${DF.text}; font: 13px/1.4 -apple-system, BlinkMacSystemFont, Inter, sans-serif;
  transition: width .45s cubic-bezier(.3,1.6,.45,1);
  user-select: none; -webkit-user-select: none;
}
.sb-toggle {
  align-self: flex-start; display: inline-flex; align-items: center; justify-content: center;
  width: 32px; min-width: 32px; height: 32px; margin: 0 0 18px 4px;
  border: 0; border-radius: 8px; background: transparent; color: ${DF.textDim};
  cursor: pointer;
  transition: transform .45s cubic-bezier(.3,1.6,.45,1), background-color .2s, color .2s;
}
.sb-toggle:hover { background: ${DF.hover}; color: ${DF.text}; }
.sb-toggle:active { transform: scale(.93); }
.sb-toggle:focus-visible { outline: 1px solid rgba(255,255,255,.3); outline-offset: 1px; }
.sb-nav { display: flex; flex-direction: column; gap: 1px; overflow-y: auto; overflow-x: hidden; }
.sb-nav::-webkit-scrollbar { width: 0; height: 0; }
.sb-row {
  position: relative; display: flex; align-items: center; gap: 11px;
  width: 100%; height: 34px; min-height: 34px; padding: 0 9px;
  border: 0; border-radius: 8px; background: transparent; color: ${DF.textDim};
  font: inherit; text-align: left; cursor: pointer;
  transition: transform .45s cubic-bezier(.3,1.6,.45,1), color .2s;
}
.sb-row:hover { transform: translateX(2px); color: ${DF.text}; }
.sb-row:focus-visible { outline: 1px solid rgba(255,255,255,.3); outline-offset: -1px; }
.sb-row-on { color: ${DF.text}; }
.sb-row-icon { justify-content: center; padding: 0; }
.sb-pill {
  position: absolute; inset: 0; border-radius: 8px;
  background: rgba(255,255,255,.075);
  box-shadow: inset 0 1px 0 rgba(255,255,255,.07);
}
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
