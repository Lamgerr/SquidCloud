import React, { useState, useEffect, useMemo, useCallback } from 'react';
import { motion, useReducedMotion } from 'framer-motion';
import { supabase } from '@/integrations/supabase/client';
import { formatFileSize } from '@/lib/utils';
import { buildPublicUrl } from '@/lib/appLinks';
import { revokeFileShare, type FileItem } from '@/lib/api';
import { useToast } from '@/hooks/use-toast';
import { formatDistanceToNow } from 'date-fns';
import {
  DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu';
import {
  Share2, RefreshCw, Loader2, X, Check, ChevronsUpDown, Search,
  MoreVertical, Link2, ExternalLink, Eye, Download,
} from '@/lib/icon-map';
import { TabHeader } from '@/components/dashboard/TabHeader';
import { EntryIcon } from '@/components/dashboard/file-icons';

type SortKey = 'name-asc' | 'name-desc' | 'date-desc' | 'date-asc' | 'size-desc' | 'size-asc';

/** One public link, folder or file. Rows are links, not files: managing a file
 *  (download, delete, move) belongs to the Files tab. `shareId` is null for
 *  files whose share row predates the share_id column. */
interface ShareRow {
  key: string;
  kind: 'folder' | 'file';
  name: string;
  shareId: string | null;
  fileId?: string;
  size: number;
  createdAt: string | null;
  expiresAt: string | null;
  active: boolean;
  views: number;
  downloads: number;
  mime?: string;
  file?: FileItem;
}

interface ShareQueryRow {
  share_id: string | null;
  file_id: string | null;
  folder_id: string | null;
  created_at: string | null;
  expires_at: string | null;
  is_active: boolean | null;
  share_views: number | null;
  download_count: number | null;
  folder: { id: string; name: string } | null;
}

interface SharedViewProps {
  files: FileItem[];
  onFileDownload: (f: FileItem) => void;
  onFileShare: (f: FileItem) => void;
  onFileDelete: (f: FileItem) => void;
  onFileClick: (f: FileItem) => void;
  onOpenFileInCbCode: (f: FileItem) => void;
  onRefresh: () => void;
  onViewInfo?: (f: FileItem) => void;
  onFolderShareClick?: (shareId: string) => void;
}

const sortOptions: { key: SortKey; label: string }[] = [
  { key: 'date-desc', label: 'Newest' },
  { key: 'date-asc', label: 'Oldest' },
  { key: 'name-asc', label: 'Name A-Z' },
  { key: 'name-desc', label: 'Name Z-A' },
  { key: 'size-desc', label: 'Largest' },
  { key: 'size-asc', label: 'Smallest' },
];

const SPRING = { type: 'spring' as const, stiffness: 380, damping: 26, mass: 0.8 };

const formatDate = (value: string | null) => {
  if (!value) return '—';
  try { return formatDistanceToNow(new Date(value), { addSuffix: true }); }
  catch { return '—'; }
};

const SharedView: React.FC<SharedViewProps> = ({
  files, onFileClick, onRefresh, onFolderShareClick,
}) => {
  const reduce = !!useReducedMotion();
  const { toast } = useToast();
  const [fileShares, setFileShares] = useState<ShareRow[]>([]);
  const [folderShares, setFolderShares] = useState<ShareRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [searchQuery, setSearchQuery] = useState('');
  const [sortKey, setSortKey] = useState<SortKey>('date-desc');
  const [confirmKey, setConfirmKey] = useState<string | null>(null);
  const [busyKey, setBusyKey] = useState<string | null>(null);
  const [copiedKey, setCopiedKey] = useState<string | null>(null);

  const loadShares = useCallback(async () => {
    try {
      setLoading(true);
      const { data: { user } } = await supabase.auth.getUser();
      if (!user) return;
      const { data, error } = await supabase
        .from('shares')
        .select('id, share_id, file_id, folder_id, created_at, expires_at, is_active, share_views, download_count, folder:folders(id, name)')
        .eq('user_id', user.id);
      if (error) throw error;

      const shareRows = (data || []) as ShareQueryRow[];
      // PostgREST drops the embedded folder when its row is filtered out by
      // policy; resolve those separately so a shared folder keeps its name.
      const unresolved = shareRows.filter((r) => r.folder_id && !r.folder).map((r) => r.folder_id as string);
      const folderNames = new Map<string, string>();
      if (unresolved.length > 0) {
        const { data: folderRows } = await supabase.from('folders').select('id, name').in('id', unresolved);
        for (const f of (folderRows || []) as { id: string; name: string | null }[]) {
          if (f.name) folderNames.set(f.id, f.name);
        }
      }

      const folders: ShareRow[] = [];
      const rows: ShareRow[] = [];
      for (const raw of shareRows) {
        const base = {
          shareId: (raw.share_id as string) || null,
          createdAt: raw.created_at ?? null,
          expiresAt: raw.expires_at ?? null,
          active: raw.is_active !== false,
          views: raw.share_views || 0,
          downloads: raw.download_count || 0,
        };
        if (raw.folder_id) {
          const folderName = raw.folder?.name || folderNames.get(raw.folder_id) || 'Unnamed folder';
          folders.push({ ...base, key: `folder:${raw.id}`, kind: 'folder', name: folderName, size: 0 });
        } else if (raw.file_id) {
          rows.push({ ...base, key: `file:${raw.file_id}`, kind: 'file', fileId: raw.file_id, name: '', size: 0 });
        }
      }
      setFolderShares(folders);
      setFileShares(rows);
    } catch (e) {
      console.error('Failed to load shared links:', e);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { void loadShares(); }, [loadShares]);

  const rows = useMemo<ShareRow[]>(() => {
    const byId = new Map(files.map((f) => [f.id, f]));
    const fromShares = fileShares.map((row) => {
      const file = row.fileId ? byId.get(row.fileId) : undefined;
      return { ...row, name: file?.name || 'File', size: file?.size || 0, mime: file?.type, file };
    });
    const covered = new Set(fileShares.map((row) => row.fileId));
    const withoutShareRow: ShareRow[] = files
      .filter((f) => f.shared && !covered.has(f.id))
      .map((f) => ({
        key: `file:${f.id}`, kind: 'file', name: f.name, shareId: null, fileId: f.id,
        size: f.size || 0, createdAt: f.updated_at || f.created_at || null, expiresAt: null,
        active: true, views: 0, downloads: 0, mime: f.type, file: f,
      }));
    const merged = [...folderShares, ...fromShares, ...withoutShareRow];
    const query = searchQuery.trim().toLowerCase();
    const filtered = query ? merged.filter((r) => r.name.toLowerCase().includes(query)) : merged;
    return [...filtered].sort((a, b) => {
      switch (sortKey) {
        case 'name-asc': return a.name.localeCompare(b.name);
        case 'name-desc': return b.name.localeCompare(a.name);
        case 'date-asc': return new Date(a.createdAt || 0).getTime() - new Date(b.createdAt || 0).getTime();
        case 'size-desc': return b.size - a.size;
        case 'size-asc': return a.size - b.size;
        default: return new Date(b.createdAt || 0).getTime() - new Date(a.createdAt || 0).getTime();
      }
    });
  }, [fileShares, folderShares, files, searchQuery, sortKey]);

  const isExpired = (row: ShareRow) =>
    !row.active || (!!row.expiresAt && new Date(row.expiresAt).getTime() < Date.now());

  const copyLink = async (row: ShareRow) => {
    if (!row.shareId) return;
    try {
      await navigator.clipboard.writeText(buildPublicUrl(`/s/${row.shareId}`));
      setCopiedKey(row.key);
      window.setTimeout(() => setCopiedKey((k) => (k === row.key ? null : k)), 1600);
    } catch {
      toast({ title: 'Could not copy the link', variant: 'destructive' });
    }
  };

  const openLink = (row: ShareRow) => {
    if (!row.shareId) {
      if (row.file) onFileClick(row.file);
      return;
    }
    if (row.kind === 'folder') onFolderShareClick?.(row.shareId);
    else window.open(buildPublicUrl(`/s/${row.shareId}`), '_blank', 'noopener');
  };

  const stopSharing = async (row: ShareRow) => {
    setBusyKey(row.key);
    try {
      if (row.kind === 'folder' && row.shareId) {
        const { error } = await supabase.from('shares').delete().eq('share_id', row.shareId);
        if (error) throw error;
      } else if (row.fileId) {
        const ok = await revokeFileShare(row.fileId);
        if (!ok) throw new Error('The share could not be revoked.');
      }
      toast({ title: 'Sharing stopped', description: `"${row.name}" is private again.` });
      await loadShares();
      onRefresh();
    } catch (e) {
      const description = e instanceof Error ? e.message : 'Unknown error';
      toast({ title: 'Could not stop sharing', description, variant: 'destructive' });
    } finally {
      setBusyKey(null);
      setConfirmKey(null);
    }
  };

  const totalLinks = rows.length;
  const activeLinks = rows.filter((row) => !isExpired(row)).length;
  const sharedSize = useMemo(() => rows.reduce((sum, row) => sum + (row.size || 0), 0), [rows]);

  return (
    <div className="sq-page">
      <style>{SH_CSS}</style>

      <TabHeader
        title="Shared"
        subtitle="Every link you have handed out, newest first"
        count={totalLinks}
        actions={
          <>
            <div className="sh-filter">
              <Search size={14} />
              <input
                type="text"
                placeholder="Filter"
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                aria-label="Filter shared links"
              />
              {searchQuery && (
                <button type="button" onClick={() => setSearchQuery('')} aria-label="Clear filter"><X size={12} /></button>
              )}
            </div>
            <DropdownMenu>
              <DropdownMenuTrigger asChild>
                <button type="button" className="sq-btn">
                  <ChevronsUpDown size={13} />
                  <span>{sortOptions.find((o) => o.key === sortKey)?.label}</span>
                </button>
              </DropdownMenuTrigger>
              <DropdownMenuContent align="end" className="w-40">
                {sortOptions.map((opt) => (
                  <DropdownMenuItem key={opt.key} onClick={() => setSortKey(opt.key)} className="text-[12px]">
                    <span className="flex-1">{opt.label}</span>
                    {sortKey === opt.key && <Check className="w-3.5 h-3.5" />}
                  </DropdownMenuItem>
                ))}
              </DropdownMenuContent>
            </DropdownMenu>
            <button
              type="button"
              className="sq-btn"
              onClick={() => { void loadShares(); onRefresh(); }}
              aria-label="Refresh"
              title="Refresh"
            >
              <RefreshCw size={14} />
            </button>
          </>
        }
      />

      <div className="sq-page-body">
        <div className="sq-row-meta" style={{ paddingLeft: 12 }}>
          <span>{totalLinks} {totalLinks === 1 ? 'link' : 'links'}</span>
          <span className="sq-dot" />
          <span>{activeLinks} active</span>
          {sharedSize > 0 && (
            <>
              <span className="sq-dot" />
              <span>{formatFileSize(sharedSize)} shared</span>
            </>
          )}
        </div>

        {loading ? (
          <div className="sh-loading"><Loader2 className="h-5 w-5 animate-spin" /></div>
        ) : totalLinks === 0 ? (
          <div className="sq-empty">
            <Share2 size={22} className="opacity-40" />
            <span className="sq-empty-title">{searchQuery ? 'No matches' : 'Nothing shared'}</span>
            <span className="sq-empty-hint">
              {searchQuery
                ? 'No shared link matches this filter.'
                : 'Share a file or folder and its link appears here with its view count.'}
            </span>
          </div>
        ) : (
          <div className="sh-table">
            <div className="sh-head" aria-hidden="true">
              <span>Link</span>
              <span>State</span>
              <span>Shared</span>
              <span>Engagement</span>
              <span />
            </div>
            <motion.div
              className="sh-body"
              initial={reduce ? false : { opacity: 0, y: 8 }}
              animate={{ opacity: 1, y: 0 }}
              transition={{ ...SPRING, delay: 0.06 }}
            >
              {rows.map((row, i) => {
                const expired = isExpired(row);
                const confirming = confirmKey === row.key;
                return (
                  <motion.div
                    key={row.key}
                    className="sh-trow"
                    role="button"
                    tabIndex={0}
                    initial={reduce ? false : { opacity: 0, y: 8 }}
                    animate={{ opacity: 1, y: 0 }}
                    transition={reduce ? { duration: 0 } : { ...SPRING, delay: Math.min(i * 0.02, 0.2) }}
                    onClick={() => openLink(row)}
                    onKeyDown={(e) => {
                      if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); openLink(row); }
                    }}
                  >
                    <span className="sh-tname">
                      <EntryIcon size={22} name={row.name} mime={row.mime} isFolder={row.kind === 'folder'} />
                      <span className="sh-ttitle" title={row.name}>{row.name}</span>
                      {copiedKey === row.key && <span className="sh-copied">Copied</span>}
                    </span>

                    <span className={expired ? 'sh-tstate sh-tstate-off' : 'sh-tstate'}>
                      <span className="sh-state-dot" />
                      {expired ? 'Expired' : row.shareId ? 'Active' : 'Shared'}
                    </span>

                    <time className="sh-tcell" dateTime={row.createdAt || undefined}>
                      {formatDate(row.createdAt)}
                    </time>

                    <span className="sh-tcell sh-engage">
                      <span className="sh-metric"><Eye size={12} />{row.views}</span>
                      <span className="sh-metric"><Download size={12} />{row.downloads}</span>
                    </span>

                    <span className="sh-tact" onClick={(e) => e.stopPropagation()}>
                      {confirming ? (
                        <span className="sh-confirm">
                          <button type="button" className="sh-confirm-cancel" onClick={() => setConfirmKey(null)}>
                            Cancel
                          </button>
                          <button
                            type="button"
                            className="sh-confirm-stop"
                            disabled={busyKey === row.key}
                            onClick={() => void stopSharing(row)}
                          >
                            {busyKey === row.key ? 'Stopping…' : 'Stop sharing'}
                          </button>
                        </span>
                      ) : (
                        <DropdownMenu>
                          <DropdownMenuTrigger asChild>
                            <button type="button" className="sh-kebab" aria-label={`Actions for ${row.name}`}>
                              <MoreVertical size={15} />
                            </button>
                          </DropdownMenuTrigger>
                          <DropdownMenuContent align="end" className="w-44">
                            {row.shareId && (
                              <>
                                <DropdownMenuItem className="text-[12px]" onClick={() => void copyLink(row)}>
                                  <Link2 className="w-3.5 h-3.5" />
                                  <span className="flex-1">Copy link</span>
                                </DropdownMenuItem>
                                <DropdownMenuItem className="text-[12px]" onClick={() => openLink(row)}>
                                  <ExternalLink className="w-3.5 h-3.5" />
                                  <span className="flex-1">Open link</span>
                                </DropdownMenuItem>
                              </>
                            )}
                            {row.kind === 'file' && row.file && (
                              <DropdownMenuItem className="text-[12px]" onClick={() => onFileClick(row.file!)}>
                                <Eye className="w-3.5 h-3.5" />
                                <span className="flex-1">Preview file</span>
                              </DropdownMenuItem>
                            )}
                            <DropdownMenuSeparator />
                            <DropdownMenuItem
                              className="text-[12px]"
                              onSelect={(e) => { e.preventDefault(); setConfirmKey(row.key); }}
                            >
                              <X className="w-3.5 h-3.5" />
                              <span className="flex-1">Stop sharing</span>
                            </DropdownMenuItem>
                          </DropdownMenuContent>
                        </DropdownMenu>
                      )}
                    </span>
                  </motion.div>
                );
              })}
            </motion.div>
          </div>
        )}
      </div>
    </div>
  );
};

export default SharedView;

const SH_CSS = `
.sh-filter { display: inline-flex; align-items: center; gap: 7px; height: 30px; padding: 0 10px;
  border: 1px solid rgba(255,255,255,.08); border-radius: 8px; background: transparent;
  color: rgba(255,255,255,.45); transition: border-color .18s, background-color .18s; }
.sh-filter:focus-within { border-color: rgba(255,255,255,.22); background: rgba(255,255,255,.04); }
.sh-filter input { width: 140px; border: 0; outline: none; background: none; color: #F5F5F7; font: inherit; font-size: 12.5px; }
.sh-filter input::placeholder { color: rgba(255,255,255,.30); }
.sh-filter button { display: grid; place-items: center; border: 0; background: none; color: rgba(255,255,255,.45); cursor: pointer; }
.sh-loading { display: grid; place-items: center; padding: 56px; color: rgba(255,255,255,.45); }

.sh-table { border-top: 1px solid rgba(255,255,255,.07); }
.sh-head, .sh-trow { display: grid; align-items: center; gap: 12px;
  grid-template-columns: minmax(0,1fr) 78px 132px 118px 32px; padding: 0 12px; }
.sh-head { height: 30px; font-size: 10.5px; letter-spacing: .06em; text-transform: uppercase;
  color: rgba(255,255,255,.32); border-bottom: 1px solid rgba(255,255,255,.07); }
.sh-trow { height: 46px; border-bottom: 1px solid rgba(255,255,255,.05); cursor: pointer;
  transition: background-color .12s ease; outline: none; }
.sh-trow:hover, .sh-trow:focus-visible { background: rgba(255,255,255,.03); }
.sh-trow:focus-visible { box-shadow: inset 0 0 0 1px rgba(255,255,255,.18); border-radius: 8px; }
.sh-trow:last-child { border-bottom: 0; }

.sh-tname { display: flex; align-items: center; gap: 10px; min-width: 0; }
.sh-ttitle { font-size: 13.5px; font-weight: 500; letter-spacing: -.01em; color: #F5F5F7;
  overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.sh-copied { flex: none; padding: 1px 6px; border-radius: 5px; background: rgba(255,255,255,.08);
  color: rgba(255,255,255,.8); font-size: 10px; letter-spacing: .04em; text-transform: uppercase; }

.sh-tstate { display: inline-flex; align-items: center; gap: 6px; font-size: 11.5px;
  color: rgba(255,255,255,.62); white-space: nowrap; }
.sh-state-dot { width: 6px; height: 6px; border-radius: 50%; background: #F5F5F7; opacity: .85; }
.sh-tstate-off { color: rgba(255,255,255,.32); }
.sh-tstate-off .sh-state-dot { background: rgba(255,255,255,.28); }

.sh-tcell { font-size: 12px; color: rgba(255,255,255,.45); font-variant-numeric: tabular-nums;
  white-space: nowrap; }
.sh-engage { display: inline-flex; align-items: center; gap: 10px; }
.sh-metric { display: inline-flex; align-items: center; gap: 4px; }
.sh-metric svg { opacity: .5; }

.sh-tact { display: flex; justify-content: flex-end; }
.sh-kebab { display: grid; place-items: center; width: 26px; height: 26px; border: 0;
  border-radius: 7px; background: transparent; color: rgba(255,255,255,.42); cursor: pointer;
  transition: color .15s, background-color .15s; }
.sh-kebab:hover, .sh-kebab[aria-expanded="true"] { color: #F5F5F7; background: rgba(255,255,255,.07); }
.sh-kebab:focus-visible { outline: 2px solid rgba(255,255,255,.5); outline-offset: 1px; }

.sh-confirm { display: inline-flex; align-items: center; gap: 6px; }
.sh-confirm-cancel, .sh-confirm-stop { height: 24px; padding: 0 8px; border-radius: 6px;
  font-size: 11.5px; cursor: pointer; border: 1px solid rgba(255,255,255,.1); background: transparent;
  color: rgba(255,255,255,.62); white-space: nowrap; }
.sh-confirm-cancel:hover { color: #F5F5F7; border-color: rgba(255,255,255,.22); }
.sh-confirm-stop { border-color: transparent; background: #E8E7E1; color: #0B0D0C; font-weight: 600; }
.sh-confirm-stop:disabled { opacity: .6; cursor: default; }

@media (max-width: 760px) {
  .sh-filter input { width: 96px; }
  .sh-head { display: none; }
  .sh-trow { grid-template-columns: minmax(0,1fr) 36px; }
  .sh-tstate, .sh-tcell { display: none; }
}
`;
