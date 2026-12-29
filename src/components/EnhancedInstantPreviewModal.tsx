import React, { useCallback, useEffect, useRef, useState } from 'react';
import { animate, motion, useMotionValue, useReducedMotion, useSpring, useTransform } from 'framer-motion';
import { Dialog, DialogOverlay, DialogPortal } from '@/components/ui/dialog';
import { Dialog as DialogPrimitive } from '@base-ui/react/dialog';
import {
  AlertCircle, Download, FileText, Share2, Lock, X,
} from '@/lib/icon-map';
import { cn } from '@/lib/utils';
import { downloadFilePreview } from '@/lib/res54';
import { readV4Meta } from '@/lib/e2e-v4-preview';
import { hasV4Master } from '@/lib/e2e-v4-session';
import { reportClientError } from '@/lib/client-errors';
import { smartDownload, createFileShare, formatBytes } from '@/lib/api';
import { useToast } from '@/hooks/use-toast';
import { Loader } from '@/components/ui/Loader';
import { useIsMobile } from '@/hooks/use-mobile';
import { isVaultUnlocked, getVaultFileMeta, decryptVaultBytes } from '@/lib/zk-vault-session';
import { supabase } from '@/integrations/supabase/client';

import SealedMediaFrame from './SealedMediaFrame';
import { FileUpdateService } from '@/services/FileUpdateService';

/** The full editor (code, hybrid markdown, canvas) is heavy — load it on demand. */
const EnhancedTextEditor = React.lazy(() => import('./EnhancedTextEditor'));


// Viewers — sealed frames for all inline types; only the streaming player and
// EPUB/PDF/3D (which need their own React runtimes) remain in the app origin.
import CBVideoPlayer from './cbVideoPlayer';
import OptimizedPDFViewer from '@/components/OptimizedPDFViewer';
import ModelViewer from '@/components/ModelViewer';
import DeepReadReader from './DeepReadReader';

import { assertNoAppOriginPreviewUrl } from '@/lib/sealed-preview-policy';
import { previewTabs, detectKind, type PreviewKind } from '@/services/preview-tabs';
import { GRAIN_CSS } from './grain';
import { DOCK_CSS, Icons } from '@/components/FloatingDock';   // the dashboard dock's own tokens + icons: identical look, zero drift

// SECURITY: no module-level plaintext cache. Decrypted files live only for the
// lifetime of the open modal and are revoked/zeroed on close (see cleanup below).
// A shared cache would leave up to N plaintext files reachable from any script
// running in the app origin (XSS or a host-permission extension).

const SPRING = { type: 'spring' as const, stiffness: 360, damping: 28, mass: 0.8 };

const KIND_LABEL: Record<string, string> = {
  pdf: 'PDF document', image: 'Image', video: 'Video', audio: 'Audio',
  text: 'Text file', markdown: 'Markdown', epub: 'EPUB book', font: 'Font file',
  spreadsheet: 'Spreadsheet', archive: 'Archive', model: '3D model',
};

