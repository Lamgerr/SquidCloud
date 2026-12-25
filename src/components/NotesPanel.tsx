import React, { useState, useEffect, useCallback } from 'react';
import { supabase } from '@/integrations/supabase/client';
import { useToast } from '@/hooks/use-toast';
import { cn } from '@/lib/utils';
import { useIsMobile } from '@/hooks/use-mobile';
import {
  X, Maximize2, Minimize2, Plus, Trash2, MessageSquare,
  Clock, FileText, Folder, Pencil, Check,
} from '@/lib/icon-map';
import { Dialog, DialogContent } from '@/components/ui/dialog';
import { BottomSheet, BottomSheetContent } from '@/components/ui/bottom-sheet';
import { formatDistanceToNow } from 'date-fns';

interface Note {
  id: string;
  entity_id: string;
  entity_type: 'file' | 'folder';
  content: string;
  created_at: string;
  updated_at: string;
}

interface NotesPanelProps {
  open: boolean;
  onClose: () => void;
  entityId: string;
  entityType: 'file' | 'folder';
  entityName: string;
  onNoteCountChange?: (count: number) => void;
}

/* The panel lives inside the dashboard shell, where `bg-card` and `bg-muted`
   are flattened by all-pages-clean.css — so every surface here is painted by
   this stylesheet instead of by utility classes. */
