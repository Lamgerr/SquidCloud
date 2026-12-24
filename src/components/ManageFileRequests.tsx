import React, { useState, useEffect } from 'react';
import { useIsMobile } from '@/hooks/use-mobile';
import { Switch } from '@/components/ui/switch';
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
}

export const ManageFileRequests: React.FC<ManageFileRequestsProps> = ({ refreshToken = 0 }) => {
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

  return (
    <>
      {requests.length === 0 ? (
        <div className="sq-empty">
          <Inbox className="h-6 w-6 opacity-35" />
          <span className="sq-empty-title">No file requests yet</span>
          <span className="sq-empty-hint">
            Create a file request to collect uploads from anyone, even without an account.
          </span>
        </div>
      ) : (
        <div className="sq-rows">
          {requests.map(req => {
            const expired = !!req.expires_at && new Date(req.expires_at) < new Date();
            return (
              <div key={req.id}>
                <div className="sq-row">
                  <Inbox className="h-4 w-4 shrink-0 opacity-45" />
                  <div className="sq-row-main">
                    <div className="flex items-center gap-2 min-w-0">
                      <span className="sq-row-title">{req.title}</span>
                      <span className="sq-chip" style={expired ? { color: 'rgba(229,121,111,.9)' } : undefined}>
                        {expired ? 'Expired' : req.is_active ? 'Active' : 'Paused'}
                      </span>
                    </div>
                    <div className="sq-row-meta">
                      <span>/r/{req.slug}</span>
                      {req.folder_path && (<><span className="sq-dot" /><span>→ {req.folder_path}</span></>)}
                      {req.expires_at && (
                        <>
                          <span className="sq-dot" />
                          <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4 }}>
                            <Calendar className="w-3 h-3" />
                            {formatDistanceToNow(new Date(req.expires_at), { addSuffix: true })}
                          </span>
                        </>
                      )}
                    </div>
                  </div>
                  <div className="sq-row-actions">
                    <button type="button" className="sq-btn" onClick={() => toggleExpand(req.id)} title="View submissions" aria-label="View submissions">
                      <Eye className="h-3.5 w-3.5" />
                    </button>
                    <button type="button" className="sq-btn" onClick={() => copyLink(req.slug)} title="Copy link" aria-label="Copy link">
                      <Copy className="h-3.5 w-3.5" />
                    </button>
                    <button type="button" className="sq-btn" onClick={() => window.open(`/r/${req.slug}`, '_blank')} title="Open link" aria-label="Open link">
                      <ExternalLink className="h-3.5 w-3.5" />
                    </button>
                    <Switch checked={req.is_active} onCheckedChange={(v) => handleToggle(req.id, v)} aria-label="Accept uploads" />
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

                {expandedId === req.id && (
                  <div style={{ padding: '4px 12px 14px 34px' }}>
                    {submissionsLoading ? (
                      <div className="sq-row-meta"><span>Loading submissions…</span></div>
                    ) : submissions.length === 0 ? (
                      <div className="sq-row-meta"><span>No submissions yet</span></div>
                    ) : (
                      <div className="sq-rows" style={{ borderTop: 'none' }}>
                        {submissions.map((sub: any) => (
                          <div key={sub.id} className="sq-row" style={{ padding: '8px 0' }}>
                            <Download className="h-3.5 w-3.5 shrink-0 opacity-45" />
                            <div className="sq-row-main">
                              <div className="sq-row-title" style={{ fontSize: 12.5 }}>{sub.file_name}</div>
                              <div className="sq-row-meta">
                                <span>{formatBytes(sub.file_size)}</span>
                                {sub.uploader_name && (<><span className="sq-dot" /><span>{sub.uploader_name}</span></>)}
                                <span className="sq-dot" />
                                <span>{formatDistanceToNow(new Date(sub.created_at), { addSuffix: true })}</span>
                              </div>
                            </div>
                            <div className="sq-row-actions">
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
                      </div>
                    )}
                  </div>
                )}
              </div>
            );
          })}
        </div>
      )}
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

export default ManageFileRequests;