const PREVIEW_CSS = `${GRAIN_CSS}
.pv-root { --pv-line: rgba(232,231,225,.10); color: #e8e7e1;
  /* html is zoomed by --sq-scale: an unscaled 100dvh would hang below the window. */
  position: fixed; top: 0; left: 0; right: 0; bottom: auto;
  width: calc(100vw / var(--sq-scale, 1)); height: calc(100dvh / var(--sq-scale, 1));
  max-width: calc(100vw / var(--sq-scale, 1)); max-height: calc(100dvh / var(--sq-scale, 1));
  overflow: hidden; overscroll-behavior: contain; }
.pv-stage { position: relative; flex: 1; min-height: 0; min-width: 0; overflow: hidden; background: var(--sa-bg, #0c0d09); }
/* No viewer may push the frame wider or taller than the stage. */
.pv-stage > * { max-width: 100%; max-height: 100%; }
/* Viewers that ship their own top bar (PDF, editor, player, reader) get the
   strip below the identity bar instead of sharing it, so the two never stack. */
.pv-stage[data-reserve-top] { padding-top: 54px; }
.pv-chrome { position: absolute; inset: 0; z-index: 80; pointer-events: none; }

/* The dock is the only hit-target: when submerged just its visible sliver catches the pointer,
   so the viewer underneath keeps every pixel of the corner. */
/* Dock visuals come from DOCK_CSS (.sq-face / .sq-round / .sq-hit): the exact faces of the dashboard dock.
   Only placement + the jelly shell live here. Open position === dashboard dock position. */
/* Anchor with plain CSS, never with animated inline values: on wide viewports
   a moving right/bottom can leave the dock stranded off-screen. */
.pv-dock.sq-orb-slot { position: absolute !important; display: block !important;
  right: max(20px, env(safe-area-inset-right)) !important;
  bottom: calc(20px + env(safe-area-inset-bottom)) !important;
  min-width: 114px; min-height: 52px; pointer-events: auto; touch-action: none; cursor: pointer; }
.pv-dock.sq-orb-slot[data-edge="true"] { top: 50% !important; bottom: auto !important; min-width: 52px; min-height: 114px; }
.pv-blob { position: absolute; inset: 0; height: auto; border-radius: inherit; pointer-events: none; }
.pv-dock-row { position: absolute; display: flex; gap: 10px; }

/* Identity bar: name and actions stay legible over any viewer, and the scrim
   fades out so the document underneath is never boxed in. */
.pv-top {
  position: absolute; inset: 0 0 auto 0; z-index: 2; pointer-events: auto;
  display: flex; align-items: center; gap: 12px;
  padding: 12px 14px 30px;
  background: linear-gradient(180deg, rgba(8,9,8,.92) 0%, rgba(8,9,8,.72) 46%, transparent 100%);
}
.pv-chrome[data-solid-top] .pv-top { padding-bottom: 12px; border-bottom: 1px solid var(--pv-line);
  background: rgba(8,9,8,.94); }
.pv-top-l { display: flex; align-items: center; gap: 10px; min-width: 0; flex: 1 1 auto; }
.pv-top-ico { display: flex; align-items: center; justify-content: center; width: 30px; height: 30px;
  flex: none; border-radius: 9px; border: 1px solid var(--pv-line);
  background: rgba(255,255,255,.05); color: rgba(232,231,225,.82); }
.pv-top-t { min-width: 0; }
.pv-top-name { margin: 0; font-size: 13px; font-weight: 600; letter-spacing: -.01em; color: #f2f1ec;
  white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.pv-top-meta { margin: 2px 0 0; display: flex; align-items: center; gap: 6px;
  font-size: 10.5px; font-weight: 500; color: rgba(232,231,225,.44); }
.pv-top-meta i { font-style: normal; opacity: .5; }
.pv-sealed { display: inline-flex; align-items: center; gap: 3px; padding: 1px 6px 1px 4px;
  border-radius: 99px; background: rgba(143,167,255,.14); box-shadow: inset 0 0 0 1px rgba(143,167,255,.22);
  color: #b9c6ff; font-size: 9.5px; font-weight: 600; letter-spacing: .02em; text-transform: uppercase; }
.pv-top-r { display: flex; align-items: center; gap: 6px; flex: none; }
.pv-act { display: inline-flex; align-items: center; gap: 6px; height: 30px; padding: 0 11px;
  border-radius: 9px; cursor: pointer; font: 600 11.5px/1 var(--font-ui);
  border: 1px solid var(--pv-line); background: rgba(20,21,20,.72); color: #e8e7e1;
  -webkit-backdrop-filter: blur(14px); backdrop-filter: blur(14px);
  transition: background-color .18s, border-color .18s, transform .3s var(--ease-out); }
.pv-act:hover { background: rgba(255,255,255,.1); border-color: rgba(232,231,225,.24); }
.pv-act:active { transform: scale(.96); }
.pv-act:focus-visible { outline: 1px solid rgba(232,231,225,.4); outline-offset: 2px; }
.pv-act-ico { width: 30px; padding: 0; justify-content: center; }
@media (max-width: 560px) {
  .pv-act span { display: none; }
  .pv-act { width: 30px; padding: 0; justify-content: center; }
  .pv-top { padding: 10px 10px 26px; }
}
.pv-pill { display: grid; place-items: center; width: 42px; height: 42px; padding: 0; border-radius: 999px;
  border: 1px solid var(--pv-line); background: rgba(13,14,13,.86); color: #e8e7e1; cursor: pointer; }
.pv-loading { display: grid; place-items: center; gap: 14px; height: 100%; color: rgba(232,231,225,.5); font: 400 11px/1 var(--sa-mono, ui-monospace, monospace); }
.pv-error { display: grid; place-items: center; align-content: center; gap: 12px; height: 100%; text-align: center;
  padding: 24px; max-width: 520px; margin: 0 auto; }
.pv-error p { margin: 0; overflow-wrap: anywhere; color: rgba(232,231,225,.72); font-size: 13px; line-height: 1.5; }
.pv-error-actions { display: flex; gap: 8px; margin-top: 4px; }
.pv-error-btn { display: inline-flex; align-items: center; gap: 7px; height: 34px; padding: 0 14px; border-radius: 999px;
  border: 1px solid var(--pv-line); background: rgba(13,14,13,.86); color: #e8e7e1; font-size: 12.5px; cursor: pointer; }
.pv-error-btn:hover { border-color: rgba(232,231,225,.24); }
.pv-generic { display: grid; place-items: center; gap: 16px; height: 100%; text-align: center; }
.pv-generic-ico { width: 72px; height: 72px; display: grid; place-items: center; border-radius: 999px;
  border: 1px solid var(--pv-line); background: rgba(13,14,13,.86); color: #e8e7e1; }
`;

const CustomDialogContent = React.forwardRef<
  React.ElementRef<typeof DialogPrimitive.Popup>,
  React.ComponentPropsWithoutRef<typeof DialogPrimitive.Popup>
