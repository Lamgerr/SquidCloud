import React, { useState, useEffect } from 'react';
import { supabase } from '@/integrations/supabase/client';
import { useAuth } from '@/contexts/AuthContext';
import { Trash2, RotateCcw, AlertCircle } from '@/lib/icon-map';
import { useToast } from '@/hooks/use-toast';
import { format } from 'date-fns';
import { getActiveWorkspaceId } from '@/lib/api';
import { TabHeader } from '@/components/dashboard/TabHeader';
import { EntryIcon } from '@/components/dashboard/file-icons';

interface TrashedFile {
  id: string;
  name: string;
  type: string;
  size: number;
  deleted_at: string;
  original_parent_folder: string;
}

interface TrashTabProps {
  workspaceId?: string | null;
}

const TrashTab: React.FC<TrashTabProps> = ({ workspaceId }) => {
  const { user } = useAuth();
  const { toast } = useToast();
  const [trashedFiles, setTrashedFiles] = useState<TrashedFile[]>([]);
  const [loading, setLoading] = useState(true);
  const activeWorkspaceId = workspaceId ?? getActiveWorkspaceId();

  useEffect(() => {
    if (user) {
      fetchTrashedFiles();
    }
  }, [user, activeWorkspaceId]);

  const fetchTrashedFiles = async () => {
    try {
      let query: any = supabase
        .from('files')
        .select('id, name, type, size, deleted_at, original_parent_folder')
        .eq('is_deleted', true)
        .order('deleted_at', { ascending: false });

      if (activeWorkspaceId) {
        query = query.eq('workspace_id', activeWorkspaceId);
      } else {
        query = query.eq('user_id', user?.id);
      }

      const { data, error } = await query;

      if (error) throw error;
      setTrashedFiles(data || []);
    } catch (error) {
      console.error('Error fetching trashed files:', error);
      toast({
        title: "Error",
        description: "Failed to load trashed files.",
        variant: "destructive",
      });
    } finally {
      setLoading(false);
    }
  };

  const restoreFile = async (fileId: string) => {
    try {
      const { error } = await supabase.rpc('restore_from_trash', {
        file_uuid: fileId
      });

      if (error) throw error;

      toast({
        title: "File Restored",
        description: "File has been restored to its original location.",
      });

      fetchTrashedFiles();
    } catch (error) {
      console.error('Error restoring file:', error);
      toast({
        title: "Error",
        description: "Failed to restore file.",
        variant: "destructive",
      });
    }
  };

  const permanentDelete = async (fileId: string) => {
    try {
      const { error } = await supabase.rpc('permanently_delete_file', {
        file_uuid: fileId
      });

      if (error) {
        const { error: directError } = await supabase
          .from('files')
          .delete()
          .eq('id', fileId);
        if (directError) throw directError;
      }

      toast({
        title: "File Permanently Deleted",
        description: "File has been permanently removed.",
      });

      fetchTrashedFiles();
    } catch (error: any) {
      console.error('Error permanently deleting file:', error);
      toast({
        title: "Error",
        description: error?.message || "Failed to permanently delete file.",
        variant: "destructive",
      });
    }
  };

  const formatFileSize = (bytes: number) => {
    if (bytes === 0) return '0 Bytes';
    const k = 1024;
    const sizes = ['Bytes', 'KB', 'MB', 'GB'];
    const i = Math.floor(Math.log(bytes) / Math.log(k));
    return parseFloat((bytes / Math.pow(k, i)).toFixed(2)) + ' ' + sizes[i];
  };

  const getDaysUntilDeletion = (deletedAt: string) => {
    const deleteDate = new Date(deletedAt);
    const expiryDate = new Date(deleteDate.getTime() + (30 * 24 * 60 * 60 * 1000));
    const now = new Date();
    const diffTime = expiryDate.getTime() - now.getTime();
    const diffDays = Math.ceil(diffTime / (1000 * 60 * 60 * 24));
    return Math.max(0, diffDays);
  };

  if (loading) {
    return (
      <div className="sq-page">
        <div className="sq-empty">
          <span className="sq-empty-hint">Loading trash…</span>
        </div>
      </div>
    );
  }

  const totalSize = trashedFiles.reduce((acc, f) => acc + (f.size || 0), 0);

  const emptyTrash = async () => {
    if (!confirm(`Permanently delete all ${trashedFiles.length} files? This cannot be undone.`)) return;
    let failed = 0;
    for (const f of trashedFiles) {
      try {
        await permanentDelete(f.id);
      } catch {
        failed++;
      }
    }
    if (failed > 0) {
      toast({
        title: "Partial Error",
        description: `${failed} file(s) could not be deleted.`,
        variant: "destructive",
      });
    }
  };

  return (
    <div className="sq-page">
      <TabHeader
        title="Trash"
        subtitle="Files are permanently deleted 30 days after you trash them"
        count={trashedFiles.length}
        actions={trashedFiles.length > 0 ? (
          <button type="button" className="sq-btn" data-variant="danger" onClick={emptyTrash}>
            <AlertCircle className="h-3.5 w-3.5" />
            Empty trash
          </button>
        ) : undefined}
      />

      <div className="sq-page-body">
        {trashedFiles.length === 0 ? (
          <div className="sq-empty">
            <Trash2 className="h-6 w-6 opacity-40" />
            <span className="sq-empty-title">Trash is empty</span>
            <span className="sq-empty-hint">
              Deleted files appear here and can be restored within 30 days.
            </span>
          </div>
        ) : (
          <>
            <div className="sq-row-meta" style={{ paddingLeft: 12 }}>
              <span>Reclaimable</span>
              <span className="sq-dot" />
              <span>{formatFileSize(totalSize)}</span>
            </div>
            <div className="sq-rows">
              {trashedFiles.map((file) => {
                const daysLeft = getDaysUntilDeletion(file.deleted_at);
                const expiringSoon = daysLeft <= 7;
                return (
                  <div key={file.id} className="sq-row">
                    <EntryIcon size={24} name={file.name} mime={file.type} isFolder={false} />
                    <div className="sq-row-main">
                      <div className="sq-row-title">{file.name}</div>
                      <div className="sq-row-meta">
                        <span>{formatFileSize(file.size)}</span>
                        <span className="sq-dot" />
                        <span>Deleted {format(new Date(file.deleted_at), 'MMM d')}</span>
                        <span className="sq-dot" />
                        <span>From {file.original_parent_folder || 'Root'}</span>
                      </div>
                    </div>
                    <div className="sq-row-actions">
                      <span
                        className="sq-chip"
                        title={`Permanently deleted in ${daysLeft} days`}
                        style={expiringSoon ? { color: 'rgba(229,121,111,.9)' } : undefined}
                      >
                        {daysLeft}d left
                      </span>
                      <button type="button" className="sq-btn" data-variant="chip" onClick={() => restoreFile(file.id)}>
                        <RotateCcw className="h-3.5 w-3.5" />
                        Restore
                      </button>
                      <button
                        type="button"
                        className="sq-btn"
                        data-variant="danger"
                        onClick={() => {
                          if (confirm('Permanently delete this file? This cannot be undone.')) {
                            permanentDelete(file.id);
                          }
                        }}
                      >
                        <Trash2 className="h-3.5 w-3.5" />
                        Delete
                      </button>
                    </div>
                  </div>
                );
              })}
            </div>
          </>
        )}
      </div>
    </div>
  );
};

export default TrashTab;