import React, { useState, useEffect } from 'react';
import { useIsMobile } from '@/hooks/use-mobile';

import { useToast } from '@/hooks/use-toast';
import {
  getMyFileRequests, toggleFileRequest, deleteFileRequest, getFileRequestSubmissions, downloadFile,
} from '@/lib/api';
import {
  AlertDialog, AlertDialogAction, AlertDialogCancel, AlertDialogContent,
  AlertDialogDescription, AlertDialogFooter, AlertDialogHeader, AlertDialogTitle,
} from '@/components/ui/alert-dialog';
import { Inbox, Copy, ExternalLink, Trash2, Eye, Download, Move, Loader2, Calendar } from '@/lib/icon-map';
import { formatDistanceToNow } from 'date-fns';
import { formatBytes } from '@/lib/api';
import EnhancedInstantPreviewModal from './EnhancedInstantPreviewModal';
import { MoveToFolderDialog } from './MoveToFolderDialog';

interface FileRequestItem {
  id: string;
  title: string;
  description: string;
  slug: string;
  folder_path: string;
  max_files: number;
  max_size_per_file: number;
  allowed_types: string[] | null;
  expires_at: string | null;
  is_active: boolean;
  created_at: string;
}

interface ManageFileRequestsProps {
  refreshToken?: number;
  onCreate?: () => void;
}