>(({ className, children, ...props }, ref) => (
  <DialogPortal>
    <DialogOverlay className="z-[90] bg-background transition-opacity duration-200" />
    <DialogPrimitive.Popup ref={ref} className={cn('pv-root z-[90] flex flex-col rounded-none border-0 bg-background text-foreground overflow-hidden', className)} {...props}>
      {children}
    </DialogPrimitive.Popup>
  </DialogPortal>
));
CustomDialogContent.displayName = 'CustomDialogContent';

/** In-place editing needs a writable, non-shared, non-vault row. */
const canEditInPlace = (file: any): boolean =>
  !!file?.id && !file?.shared && file?.encryption_key !== 'e2e_v4';

interface EnhancedInstantPreviewModalProps {
  file: any; isOpen: boolean; onClose: () => void;
  onDownload?: () => void; onShare?: () => void; onNext?: () => void;
  onPrevious?: () => void; hasNext?: boolean; hasPrevious?: boolean;
  currentIndex?: number; totalFiles?: number; shareId?: string;
  shareCredentials?: { password?: string; country?: string; deviceFingerprint?: string };
  onOpenEpubReader?: (file: any) => void; onShareChange?: () => void;
  siblingFiles?: any[]; onNavigateToFile?: (file: any) => void;
}

const EnhancedInstantPreviewModal: React.FC<EnhancedInstantPreviewModalProps> = ({
  file, isOpen, onClose, onDownload, onShare, onNext, onPrevious,
  hasNext = false, hasPrevious = false, shareId, shareCredentials, onShareChange,
}) => {
  const reduce = !!useReducedMotion();
  const isMobile = useIsMobile();
  const { toast } = useToast();
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [decodedBlob, setDecodedBlob] = useState<Blob | null>(null);
  const v4PreviewRef = useRef(false);
  const [blobUrl, setBlobUrl] = useState<string | null>(null);
  const [vaultUnlockTick, setVaultUnlockTick] = useState(0);
  const vaultRequestedFor = useRef(0);
  const loadGen = useRef(0);
  const closing = useRef(false);
  const kind: PreviewKind = file ? detectKind(file) : 'other';
  // CBVideoPlayer owns the bottom edge with its controls → the dock parks on the right-centre wall instead
  const isCbVideo = kind === 'video' && !!file?.encrypted && file?.storage_path === 'res54_distributed';


  // Register the open file as a tab when the modal opens
  useEffect(() => {
    if (isOpen && file) previewTabs.open(file, kind, file.name || 'Preview');
  }, [isOpen, file?.id, kind]);

  // SECURITY: when the modal closes or unmounts, drop all plaintext references
  // and revoke blob URLs immediately. No decrypted data survives the preview.
  useEffect(() => {
    if (isOpen) return;
    setDecodedBlob(null);
    v4PreviewRef.current = false;
    setBlobUrl(prev => { if (prev && prev !== 'virtual-hls-stream') URL.revokeObjectURL(prev); return null; });
  }, [isOpen]);
  useEffect(() => () => {
    setDecodedBlob(null);
    v4PreviewRef.current = false;
    setBlobUrl(prev => { if (prev && prev !== 'virtual-hls-stream') URL.revokeObjectURL(prev); return null; });
  }, []);

  // Esc / viewers' own onClose / history-back → minimize (tab stays in the stack).
  // The dock's X → close (tab is removed). Two different intents, two different paths.
  const leave = useCallback((remove: boolean) => {
    if (closing.current) return;
    closing.current = true;
    if (remove && file?.id) previewTabs.close(file.id); // ASSUMED API — see notes
    else previewTabs.minimize();
    if (document.fullscreenElement) (document as any).exitFullscreen?.();
    if (window.history.state?.previewModal) window.history.back();
    onClose();
  }, [onClose, file?.id]);
  const close = useCallback(() => leave(false), [leave]);
  useEffect(() => {
    if (!isOpen) { closing.current = false; return; }
    window.history.pushState({ previewModal: true }, '');
    const onPop = () => { if (!closing.current) { closing.current = true; onClose(); } };
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') { e.preventDefault(); close(); }
      if (e.key === 'ArrowRight' && hasNext) onNext?.();
      if (e.key === 'ArrowLeft' && hasPrevious) onPrevious?.();
    };
    window.addEventListener('popstate', onPop);
    window.addEventListener('keydown', onKey);
    return () => { window.removeEventListener('popstate', onPop); window.removeEventListener('keydown', onKey); };
  }, [isOpen, close, onClose, hasNext, hasPrevious, onNext, onPrevious]);

  // Re-run the preview when the generic vault unlock completes.
  useEffect(() => {
    const retry = () => setVaultUnlockTick((t) => t + 1);
    window.addEventListener('squidcloud:vault-unlocked-for-file', retry);
    return () => window.removeEventListener('squidcloud:vault-unlocked-for-file', retry);
  }, []);

  /* One vault prompt per attempt: the dashboard owns the dialog, so a locked
     vault is a single request rather than one per caller. */
  const requestVaultUnlock = useCallback(() => {
    if (vaultRequestedFor.current === loadGen.current) return;
    vaultRequestedFor.current = loadGen.current;
    window.dispatchEvent(new CustomEvent('squidcloud:vault-unlock-for-file', {
      detail: { reason: 'Unlock your vault to view this encrypted file' },
    }));
  }, []);

  // Decrypt (skip for streaming video/3D handled by their own loaders)
  useEffect(() => {
    if (!isOpen || !file?.id) return;
    const gen = ++loadGen.current;
    if (kind === 'video' && file?.encrypted && file?.storage_path === 'res54_distributed') {
      setBlobUrl('virtual-hls-stream'); setLoading(false); return;
    }
    const isModel = kind === 'model';
    if (isModel) { setLoading(false); return; }
    setLoading(true); setError(null);
    /* Vault-sealed files must be decrypted before any viewer sees them. */
    const vaultLocked = (message: string) => Object.assign(new Error(message), { vaultLocked: true });
    (async () => {
      /* Ask for the password before fetching bytes: the gate used to run only
         after a successful download, so a locked vault surfaced whatever
         download error came first (missing chunk index, provider 403) and
         never prompted. */
      const sealMeta = await getVaultFileMeta(file.id).catch(() => null);
      if (sealMeta && !isVaultUnlocked()) {
        requestVaultUnlock();
        throw vaultLocked('Unlock your vault to view this file');
      }
      const sealVaultBlob = async (b: Blob): Promise<Blob | null> => {
        if (!sealMeta) return b;
        if (!isVaultUnlocked()) { requestVaultUnlock(); setLoading(false); return null; }
        const { data: { user } } = await supabase.auth.getUser();
        const plain = await decryptVaultBytes(
          await b.arrayBuffer(), user?.id || file.user_id || '', sealMeta.salt, sealMeta.iv,
        );
        return new Blob([plain], { type: file.type || 'application/octet-stream' });
      };
      try {
        // New v4 files: decrypt only the frames covered by the first chunks.
        // No full download, no legacy vault metadata lookup.
        const v4Meta = readV4Meta(file);
        if (v4Meta) {
          if (!hasV4Master()) {
            requestVaultUnlock();
            throw vaultLocked('Unlock your vault to view this file');
          }
          const { downloadV4Preview } = await import('@/lib/res54');
          const { data: { user } } = await supabase.auth.getUser();
          if (!user) throw new Error('Sign in to preview this file');
          const preview = await downloadV4Preview(file.id, user.id, 3, { fileRecord: file, shareId, shareCredentials });
          v4PreviewRef.current = true;
          setBlobUrl(null);
          setDecodedBlob(preview.blob);
          setLoading(false);
          return;
        }

        const quick = kind === 'text' || kind === 'markdown' || kind === 'image';
        let blob: Blob;
        if (quick) {
          const p = await downloadFilePreview(file.id, 3, { shareId, shareCredentials });
          blob = p.blob;
          if (p.isPartial) {
            smartDownload(file.id, { reason: 'preview', fileName: file.name, shareId, shareCredentials })
              .then(async full => {
                if (loadGen.current !== gen) return;
                const m = await getVaultFileMeta(file.id);
                let out = full;
                if (m) {
                  if (!isVaultUnlocked()) { requestVaultUnlock(); return; }
                  const { data: { user } } = await supabase.auth.getUser();
                  const plain = await decryptVaultBytes(await full.arrayBuffer(), user?.id || file.user_id || '', m.salt, m.iv);
                  out = new Blob([plain], { type: file.type || 'application/octet-stream' });
                }
                setBlobUrl(prev => {
                  if (prev && prev !== 'virtual-hls-stream') URL.revokeObjectURL(prev);
                  // Only the model loader needs an app-origin object URL.
                  // Every rendered preview kind receives the Blob directly and
                  // creates its object URL inside a sealed frame.
                  return isModel ? URL.createObjectURL(out) : null;
                });
                setDecodedBlob(out);
              }).catch(() => {});
          }
        } else {
          blob = await smartDownload(file.id, { reason: 'preview', fileName: file.name, shareId, shareCredentials });
        }
        if (loadGen.current !== gen) return;

        const finalBlob = await sealVaultBlob(blob);
        if (!finalBlob) return;

        setBlobUrl(prev => {
          if (prev && prev !== 'virtual-hls-stream') URL.revokeObjectURL(prev);
          return isModel ? URL.createObjectURL(finalBlob) : null;
        });
        setDecodedBlob(finalBlob); setLoading(false);
      } catch (e: any) {
        const needsVault = e?.vaultLocked === true || /vault locked|unlock (your|the) vault/i.test(String(e?.message || ''));
        /* A chunk-limited preview can fail where a full download succeeds —
           older chunk indexes, or a provider that rejects ranged reads. Try
           the whole file once before telling the user anything. A locked vault
           is not that: the full download cannot decrypt it either, and asking
           it for one raises a BYOK prompt that cannot succeed. */
        if (!needsVault && !isModel && loadGen.current === gen) {
          try {
            const full = await smartDownload(file.id, { reason: 'preview-fallback', fileName: file.name, shareId });
            const sealed = await sealVaultBlob(full);
            if (sealed && loadGen.current === gen) {
              setBlobUrl(prev => {
                if (prev && prev !== 'virtual-hls-stream') URL.revokeObjectURL(prev);
                return isModel ? URL.createObjectURL(sealed) : null;
              });
              setDecodedBlob(sealed); setError(null); setLoading(false);
              return;
            }
          } catch { /* keep the original failure */ }
        }
        void reportClientError('preview', e, file?.id);
        if (needsVault) requestVaultUnlock();
        if (loadGen.current === gen) {
          setError(describePreviewError(e, file));
          setLoading(false);
        }
      }
    })();
  }, [isOpen, file?.id, kind, shareId, vaultUnlockTick, requestVaultUnlock]);

  const handleDownload = useCallback(async () => {
    if (onDownload) { onDownload(); return; }
    try {
      const v4 = v4PreviewRef.current;
      const havePlaintext = !!decodedBlob && !v4;
      /* Ask for the vault before fetching bytes: a locked vault used to download
         first, fail on whatever the provider said, and never prompt. */
      if (!havePlaintext) {
        const sealed = v4 ? !!readV4Meta(file) : !!(await getVaultFileMeta(file.id).catch(() => null));
        const locked = v4 ? !hasV4Master() : sealed && !isVaultUnlocked();
        if (sealed && locked) {
          requestVaultUnlock();
          toast({ title: 'Unlock your vault', description: 'Unlock the vault to download this file.' });
          return;
        }
      }
      const blob = v4
        ? await smartDownload(file.id, { reason: 'download', fileName: file.name, shareId })
        : decodedBlob || await smartDownload(file.id, { reason: 'download', fileName: file.name, shareId });
      // If this is a client-encrypted vault file, decryptedBlob already holds
      // plaintext from the load path; only decrypt here when not already loaded.
      let out = blob;
      if (!havePlaintext) {
        const m = await getVaultFileMeta(file.id);
        if (m) {
          if (!isVaultUnlocked()) {
            requestVaultUnlock();
            throw Object.assign(new Error('Unlock the vault to download this file'), { vaultLocked: true });
          }
          const { data: { user } } = await supabase.auth.getUser();
          const plain = await decryptVaultBytes(await blob.arrayBuffer(), user?.id || file.user_id || '', m.salt, m.iv);
          out = new Blob([plain], { type: file.type || 'application/octet-stream' });
        }
      }
      const url = URL.createObjectURL(out);
      const a = document.createElement('a'); a.href = url; a.download = file.name;
      document.body.appendChild(a); a.click(); a.remove();
    } catch (e: any) {
      if (e?.vaultLocked) { toast({ title: 'Unlock your vault', description: 'Unlock the vault to download this file.' }); return; }
      toast({ title: 'Download failed', description: e?.message, variant: 'destructive' });
    }
  }, [onDownload, decodedBlob, file?.id, file?.name, shareId, toast, requestVaultUnlock]);

  const handleShare = useCallback(async () => {
    if (onShare) { await onShare(); onShareChange?.(); return; }
    try { const { shareUrl } = await createFileShare(file.id); await navigator.clipboard.writeText(shareUrl); toast({ title: 'Share link copied' }); onShareChange?.(); }
    catch (e: any) { toast({ title: 'Share failed', description: e?.message, variant: 'destructive' }); }
  }, [onShare, file?.id, onShareChange, toast]);

  if (!file) return null;

  /* Viewers that render their own top bar: PDF tools, the editor, the player and
     the reader. The preview bar reserves that strip for them. */
  const ownTopBar = kind === 'video' || kind === 'pdf' || kind === 'text' || kind === 'markdown' || kind === 'epub';

  const renderBody = () => {
    // Fail closed: only the 3D loader may hold an app-origin object URL.
    // Every other preview kind must receive the Blob and scope its own URL
    // inside a sealed, opaque-origin frame.
    if (kind !== 'model' && blobUrl) assertNoAppOriginPreviewUrl(blobUrl, window.location.origin);
    if (kind === 'video') {
      if (file?.encrypted && file?.storage_path === 'res54_distributed') return <CBVideoPlayer file={file} autoPlay className="h-full w-full" shareId={shareId} />;
      return decodedBlob ? <SealedMediaFrame blob={decodedBlob} kind="video" name={file.name} /> : <Loading />;
    }
    if (kind === 'audio') return decodedBlob
      ? <SealedMediaFrame blob={decodedBlob} kind="audio" name={file.name} />
      : <Loading />;
    if (kind === 'epub') return <DeepReadReader file={file} source="local" isOpen onClose={close} />;
    if (loading) return <Loading />;
    if (error) return (
      <div className="pv-error">
        <AlertCircle size={26} />
        <p>{error}</p>
        <div className="pv-error-actions">
          <button className="pv-error-btn" onClick={() => setVaultUnlockTick(t => t + 1)}>Try again</button>
          <button className="pv-error-btn" onClick={handleDownload}><Download size={15} /> Download</button>
        </div>
      </div>
    );
    if (!decodedBlob && kind !== 'model') return <Loading />;

    switch (kind) {
      case 'pdf': return <OptimizedPDFViewer file={file} blobUrl={null} pdfBlob={decodedBlob!} onClose={close} onDownload={handleDownload} />;
      case 'image': return <SealedMediaFrame blob={decodedBlob!} kind="image" name={file.name} />;
      case 'text':
      case 'markdown': return (
        <React.Suspense fallback={<Loading />}>
          <EnhancedTextEditor
            file={file}
            decodedBlob={decodedBlob!}
            readonly={!canEditInPlace(file)}
            onSave={async (blob) => {
              const text = await blob.text();
              const res = await FileUpdateService.updateTextFile(file.id, text, file);
              if (!res.success) throw new Error(res.error || 'Save failed');
              toast({ title: 'File saved', description: 'Re-encrypted and uploaded.' });
              onShareChange?.();
            }}
          />
        </React.Suspense>
      );
      case 'font': return <SealedMediaFrame blob={decodedBlob!} kind="font" name={file.name} />;
      case 'spreadsheet':
      case 'archive': return <div className="pv-generic"><div className="pv-generic-ico"><FileText size={28} /></div><p className="text-sm text-muted-foreground">Download to open {kind} file.</p><button className="pv-pill" onClick={handleDownload}><Download size={17} /></button></div>;
      case 'model': return <ModelViewer src={blobUrl || file.url || ''} fileName={file.name} fileType={file.type} />;
      default: return <div className="pv-generic"><div className="pv-generic-ico"><FileText size={28} /></div><p className="text-sm text-muted-foreground">No inline preview — download to open.</p><button className="pv-pill" onClick={handleDownload}><Download size={17} /></button></div>;
    }
  };

  return (
    <Dialog open={isOpen} onOpenChange={(o) => { if (!o) close(); }}>
      <CustomDialogContent>
        <style>{DOCK_CSS}</style>
        <style>{PREVIEW_CSS}</style>
        <DialogPrimitive.Title className="sr-only">Preview {file.name}</DialogPrimitive.Title>
        <DialogPrimitive.Description className="sr-only">Full-screen file preview.</DialogPrimitive.Description>
        <motion.div className="pv-stage" data-reserve-top={ownTopBar || undefined} initial={reduce ? false : { opacity: 0, scale: 0.985 }} animate={{ opacity: 1, scale: 1 }} transition={SPRING}>
          {renderBody()}
        </motion.div>

        <div className="pv-chrome" data-solid-top={ownTopBar || undefined}>
          <div className="pv-top">
            <div className="pv-top-l">
              <span className="pv-top-ico" aria-hidden="true"><FileText size={15} /></span>
              <div className="pv-top-t">
                <p className="pv-top-name" title={file.name}>{file.name}</p>
                <p className="pv-top-meta">
                  <span>{KIND_LABEL[kind] || 'File'}</span>
                  {typeof file.size === 'number' && <><i>·</i><span>{formatBytes(file.size)}</span></>}
                  {file.encrypted && <span className="pv-sealed"><Lock size={8} />sealed</span>}
                </p>
              </div>
            </div>
            <div className="pv-top-r">
              <button type="button" className="pv-act" onClick={handleDownload} title="Download">
                <Download size={13} /><span>Download</span>
              </button>
              <button type="button" className="pv-act" onClick={handleShare} title="Share">
                <Share2 size={13} /><span>Share</span>
              </button>
              <button type="button" className="pv-act pv-act-ico" onClick={() => leave(true)} aria-label="Close preview" title="Close">
                <X size={14} />
              </button>
            </div>
          </div>
          <FloatingDock reduce={reduce} side={isCbVideo ? 'edge' : 'corner'} resetKey={file.id} onMinimize={close} onClose={() => leave(true)} />
        </div>
      </CustomDialogContent>
    </Dialog>
  );
};