const NP_CSS = `
.np { display:flex; flex-direction:column; height:100%; min-height:0;
  background:#111312; color:#F5F5F7;
  font:13px/1.5 -apple-system, BlinkMacSystemFont, Inter, sans-serif; }
.np-head { display:flex; align-items:center; gap:11px; padding:14px 14px 12px 16px; flex:none;
  border-bottom:1px solid rgba(255,255,255,.07); }
.np-mark { display:flex; align-items:center; justify-content:center; width:32px; height:32px; flex:none;
  border-radius:9px; background:rgba(255,255,255,.07); box-shadow:inset 0 0 0 1px rgba(255,255,255,.05);
  color:rgba(255,255,255,.82); }
.np-title { min-width:0; flex:1 1 auto; }
.np-title h3 { margin:0; font-size:13.5px; font-weight:600; letter-spacing:-.01em; color:#F5F5F7; }
.np-title p { margin:1px 0 0; display:flex; align-items:center; gap:5px; min-width:0;
  font-size:11px; color:rgba(255,255,255,.42); }
.np-title p span { overflow:hidden; text-overflow:ellipsis; white-space:nowrap; }
.np-count { flex:none; min-width:20px; height:19px; padding:0 6px; display:inline-flex;
  align-items:center; justify-content:center; border-radius:99px; font-size:10.5px; font-weight:600;
  font-variant-numeric:tabular-nums; color:rgba(255,255,255,.62);
  background:rgba(255,255,255,.08); box-shadow:inset 0 0 0 1px rgba(255,255,255,.05); }
.np-ico { display:inline-flex; align-items:center; justify-content:center; width:28px; height:28px;
  flex:none; border:0; border-radius:8px; background:transparent; cursor:pointer;
  color:rgba(255,255,255,.5); transition:background-color .18s, color .18s, transform .3s cubic-bezier(.3,1.6,.45,1); }
.np-ico:hover { background:rgba(255,255,255,.08); color:#fff; }
.np-ico:active { transform:scale(.94); }
.np-ico:focus-visible { outline:1px solid rgba(255,255,255,.35); outline-offset:2px; }
.np-ico[data-danger]:hover { background:rgba(255,86,86,.14); color:#ff8f8f; }

.np-compose { flex:none; padding:12px 16px; border-bottom:1px solid rgba(255,255,255,.07);
  background:rgba(255,255,255,.018); }
.np-field { position:relative; }
.np-ta { width:100%; display:block; resize:none; min-height:62px; padding:10px 11px;
  border-radius:10px; border:1px solid rgba(255,255,255,.09); background:rgba(255,255,255,.04);
  color:#F5F5F7; font:inherit; line-height:1.5; outline:none;
  transition:border-color .18s, background-color .18s, box-shadow .18s; }
.np-ta::placeholder { color:rgba(255,255,255,.34); }
.np-ta:hover { background:rgba(255,255,255,.055); }
.np-ta:focus { border-color:rgba(255,255,255,.22); background:rgba(255,255,255,.06);
  box-shadow:0 0 0 3px rgba(255,255,255,.04); }
.np-compose-row { display:flex; align-items:center; justify-content:space-between; gap:10px; margin-top:9px; }
.np-hint { display:inline-flex; align-items:center; gap:6px; font-size:10.5px;
  color:rgba(255,255,255,.32); font-variant-numeric:tabular-nums; }
.np-kbd { display:inline-flex; align-items:center; height:17px; padding:0 5px; border-radius:4px;
  font-size:9.5px; font-weight:600; color:rgba(255,255,255,.5);
  background:rgba(255,255,255,.07); box-shadow:inset 0 0 0 1px rgba(255,255,255,.05); }
.np-add { display:inline-flex; align-items:center; gap:5px; height:28px; padding:0 12px;
  border:1px solid rgba(255,255,255,.14); border-radius:8px; cursor:pointer;
  background:rgba(255,255,255,.1); color:#fff; font:600 11.5px/1 inherit;
  transition:background-color .18s, opacity .18s, transform .3s cubic-bezier(.3,1.6,.45,1); }
.np-add:hover:not(:disabled) { background:rgba(255,255,255,.17); }
.np-add:active:not(:disabled) { transform:scale(.96); }
.np-add:disabled { opacity:.38; cursor:default; }
.np-spin { width:12px; height:12px; border-radius:99px; border:1.5px solid rgba(255,255,255,.28);
  border-top-color:#fff; animation:np-spin .7s linear infinite; }
@keyframes np-spin { to { transform:rotate(360deg); } }

.np-list { flex:1 1 auto; min-height:0; overflow-y:auto; padding:12px 16px 16px;
  display:flex; flex-direction:column; gap:8px; overscroll-behavior:contain; }
.np-note { border:1px solid rgba(255,255,255,.07); border-radius:10px; padding:11px 12px;
  background:rgba(255,255,255,.022); transition:background-color .18s, border-color .18s, opacity .18s; }
.np-note:hover { background:rgba(255,255,255,.045); border-color:rgba(255,255,255,.11); }
.np-note[data-editing] { background:rgba(255,255,255,.05); border-color:rgba(255,255,255,.16); }
.np-note[data-deleting] { opacity:.45; }
.np-body { margin:0; font-size:12.5px; line-height:1.6; color:rgba(255,255,255,.86);
  white-space:pre-wrap; overflow-wrap:anywhere; }
.np-meta { display:flex; align-items:center; justify-content:space-between; gap:8px; margin-top:8px; }
.np-when { display:inline-flex; align-items:center; gap:4px; font-size:10px;
  color:rgba(255,255,255,.34); font-variant-numeric:tabular-nums; }
.np-acts { display:flex; align-items:center; gap:2px; opacity:0; transition:opacity .16s; }
.np-note:hover .np-acts, .np-note:focus-within .np-acts { opacity:1; }
.np-mini { display:inline-flex; align-items:center; justify-content:center; width:24px; height:24px;
  border:0; border-radius:7px; background:transparent; cursor:pointer; color:rgba(255,255,255,.45);
  transition:background-color .16s, color .16s; }
.np-mini:hover { background:rgba(255,255,255,.09); color:#fff; }
.np-mini[data-danger]:hover { background:rgba(255,86,86,.14); color:#ff8f8f; }
.np-empty { flex:1 1 auto; display:flex; flex-direction:column; align-items:center;
  justify-content:center; text-align:center; gap:6px; padding:34px 20px; }
.np-empty .np-ring { display:flex; align-items:center; justify-content:center; width:46px; height:46px;
  margin-bottom:6px; border-radius:99px; border:1px solid rgba(255,255,255,.09);
  background:rgba(255,255,255,.035); color:rgba(255,255,255,.42); }
.np-empty strong { font-size:12.5px; font-weight:600; color:rgba(255,255,255,.8); }
.np-empty p { margin:0; max-width:230px; font-size:11.5px; line-height:1.55; color:rgba(255,255,255,.38); }
.np-skel { height:64px; border-radius:10px; border:1px solid rgba(255,255,255,.05);
  background:linear-gradient(90deg,rgba(255,255,255,.03),rgba(255,255,255,.07),rgba(255,255,255,.03));
  background-size:200% 100%; animation:np-shimmer 1.3s ease-in-out infinite; }
@keyframes np-shimmer { to { background-position:-200% 0; } }
@media (prefers-reduced-motion: reduce) {
  .np-skel, .np-spin { animation:none; }
  .np-ico, .np-add, .np-ta, .np-note { transition:none; }
}
`;

