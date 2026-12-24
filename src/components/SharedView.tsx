import React, { useState, useEffect, useMemo } from 'react';
import { motion, useReducedMotion } from 'framer-motion';
import { supabase } from '@/integrations/supabase/client';
import { formatFileSize } from '@/lib/utils';
import { formatDistanceToNow } from 'date-fns';
import type { FileItem } from '@/lib/api';
import FileItemComponent from '@/components/FileItem';
import {
  DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu';
import {
  Share2, RefreshCw, Loader2,
  X, Check, ChevronsUpDown, Search,
} from '@/lib/icon-map';
import { TabHeader } from '@/components/dashboard/TabHeader';
import { EntryIcon } from '@/components/dashboard/file-icons';

type SortKey = 'name-asc' | 'name-desc' | 'date-desc' | 'date-asc' | 'size-desc' | 'size-asc';

interface FolderShareItem {
  share_id: string;
  folder_id: string;
  folder_name: string;
  created_at: string;
  expires_at: string | null;
  is_active: boolean;
  share_views: number;
  download_count: number;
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
  { key: 'name-asc', label: 'Name A-Z' },
  { key: 'name-desc', label: 'Name Z-A' },
  { key: 'date-desc', label: 'Newest' },
  { key: 'date-asc', label: 'Oldest' },
  { key: 'size-desc', label: 'Largest' },
  { key: 'size-asc', label: 'Smallest' },
];

/* Same spring vocabulary as the floating dock / segment */
const SPRING = { type: 'spring' as const, stiffness: 380, damping: 26, mass: 0.8 };
const TAP = { scale: 0.96 };

const formatDate = (dateStr: string) => {
  if (!dateStr) return '';
  try { return formatDistanceToNow(new Date(dateStr), { addSuffix: true }); }
  catch { return ''; }
};

const SharedView: React.FC<SharedViewProps> = ({
  files, onFileDownload, onFileShare, onFileDelete,
  onFileClick, onOpenFileInCbCode, onRefresh, onViewInfo, onFolderShareClick,
}) => {
  const reduce = !!useReducedMotion();
  const [sharedIds, setSharedIds] = useState<Set<string>>(new Set());
  const [folderShares, setFolderShares] = useState<FolderShareItem[]>([]);
  const [loadingShared, setLoadingShared] = useState(true);
  const [searchQuery, setSearchQuery] = useState('');
  const [sortKey, setSortKey] = useState<SortKey>('date-desc');

  useEffect(() => {
    let mounted = true;
    const load = async () => {
      try {
        setLoadingShared(true);
        const { data: { user } } = await supabase.auth.getUser();
        if (!user) return;
        const [fileSharesRes, folderSharesRes] = await Promise.all([
          supabase.from('shares').select('file_id').eq('user_id', user.id).is('folder_id', null),
          supabase.from('shares').select('share_id, folder_id, created_at, expires_at, is_active, share_views, download_count, folder:folders(id, name)')
            .eq('user_id', user.id).not('folder_id', 'is', null).not('share_id', 'is', null),
        ]);
        if (fileSharesRes.error) throw fileSharesRes.error;
        if (folderSharesRes.error) throw folderSharesRes.error;
        if (mounted) {
          setSharedIds(new Set((fileSharesRes.data || []).map(s => s.file_id)));
          setFolderShares((folderSharesRes.data || []).map((s: any) => ({
            share_id: s.share_id, folder_id: s.folder_id,
            folder_name: s.folder?.name || 'Folder', created_at: s.created_at,
            expires_at: s.expires_at, is_active: s.is_active,
            share_views: s.share_views || 0, download_count: s.download_count || 0,
          })));
        }
      } catch (e) { console.error('Failed to load shared files:', e); }
      finally { if (mounted) setLoadingShared(false); }
    };
    load();
    return () => { mounted = false; };
  }, []);

  const sharedFiles = useMemo(() => {
    const merged = new Map<string, FileItem>();
    for (const f of [...files.filter(f => f.shared), ...files.filter(f => sharedIds.has(f.id))]) merged.set(f.id, f);
    return Array.from(merged.values());
  }, [files, sharedIds]);

  const totalSharedCount = sharedFiles.length + folderShares.length;
  const sharedSize = useMemo(() => sharedFiles.reduce((s, f) => s + (f.size || 0), 0), [sharedFiles]);

  const processedFiles = useMemo(() => {
    let result = sharedFiles;
    if (searchQuery.trim()) {
      const q = searchQuery.toLowerCase();
      result = result.filter(f => f.name.toLowerCase().includes(q));
    }
    return [...result].sort((a, b) => {
      switch (sortKey) {
        case 'name-asc': return a.name.localeCompare(b.name);
        case 'name-desc': return b.name.localeCompare(a.name);
        case 'date-desc': return new Date(b.updated_at || b.created_at).getTime() - new Date(a.updated_at || a.created_at).getTime();
        case 'date-asc': return new Date(a.updated_at || a.created_at).getTime() - new Date(b.updated_at || b.created_at).getTime();
        case 'size-desc': return (b.size || 0) - (a.size || 0);
        case 'size-asc': return (a.size || 0) - (b.size || 0);
        default: return 0;
      }
    });
  }, [sharedFiles, searchQuery, sortKey]);

  const currentSortLabel = sortOptions.find(o => o.key === sortKey)?.label || 'Newest';
  const empty = processedFiles.length === 0 && folderShares.length === 0;

  return (
    <div className="sq-page">
      <style>{SH_CSS}</style>

      <TabHeader
        title="Shared"
        subtitle="Every link you have handed out, newest first"
        count={totalSharedCount}
        actions={
          <>
            <div className="sh-filter">
              <Search size={14} />
              <input
                type="text"
                placeholder="Filter"
                value={searchQuery}
                onChange={e => setSearchQuery(e.target.value)}
                aria-label="Filter shared items"
              />
              {searchQuery && (
                <button type="button" onClick={() => setSearchQuery('')} aria-label="Clear filter"><X size={12} /></button>
              )}
            </div>
            <DropdownMenu>
              <DropdownMenuTrigger asChild>
                <button type="button" className="sq-btn">
                  <ChevronsUpDown size={13} />
                  <span>{currentSortLabel}</span>
                </button>
              </DropdownMenuTrigger>
              <DropdownMenuContent align="end" className="w-40">
                {sortOptions.map(opt => (
                  <DropdownMenuItem key={opt.key} onClick={() => setSortKey(opt.key)} className="text-[12px]">
                    <span className="flex-1">{opt.label}</span>
                    {sortKey === opt.key && <Check className="w-3.5 h-3.5" />}
                  </DropdownMenuItem>
                ))}
              </DropdownMenuContent>
            </DropdownMenu>
            <button type="button" className="sq-btn" onClick={onRefresh} aria-label="Refresh" title="Refresh">
              <RefreshCw size={14} />
            </button>
          </>
        }
      />

      <div className="sq-page-body">
        <div className="sq-row-meta" style={{ paddingLeft: 12 }}>
          <span>{totalSharedCount} links</span>
          <span className="sq-dot" />
          <span>{formatFileSize(sharedSize)} shared</span>
          <span className="sq-dot" />
          <span>{folderShares.length} folders</span>
        </div>

        {loadingShared ? (
          <div className="sh-loading"><Loader2 className="h-5 w-5 animate-spin" /></div>
        ) : empty ? (
          <div className="sq-empty">
            <Share2 size={22} className="opacity-40" />
            <span className="sq-empty-title">{searchQuery ? 'No matches' : 'Nothing shared'}</span>
            <span className="sq-empty-hint">
              {searchQuery
                ? 'No shared item matches this filter.'
                : 'Share a file and its link will appear here with its view count.'}
            </span>
          </div>
        ) : (
          <motion.div className="sh-list" initial={reduce ? false : { opacity: 0, y: 8 }} animate={{ opacity: 1, y: 0 }} transition={{ ...SPRING, delay: 0.08 }}>
            {folderShares.map((fs, i) => (
              <motion.button key={fs.share_id} type="button" className="sq-row sh-row"
                onClick={() => onFolderShareClick?.(fs.share_id)}
                initial={reduce ? false : { opacity: 0, y: 8 }} animate={{ opacity: 1, y: 0 }}
                transition={reduce ? { duration: 0 } : { ...SPRING, delay: Math.min(i * 0.02, 0.2) }}>
                <EntryIcon size={24} name={fs.folder_name} isFolder />
                <span className="sq-row-main">
                  <span className="sq-row-title" style={{ display: 'block' }}>{fs.folder_name}</span>
                  <span className="sq-row-meta">
                    <span>Folder</span>
                    <span className="sq-dot" />
                    <span>{formatDate(fs.created_at)}</span>
                    {fs.share_views > 0 && (
                      <>
                        <span className="sq-dot" />
                        <span>{fs.share_views} views</span>
                      </>
                    )}
                  </span>
                </span>
              </motion.button>
            ))}
            {processedFiles.map((f, i) => (
              <motion.div key={f.id} className="sh-file"
                initial={reduce ? false : { opacity: 0, y: 8 }} animate={{ opacity: 1, y: 0 }}
                transition={reduce ? { duration: 0 } : { ...SPRING, delay: Math.min((folderShares.length + i) * 0.02, 0.2) }}>
                <FileItemComponent
                  file={f} viewMode="list"
                  onOpenInCbCode={onOpenFileInCbCode} onDelete={onFileDelete} onDownload={onFileDownload}
                  onShare={onFileShare} onViewInfo={onViewInfo ? (file) => onViewInfo(file) : undefined}
                  onClick={onFileClick} onPreview={() => onFileClick(f)}
                  onShareRevoked={onRefresh} onShareChange={onRefresh}
                />
              </motion.div>
            ))}
          </motion.div>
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
.sh-list { display: flex; flex-direction: column; border-top: 1px solid rgba(255,255,255,.07); }
.sh-row { width: 100%; border-bottom: 1px solid rgba(255,255,255,.07); background: none; color: inherit; text-align: left; cursor: pointer; }
.sh-file { border-bottom: 1px solid rgba(255,255,255,.07); }
.sh-file:last-child, .sh-row:last-child { border-bottom: 0; }
@media (max-width: 760px) { .sh-filter input { width: 96px; } }
`;