/* ── The one floating dock. Looks and sits exactly like the dashboard dock (two 52px faces, 10px gap,
      20px from the corner), so opening/closing a preview never shifts the UI.
      After 2s it is thrown into the wall as jelly: square where it touches, round where it is free,
      wobbling to rest. Magnetic: bulges toward an approaching cursor, pops open on contact, can be pulled
      like tethered gel. 'edge' mode (CBVideoPlayer) parks it on the right-centre wall, away from the
      player's controls. ── */
type DockSide = 'corner' | 'edge';
const GEO = {
  corner: { open: { w: 114, h: 52 }, dock: { w: 58, h: 54 }, r: [28, 8, 0, 8] },   // radii: TL TR BR BL
  edge:   { open: { w: 52, h: 114 }, dock: { w: 34, h: 68 }, r: [17, 0, 0, 17] },
} as const;
const OPEN_R = 26;
const spring = (stiffness: number, damping: number, extra: object = {}) => ({ type: 'spring' as const, stiffness, damping, mass: 1, ...extra });
const rubber = (d: number) => (d > 0 ? 96 * (1 - Math.exp(-d / 120)) : 0);   // soft-capped stretch
const faceSpring = { type: 'spring' as const, stiffness: 520, damping: 15, mass: 0.8 };

const MinimizeGlyph: React.FC<{ size?: number }> = ({ size = 20 }) => (
  <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={1.7} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    <path d="M9 4.5V9H4.5M15 4.5V9h4.5M9 19.5V15H4.5M15 19.5V15h4.5" />
  </svg>
);