export const ManageFileRequests: React.FC<ManageFileRequestsProps> = ({ refreshToken = 0, onCreate }) => {
  const isMobile = useIsMobile();
  const [requests, setRequests] = useState<FileRequestItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [expandedId, setExpandedId] = useState<string | null>(null);
  const [submissions, setSubmissions] = useState<any[]>([]);
  const [submissionsLoading, setSubmissionsLoading] = useState(false);
  const [previewFile, setPreviewFile] = useState<any>(null);
  const [readingEpubFile, setReadingEpubFile] = useState<any>(null);
  const [moveFileIds, setMoveFileIds] = useState<string[]>([]);
  const [deleteTarget, setDeleteTarget] = useState<{ id: string; title: string } | null>(null);
  const { toast } = useToast();

  const fetchRequests = async () => {
    try {
      setLoading(true);
      const data = await getMyFileRequests();
      setRequests(data);
    } catch (err: any) {
      toast({ title: 'Failed to load', description: err.message, variant: 'destructive' });
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => { fetchRequests(); }, [refreshToken]);

  const copyLink = (slug: string) => {
    const url = `${window.location.origin}/r/${slug}`;
    navigator.clipboard.writeText(url);
    toast({ title: 'Copied', description: 'Link copied to clipboard' });
  };

  const handleToggle = async (id: string, isActive: boolean) => {
    try {
      await toggleFileRequest(id, isActive);
      setRequests(prev => prev.map(r => r.id === id ? { ...r, is_active: isActive } : r));
      toast({ title: isActive ? 'Activated' : 'Deactivated' });
    } catch (err: any) {
      toast({ title: 'Failed', description: err.message, variant: 'destructive' });
    }
  };

  const handleDelete = async () => {
    if (!deleteTarget) return;
    const { id, title } = deleteTarget;
    try {
      await deleteFileRequest(id);
      setRequests(prev => prev.filter(r => r.id !== id));
      toast({ title: 'Deleted', description: `"${title}" removed` });
    } catch (err: any) {
      toast({ title: 'Failed', description: err.message, variant: 'destructive' });
    } finally {
      setDeleteTarget(null);
    }
  };

  const toggleExpand = async (id: string) => {
    if (expandedId === id) {
      setExpandedId(null);
      return;
    }
    setExpandedId(id);
    setSubmissionsLoading(true);
    try {
      const data = await getFileRequestSubmissions(id);
      setSubmissions(data);
    } catch (err: any) {
      toast({ title: 'Failed to load submissions', description: err.message, variant: 'destructive' });
    } finally {
      setSubmissionsLoading(false);
    }
  };

  if (loading) {
    return (
      <div className="sq-empty">
        <Inbox className="h-6 w-6 opacity-35" />
        <span className="sq-empty-hint">Loading your file requests…</span>
      </div>
    );
  }

  if (requests.length === 0) {
    return (
      <div className="sq-empty">
        <Inbox className="h-6 w-6 opacity-35" />
        <span className="sq-empty-title">No file requests yet</span>
        <span className="sq-empty-hint">
          A file request is a public link anyone can drop files into — no account needed.
        </span>
        {onCreate && (
          <button type="button" className="sq-btn mt-2" data-variant="solid" onClick={onCreate}>
            New file request
          </button>
        )}
      </div>
    );
  }

  const limits = (req: FileRequestItem) => [
    req.max_files ? `${req.max_files} file${req.max_files === 1 ? '' : 's'} max` : null,
    req.max_size_per_file ? `${formatBytes(req.max_size_per_file)} each` : null,
  ].filter(Boolean) as string[];

  return (
    <>
      <style>{FR_CSS}</style>
      <div className="fr-rows">
        {requests.map(req => {
          const expired = !!req.expires_at && new Date(req.expires_at) < new Date();
          const status = expired ? 'Expired' : req.is_active ? 'Active' : 'Paused';
          const open = expandedId === req.id;
          return (
            <div key={req.id} className="fr-item" data-open={open ? 'true' : undefined}>
              <div className="fr-row">
                <span className="fr-tile" aria-hidden="true"><Inbox className="h-4 w-4" /></span>

                <div className="fr-main">
                  <div className="fr-title-line">
                    <span className="fr-title" title={req.title}>{req.title}</span>
                    <span className="fr-status" data-status={status.toLowerCase()}>{status}</span>
                  </div>
                  <div className="fr-meta">
                    {req.slug && (
                      <button type="button" className="fr-slug" onClick={() => copyLink(req.slug)} title="Copy upload link">
                        /r/{req.slug}
                        <Copy className="h-3 w-3" />
                      </button>
                    )}
                    {req.folder_path && (<><span className="sq-dot" /><span className="fr-dest">→ {req.folder_path}</span></>)}
                    {limits(req).map(l => <React.Fragment key={l}><span className="sq-dot" /><span>{l}</span></React.Fragment>)}
                    {req.expires_at && (
                      <>
                        <span className="sq-dot" />
                        <span>{expired ? 'Ended' : 'Ends'} {formatDistanceToNow(new Date(req.expires_at), { addSuffix: true })}</span>
                      </>
                    )}
                  </div>
                </div>

                <div className="fr-actions">
                  <button type="button" className="sq-btn fr-expand" onClick={() => toggleExpand(req.id)}
                    aria-expanded={open} aria-label={`Submissions for ${req.title}`}>
                    <Eye className="h-3.5 w-3.5" />
                    <span className="fr-expand-label">Submissions</span>
                    <svg width="10" height="10" viewBox="0 0 24 24" fill="none" stroke="currentColor"
                      strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"
                      style={{ transform: open ? 'rotate(180deg)' : 'none', transition: 'transform .2s' }}>
                      <path d="M6 9.5l6 6 6-6" />
                    </svg>
                  </button>
                  <button type="button" className="sq-btn" onClick={() => copyLink(req.slug)} title="Copy link" aria-label="Copy link">
                    <Copy className="h-3.5 w-3.5" />
                  </button>
                  <button type="button" className="sq-btn" onClick={() => window.open(`/r/${req.slug}`, '_blank')} title="Open link" aria-label="Open link">
                    <ExternalLink className="h-3.5 w-3.5" />
                  </button>
                  <button
                    type="button"
                    role="switch"
                    aria-checked={req.is_active}
                    aria-label={req.is_active ? 'Pause uploads' : 'Accept uploads'}
                    title={req.is_active ? 'Accepting uploads — click to pause' : 'Paused — click to accept uploads'}
                    className="fr-switch"
                    data-on={req.is_active ? 'true' : 'false'}
                    onClick={() => handleToggle(req.id, !req.is_active)}
                  >
                    <span className="fr-switch-knob" />
                  </button>
                  <button
                    type="button"
                    className="sq-btn"
                    data-variant="danger"
                    onClick={() => setDeleteTarget({ id: req.id, title: req.title })}
                    title="Delete"
                    aria-label="Delete file request"
                  >
                    <Trash2 className="h-3.5 w-3.5" />
                  </button>
                </div>
              </div>

              {open && (
                <div className="fr-subs">
                  {submissionsLoading ? (
                    <p className="fr-sub-empty">Loading submissions…</p>
                  ) : submissions.length === 0 ? (
                    <p className="fr-sub-empty">Nothing submitted yet. Share the link and uploads land here.</p>
                  ) : (
                    <>
                      <div className="fr-sub-head">
                        <span>{submissions.length} submission{submissions.length === 1 ? '' : 's'}</span>
                      </div>
                      {submissions.map((sub: any) => (
                        <div key={sub.id} className="fr-sub">
                          <Download className="h-3.5 w-3.5 shrink-0 opacity-45" />
                          <div className="fr-sub-main">
                            <span className="fr-sub-name" title={sub.file_name}>{sub.file_name}</span>
                            <span className="fr-sub-meta">
                              {formatBytes(sub.file_size)}
                              {sub.uploader_name && ` · ${sub.uploader_name}`}
                              {` · ${formatDistanceToNow(new Date(sub.created_at), { addSuffix: true })}`}
                            </span>
                          </div>
                          <div className="fr-actions">
                            <button
                              type="button"
                              className="sq-btn"
                              title="Download"
                              aria-label="Download submission"
                              onClick={async () => {
                                try {
                                  const blob = await downloadFile(sub.file_id);
                                  const url = URL.createObjectURL(blob);
                                  const a = document.createElement('a');
                                  a.href = url;
                                  a.download = sub.file_name;
                                  a.click();
                                  URL.revokeObjectURL(url);
                                } catch (err: any) {
                                  toast({ title: 'Download failed', description: err.message, variant: 'destructive' });
                                }
                              }}
                            >
                              <Download className="h-3.5 w-3.5" />
                            </button>
                            <button type="button" className="sq-btn" title="Preview" aria-label="Preview submission" onClick={() => setPreviewFile(sub)}>
                              <Eye className="h-3.5 w-3.5" />
                            </button>
                            <button type="button" className="sq-btn" title="Move" aria-label="Move submission" onClick={() => setMoveFileIds([sub.file_id])}>
                              <Move className="h-3.5 w-3.5" />
                            </button>
                          </div>
                        </div>
                      ))}
                    </>
                  )}
                </div>
              )}
            </div>
          );
        })}
      </div>
      {previewFile && (
        <EnhancedInstantPreviewModal
          file={{ id: previewFile.file_id, name: previewFile.file_name, type: previewFile.file?.type || '', size: previewFile.file_size }}
          isOpen={!!previewFile}
          onClose={() => setPreviewFile(null)}
          onDownload={async () => {
            try {
              const blob = await downloadFile(previewFile.file_id);
              const url = URL.createObjectURL(blob);
              const a = document.createElement('a');
              a.href = url;
              a.download = previewFile.file_name;
              a.click();
              URL.revokeObjectURL(url);
            } catch (err: any) {
              toast({ title: 'Download failed', description: err.message, variant: 'destructive' });
            }
          }}
          onOpenEpubReader={() => { setPreviewFile(null); setReadingEpubFile(previewFile); }}
        />
      )}
      <MoveToFolderDialog
        open={moveFileIds.length > 0}
        onClose={() => setMoveFileIds([])}
        fileIds={moveFileIds}
        onMoved={() => setMoveFileIds([])}
      />
      <AlertDialog open={!!deleteTarget} onOpenChange={(open) => { if (!open) setDeleteTarget(null); }}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>Delete file request?</AlertDialogTitle>
            <AlertDialogDescription>
              “{deleteTarget?.title}” and all of its submissions will be permanently removed. This cannot be undone.
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>Cancel</AlertDialogCancel>
            <AlertDialogAction onClick={handleDelete} className="bg-destructive text-destructive-foreground hover:bg-destructive/90">Delete</AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </>
  );
};

const FR_CSS = `
.fr-panel { border: 1px solid rgba(255,255,255,.07); border-radius: 12px; padding: 4px 6px; background: rgba(255,255,255,.012); }
.fr-rows { border-top: 1px solid rgba(255,255,255,.06); }
.fr-item { border-bottom: 1px solid rgba(255,255,255,.06); }
.fr-row { display: flex; align-items: center; gap: 12px; padding: 12px; border-radius: 9px; transition: background-color .18s; }
.fr-row:hover, .fr-item[data-open='true'] > .fr-row { background: rgba(255,255,255,.035); }
.fr-tile {
  display: grid; place-items: center; flex: none;
  width: 32px; height: 32px; border-radius: 9px;
  background: rgba(255,255,255,.06); color: rgba(255,255,255,.62);
}
.fr-main { min-width: 0; flex: 1 1 auto; }
.fr-title-line { display: flex; align-items: center; gap: 8px; min-width: 0; }
.fr-title { font-size: 13.5px; font-weight: 500; letter-spacing: -.01em; color: var(--sq-text); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.fr-status {
  flex: none; display: inline-flex; align-items: center; height: 18px; padding: 0 6px; border-radius: 5px;
  background: rgba(255,255,255,.06); color: rgba(255,255,255,.5);
  font-size: 9.5px; font-weight: 600; letter-spacing: .08em; text-transform: uppercase;
}
.fr-status[data-status='active'] { background: rgba(126,200,143,.14); color: rgba(150,215,165,.95); }
.fr-status[data-status='expired'] { background: rgba(229,121,111,.14); color: rgba(240,150,140,.95); }
.fr-meta { margin-top: 4px; display: flex; align-items: center; flex-wrap: wrap; gap: 7px; font-size: 12px; color: var(--sq-dim); min-width: 0; }
.fr-slug {
  display: inline-flex; align-items: center; gap: 5px; padding: 1px 6px; border-radius: 5px;
  border: 1px solid rgba(255,255,255,.08); background: rgba(255,255,255,.03);
  color: rgba(255,255,255,.62); font: 11.5px/1.6 ui-monospace, SFMono-Regular, Menlo, monospace; cursor: pointer;
  transition: color .18s, border-color .18s, background-color .18s;
}
.fr-slug:hover { color: var(--sq-text); border-color: rgba(255,255,255,.2); background: rgba(255,255,255,.06); }
.fr-dest { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; max-width: 28ch; }
.fr-actions { display: flex; align-items: center; gap: 4px; flex: none; }
.fr-switch {
  position: relative; flex: none; width: 30px; height: 17px; padding: 0;
  border: 0; border-radius: 999px; cursor: pointer;
  background: rgba(255,255,255,.14);
  transition: background-color .18s;
}
/* on = paper, off = rail: a control, not a status light */
.fr-switch[data-on='true'] { background: rgba(245,245,247,.9); }
.fr-switch-knob {
  position: absolute; top: 2px; left: 2px; width: 13px; height: 13px; border-radius: 50%;
  background: #0c0d0c; box-shadow: 0 1px 2px rgba(0,0,0,.4);
  transition: transform .18s cubic-bezier(.2,.8,.2,1), background-color .18s;
}
.fr-switch[data-on='true'] .fr-switch-knob { transform: translateX(13px); background: #0a0a0a; }
.fr-switch:focus-visible { outline: 1px solid rgba(255,255,255,.4); outline-offset: 2px; }
.fr-expand { gap: 5px; padding: 0 8px !important; }
.fr-expand-label { font-size: 12px; }
.fr-subs {
  margin: 0 8px 8px; padding: 2px 12px 10px 48px;
  border-radius: 9px; background: rgba(255,255,255,.022);
  border-top: 1px solid rgba(255,255,255,.05);
}
.fr-sub-head { padding: 6px 0 8px; font-size: 10.5px; letter-spacing: .08em; text-transform: uppercase; color: rgba(255,255,255,.34); }
.fr-sub { display: flex; align-items: center; gap: 10px; padding: 7px 0; border-top: 1px solid rgba(255,255,255,.045); }
.fr-sub-main { min-width: 0; flex: 1 1 auto; display: flex; flex-direction: column; gap: 2px; }
.fr-sub-name { font-size: 12.5px; color: var(--sq-text); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.fr-sub-meta { font-size: 11.5px; color: var(--sq-dim); font-variant-numeric: tabular-nums; }
.fr-sub-empty { padding: 10px 0 4px; font-size: 12.5px; color: var(--sq-dim); }
@media (max-width: 720px) {
  .fr-expand-label, .fr-dest { display: none; }
  .fr-subs { padding-left: 12px; }
  .fr-row { flex-wrap: wrap; }
  .fr-actions { margin-left: auto; }
}
`;

export default ManageFileRequests;