export function NotesPanel({
  open, onClose, entityId, entityType, entityName, onNoteCountChange,
}: NotesPanelProps) {
  const [notes, setNotes] = useState<Note[]>([]);
  const [loading, setLoading] = useState(false);
  const [newContent, setNewContent] = useState('');
  const [editingId, setEditingId] = useState<string | null>(null);
  const [editContent, setEditContent] = useState('');
  const [fullscreen, setFullscreen] = useState(false);
  const [saving, setSaving] = useState(false);
  const [deletingId, setDeletingId] = useState<string | null>(null);
  const { toast } = useToast();
  const isMobile = useIsMobile();

  const fetchNotes = useCallback(async () => {
    if (!open || !entityId) return;
    setLoading(true);
    try {
      const { data, error } = await supabase.rpc('get_entity_notes' as any, {
        p_entity_id: entityId,
        p_entity_type: entityType,
      });
      if (error) throw error;
      // The RPC shape has changed before; a non-array must not white-screen the app.
      const list = Array.isArray(data) ? (data as Note[]) : [];
      setNotes(list);
      onNoteCountChange?.(list.length);
    } catch (e: any) {
      console.error('Failed to fetch notes:', e);
    } finally {
      setLoading(false);
    }
  }, [open, entityId, entityType, onNoteCountChange]);

  useEffect(() => {
    fetchNotes();
  }, [open, entityId, entityType]);

  const handleCreate = async () => {
    if (!newContent.trim()) return;
    setSaving(true);
    try {
      const { error } = await supabase.rpc('create_entity_note' as any, {
        p_entity_id: entityId,
        p_entity_type: entityType,
        p_content: newContent.trim(),
      });
      if (error) throw error;
      setNewContent('');
      await fetchNotes();
      toast({ title: 'Note added' });
    } catch (e: any) {
      toast({ title: 'Error', description: e.message, variant: 'destructive' });
    } finally {
      setSaving(false);
    }
  };

  const handleUpdate = async (noteId: string) => {
    if (!editContent.trim()) return;
    setSaving(true);
    try {
      const { error } = await supabase.rpc('update_entity_note' as any, {
        p_note_id: noteId,
        p_content: editContent.trim(),
      });
      if (error) throw error;
      setEditingId(null);
      await fetchNotes();
      toast({ title: 'Note updated' });
    } catch (e: any) {
      toast({ title: 'Error', description: e.message, variant: 'destructive' });
    } finally {
      setSaving(false);
    }
  };

  const handleDelete = async (noteId: string) => {
    setDeletingId(noteId);
    try {
      const { error } = await supabase.rpc('delete_entity_note' as any, {
        p_note_id: noteId,
      });
      if (error) throw error;
      await fetchNotes();
      toast({ title: 'Note deleted' });
    } catch (e: any) {
      toast({ title: 'Error', description: e.message, variant: 'destructive' });
    } finally {
      setDeletingId(null);
    }
  };

  const EntityIcon = entityType === 'file' ? FileText : Folder;

  const content = (
    <div className="np">
      <style>{NP_CSS}</style>

      <div className="np-head">
        <span className="np-mark"><MessageSquare size={15} /></span>
        <div className="np-title">
          <h3>Notes</h3>
          <p><EntityIcon size={11} /><span>{entityName}</span></p>
        </div>
        {notes.length > 0 && <span className="np-count">{notes.length}</span>}
        {!isMobile && (
          <button
            type="button"
            className="np-ico"
            onClick={() => setFullscreen(!fullscreen)}
            aria-label={fullscreen ? 'Exit full screen' : 'Full screen'}
            title={fullscreen ? 'Exit full screen' : 'Full screen'}
          >
            {fullscreen ? <Minimize2 size={14} /> : <Maximize2 size={14} />}
          </button>
        )}
        <button type="button" className="np-ico" onClick={onClose} aria-label="Close notes" title="Close">
          <X size={15} />
        </button>
      </div>

      <div className="np-compose">
        <div className="np-field">
          <textarea
            className="np-ta"
            value={newContent}
            onChange={(e) => setNewContent(e.target.value)}
            placeholder={`Add a private note to this ${entityType}…`}
            aria-label={`New note for ${entityName}`}
            onKeyDown={(e) => {
              if (e.key === 'Enter' && (e.metaKey || e.ctrlKey)) {
                e.preventDefault();
                handleCreate();
              }
            }}
          />
        </div>
        <div className="np-compose-row">
          <span className="np-hint">
            {newContent.length > 0
              ? `${newContent.length} characters`
              : isMobile
                ? 'Only you can read these'
                : <><span className="np-kbd">⌘</span><span className="np-kbd">↵</span> to save</>}
          </span>
          <button
            type="button"
            className="np-add"
            onClick={handleCreate}
            disabled={!newContent.trim() || saving}
          >
            {saving ? <span className="np-spin" /> : <Plus size={12} />}
            Add note
          </button>
        </div>
      </div>

      {loading && notes.length === 0 ? (
        <div className="np-list" aria-busy="true">
          <div className="np-skel" />
          <div className="np-skel" style={{ animationDelay: '120ms' }} />
          <div className="np-skel" style={{ animationDelay: '240ms' }} />
        </div>
      ) : notes.length === 0 ? (
        <div className="np-empty">
          <span className="np-ring"><MessageSquare size={19} /></span>
          <strong>No notes yet</strong>
          <p>Notes are encrypted like the rest of this {entityType}. Only you can read them.</p>
        </div>
      ) : (
        <div className="np-list">
          {notes.map((note) => {
            const editing = editingId === note.id;
            return (
              <div
                key={note.id}
                className="np-note"
                data-editing={editing ? 'true' : undefined}
                data-deleting={deletingId === note.id ? 'true' : undefined}
              >
                {editing ? (
                  <>
                    <textarea
                      className="np-ta"
                      value={editContent}
                      onChange={(e) => setEditContent(e.target.value)}
                      autoFocus
                      aria-label="Edit note"
                      onKeyDown={(e) => {
                        if (e.key === 'Enter' && (e.metaKey || e.ctrlKey)) {
                          e.preventDefault();
                          handleUpdate(note.id);
                        }
                        if (e.key === 'Escape') setEditingId(null);
                      }}
                    />
                    <div className="np-meta">
                      <span className="np-when"><Clock size={10} />editing</span>
                      <div className="np-acts" style={{ opacity: 1 }}>
                        <button
                          type="button"
                          className="np-add"
                          onClick={() => handleUpdate(note.id)}
                          disabled={saving || !editContent.trim()}
                          style={{ height: 24 }}
                        >
                          {saving ? <span className="np-spin" /> : <Check size={11} />}
                          Save
                        </button>
                        <button
                          type="button"
                          className="np-mini"
                          onClick={() => setEditingId(null)}
                          aria-label="Cancel edit"
                          title="Cancel"
                        >
                          <X size={12} />
                        </button>
                      </div>
                    </div>
                  </>
                ) : (
                  <>
                    <p className="np-body">{note.content}</p>
                    <div className="np-meta">
                      <span className="np-when">
                        <Clock size={10} />
                        {note.updated_at && !Number.isNaN(new Date(note.updated_at).getTime())
                          ? formatDistanceToNow(new Date(note.updated_at), { addSuffix: true })
                          : 'just now'}
                      </span>
                      <div className="np-acts">
                        <button
                          type="button"
                          className="np-mini"
                          onClick={() => { setEditingId(note.id); setEditContent(note.content); }}
                          aria-label="Edit note"
                          title="Edit"
                        >
                          <Pencil size={11} />
                        </button>
                        <button
                          type="button"
                          className="np-mini"
                          data-danger
                          onClick={() => handleDelete(note.id)}
                          disabled={deletingId === note.id}
                          aria-label="Delete note"
                          title="Delete"
                        >
                          <Trash2 size={11} />
                        </button>
                      </div>
                    </div>
                  </>
                )}
              </div>
            );
          })}
        </div>
      )}
    </div>
  );

  if (!open) return null;

  if (isMobile) {
    return (
      <BottomSheet open={open} onOpenChange={(o) => { if (!o) onClose(); }}>
        <BottomSheetContent hideHandle hideClose className="border-none bg-transparent p-0">
          <div className="relative flex min-h-[85vh] flex-col overflow-hidden rounded-t-[24px] bg-[#111312]">
            {content}
          </div>
        </BottomSheetContent>
      </BottomSheet>
    );
  }

  return (
    <Dialog open={open} onOpenChange={(o) => { if (!o) onClose(); }}>
      <DialogContent
        className={cn(
          '!p-0 !gap-0 overflow-hidden !rounded-2xl border-white/10 shadow-2xl',
          fullscreen ? '!max-w-[min(92vw,1080px)] !h-[min(88vh,900px)]' : '!max-w-[440px] !h-[min(70vh,620px)]',
        )}
      >
        {content}
      </DialogContent>
    </Dialog>
  );
}

export function NoteCountIndicator({ count, className }: { count: number; className?: string }) {
  if (count === 0) return null;
  return (
    <span className={cn(
      'inline-flex items-center gap-0.5 text-[10px] font-medium text-primary/60',
      className,
    )}>
      <MessageSquare className="w-2.5 h-2.5" />
      {count}
    </span>
  );
}