const FloatingDock: React.FC<{ reduce: boolean; side: DockSide; resetKey: unknown; onMinimize: () => void; onClose: () => void }> = ({ reduce, side, resetKey, onMinimize, onClose }) => {
  const edge = side === 'edge';
  const g = GEO[side];
  const geo = useRef<typeof GEO[DockSide]>(g); geo.current = g;

  const w = useMotionValue<number>(g.open.w), h = useMotionValue<number>(g.open.h);
  const rTL = useMotionValue(OPEN_R), rTR = useMotionValue(OPEN_R), rBR = useMotionValue(OPEN_R), rBL = useMotionValue(OPEN_R);
  const mw = useSpring(0, { stiffness: 190, damping: 13, mass: 0.8 });
  const mh = useSpring(0, { stiffness: 190, damping: 13, mass: 0.8 });
  const width = useTransform([w, mw], ([a, b]: number[]) => Math.max(24, a + b));
  const height = useTransform([h, mh], ([a, b]: number[]) => Math.max(24, a + b));
  const radius = useTransform([rTL, rTR, rBR, rBL], (v: number[]) => v.map((n) => `${Math.max(0, n)}px`).join(' '));
  const y = useTransform(height, (v) => (geo.current === GEO.edge ? -v / 2 : 0));
  const rowOpacity = useTransform([w, h], ([a, b]: number[]) => {   // 0 = jelly blob, 1 = open faces
    const G = geo.current, e = G === GEO.edge, v = e ? b : a, lo = e ? G.dock.h : G.dock.w, hi = e ? G.open.h : G.open.w;
    return Math.min(1, Math.max(0, (v - lo - 6) / (hi - lo - 18)));
  });
  const rowScale = useTransform(rowOpacity, (o) => 0.55 + 0.45 * o);
  const rowEvents = useTransform(rowOpacity, (o) => (o > 0.6 ? 'auto' : 'none'));
  const blobOpacity = useTransform(rowOpacity, (o) => 1 - Math.min(1, o * 1.15));

  const isOpen = useRef(true), panning = useRef(false), timer = useRef<number>();

  const settle = useCallback((open: boolean) => {
    isOpen.current = open;
    const G = geo.current;
    if (open) { mw.set(0); mh.set(0); }
    if (reduce) {
      w.set(open ? G.open.w : G.dock.w); h.set(open ? G.open.h : G.dock.h);
      [rTL, rTR, rBR, rBL].forEach((v, i) => v.set(open ? OPEN_R : G.r[i]));
      return;
    }
    if (open) {
      animate(w, G.open.w, spring(300, 12));
      animate(h, G.open.h, spring(320, 13, { velocity: edge ? 140 : -140 }));
      [rTL, rTR, rBR, rBL].forEach((v) => animate(v, OPEN_R, spring(260, 15)));
    } else {
      animate(w, G.dock.w, spring(210, 9));
      animate(h, G.dock.h, spring(240, 10, { velocity: 260 }));
      [rTL, rTR, rBR, rBL].forEach((v, i) => animate(v, G.r[i], i === 2 ? spring(700, 40) : spring(300, i === 0 ? 16 : 12)));
    }
  }, [reduce, edge, w, h, rTL, rTR, rBR, rBL, mw, mh]);
  const settleRef = useRef(settle); settleRef.current = settle;

  const hold = () => window.clearTimeout(timer.current);
  const hideIn = (ms: number) => { hold(); timer.current = window.setTimeout(() => settleRef.current(false), ms); };
  const reveal = (autoHide?: number) => { hold(); if (!isOpen.current) settleRef.current(true); if (autoHide) hideIn(autoHide); };

  useEffect(() => { reveal(2000); return hold; }, [resetKey]);          // new file → show 2s, then throw into the wall
  useEffect(() => { settleRef.current(isOpen.current); }, [side]);       // moved to another wall → re-shape

  useEffect(() => {   // magnetism: lean toward the cursor
    if (reduce) return;
    const move = (e: PointerEvent) => {
      if (isOpen.current || panning.current || e.pointerType !== 'mouse') return;
      const ed = geo.current === GEO.edge;
      const dx = window.innerWidth - e.clientX;
      const dy = ed ? Math.abs(e.clientY - window.innerHeight / 2) : window.innerHeight - e.clientY;
      const d = Math.hypot(dx, dy) || 1, R = 240;
      if (d >= R) { mw.set(0); mh.set(0); return; }
      const pull = Math.pow(1 - d / R, 2) * 46;
      mw.set((pull * dx) / d); mh.set(((ed ? 0.7 : 1) * pull * dy) / d);
    };
    window.addEventListener('pointermove', move);
    return () => window.removeEventListener('pointermove', move);
  }, [reduce, mw, mh]);

  const stretchY = (oy: number) => (edge ? rubber(Math.abs(oy)) * 0.5 : rubber(-oy));
  const press = reduce ? undefined : { scaleX: 0.93, scaleY: 0.86 };
  const hoverFx = reduce ? undefined : { scale: 1.045 };
  const rowStyle: React.CSSProperties = edge
    ? { right: 0, top: '50%', marginTop: -57, width: 52, height: 114, flexDirection: 'column', transformOrigin: '100% 50%' }
    : { right: 0, bottom: 0, width: 114, height: 52, flexDirection: 'row', transformOrigin: '100% 100%' };

  return (
    <motion.div className="pv-dock sq-orb-slot" role="toolbar" aria-label="Preview controls" data-edge={edge || undefined}
      style={{ top: edge ? '50%' : 'auto', y, width, height, borderRadius: radius }}
      onPanStart={() => { panning.current = true; hold(); }}
      onPan={(_, i) => { if (!isOpen.current) { mw.set(rubber(-i.offset.x)); mh.set(stretchY(i.offset.y)); } }}
      onPanEnd={(_, i) => {
        window.setTimeout(() => { panning.current = false; }, 0);
        if (isOpen.current) return;
        const pulled = Math.hypot(rubber(-i.offset.x), stretchY(i.offset.y));
        if (pulled > 40 || i.velocity.x < -300) reveal(3000);
        else { mw.set(0); mh.set(0); }                                   // let go early: gel snaps back and wobbles
      }}
      onClick={() => { if (!panning.current && !isOpen.current) reveal(3000); }}
      onPointerEnter={(e) => { if (e.pointerType === 'mouse') reveal(); }}
      onPointerLeave={(e) => { if (e.pointerType === 'mouse') hideIn(650); }}
      onFocusCapture={() => reveal()} onBlurCapture={() => hideIn(1200)}>
      <motion.span className="sq-face pv-blob" style={{ opacity: blobOpacity }} />
      <motion.div className="pv-dock-row" style={{ ...rowStyle, opacity: rowOpacity, scale: rowScale, pointerEvents: rowEvents }}>
        <button type="button" className="sq-hit" aria-label="Minimize" title="Minimize" onClick={onMinimize}>
          <motion.span className="sq-face sq-round" whileHover={hoverFx} whileTap={press} transition={reduce ? { duration: 0.01 } : faceSpring}>
            <MinimizeGlyph size={20} />
          </motion.span>
        </button>
        <button type="button" className="sq-hit" aria-label="Close" title="Close" onClick={onClose}>
          <motion.span className="sq-face sq-round" whileHover={hoverFx} whileTap={press} transition={reduce ? { duration: 0.01 } : faceSpring}>
            <Icons.X size={22} />
          </motion.span>
        </button>
      </motion.div>
    </motion.div>
  );
};

/** Users should never see a parser's vocabulary. Map the failures we know to
 *  something actionable, keep anything unexpected verbatim. */
function describePreviewError(err: any, file: any): string {
  const raw = String(err?.message || err || '').trim();
  const status = Number(err?.status ?? err?.statusCode ?? 0);
  if (/chunk index|parse chunk|invalid metadata|no downloadable chunks/i.test(raw)) {
    return `“${file?.name || 'This file'}” was uploaded before the current storage format, and its index is incomplete. Download still works if you uploaded it recently — otherwise re-upload the file.`;
  }
  if (/no encryption key|encryption key available/i.test(raw)) {
    return 'This file is encrypted with a key that is no longer available on this device. Unlock your vault, or sign in on the device that uploaded it.';
  }
  if (status === 404 || /not found|no such key|does not exist|object not found/i.test(raw)) {
    return `“${file?.name || 'This file'}” is no longer in storage. It may have been moved or deleted.`;
  }
  if (status === 401 || status === 403 || /unauthori[sz]ed|forbidden|permission/i.test(raw)) {
    return 'You do not have permission to open this file. Sign in again, or ask the owner to share it with you.';
  }
  if (status >= 500 || /gateway|timeout|timed out|service unavailable/i.test(raw)) {
    return 'The storage cluster did not answer in time. Nothing is lost — try again in a moment.';
  }
  if (/network|cors|failed to fetch|load failed/i.test(raw)) {
    return 'The storage cluster did not answer. Check your connection and try again.';
  }
  return raw || 'Unable to load preview';
}

const Loading: React.FC = () => (
  <div className="pv-loading"><Loader size="lg" /><span>Decrypting preview…</span></div>
);

export default EnhancedInstantPreviewModal;
