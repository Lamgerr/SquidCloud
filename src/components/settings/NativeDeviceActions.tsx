import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { supabase } from '@/integrations/supabase/client';
import { Button } from '@/components/ui/button';
import {
  AlertDialog, AlertDialogCancel, AlertDialogContent, AlertDialogDescription,
  AlertDialogFooter, AlertDialogHeader, AlertDialogTitle,
} from '@/components/ui/alert-dialog';
import { Input } from '@/components/ui/input';
import { ScrollArea } from '@/components/ui/scroll-area';
import {
  ArrowLeft, Check, CloudUpload, FolderOpen, HardDrive, Loader2,
  RefreshCw, Search, Send, Smartphone,
} from 'lucide-react';
import { cn } from '@/lib/utils';

export interface NativeDevice {
  id: string;
  device_name?: string;
  device_model?: string;
  platform?: string;
  os_version?: string;
  app_version?: string;
  is_banned?: boolean;
  status?: string;
}

interface CloudFile {
  id: string;
  name: string;
  type?: string;
  size?: number;
}

interface StorageRoot {
  id: string;
  label: string;
  count?: number;
}

interface StorageEntry {
  name: string;
  path: string;
  size: number;
  mime: string;
  modified?: string;
  folder?: string;
}

async function sha256Hex(input: string): Promise<string> {
  const data = new TextEncoder().encode(input);
  const digest = await crypto.subtle.digest('SHA-256', data);
  return Array.from(new Uint8Array(digest)).map((b) => b.toString(16).padStart(2, '0')).join('');
}

function formatBytes(bytes?: number): string {
  if (!bytes || bytes < 1) return '0 B';
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  const i = Math.min(units.length - 1, Math.floor(Math.log(bytes) / Math.log(1024)));
  return `${(bytes / 1024 ** i).toFixed(i === 0 ? 0 : 1)} ${units[i]}`;
}

function sleep(ms: number) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

async function waitForCommand(commandId: string): Promise<Record<string, unknown>> {
  for (let i = 0; i < 160; i++) {
    const { data, error } = await supabase
      .from('device_commands')
      .select('status, result, error')
      .eq('id', commandId)
      .single();
    if (error) throw error;
    if (data?.status === 'done') return (data.result || {}) as Record<string, unknown>;
    if (data?.status === 'failed' || data?.status === 'cancelled' || data?.status === 'expired') {
      throw new Error(data.error || 'The phone could not complete this request.');
    }
    await sleep(1500);
  }
  throw new Error('The phone did not answer in time. Keep the app open and try again.');
}

async function queueCommand(
  device: NativeDevice,
  kind: string,
  payload: Record<string, unknown>,
): Promise<Record<string, unknown>> {
  const { data: auth } = await supabase.auth.getUser();
  const userId = auth.user?.id;
  if (!userId) throw new Error('Sign in again to use this device.');
  const { data, error } = await supabase
    .from('device_commands')
    .insert({ user_id: userId, device_id: device.id, kind, payload })
    .select('id')
    .single();
  if (error) throw error;
  return waitForCommand(data.id);
}

/* ── Send a cloud file to the phone ─────────────────────────────── */

export function SendToDeviceDialog({
  device, open, onOpenChange,
}: { device: NativeDevice | null; open: boolean; onOpenChange: (open: boolean) => void }) {
  const [files, setFiles] = useState<CloudFile[]>([]);
  const [query, setQuery] = useState('');
  const [loading, setLoading] = useState(false);
  const [sending, setSending] = useState<string | null>(null);
  const [notice, setNotice] = useState<{ tone: 'ok' | 'bad'; text: string } | null>(null);

  useEffect(() => {
    if (!open) return;
    let cancelled = false;
    (async () => {
      setLoading(true);
      setNotice(null);
      const { data } = await supabase
        .from('files')
        .select('id, name, type, size')
        .is('deleted_at', null)
        .order('created_at', { ascending: false })
        .limit(300);
      if (!cancelled) {
        setFiles((data || []) as CloudFile[]);
        setLoading(false);
      }
    })();
    return () => { cancelled = true; };
  }, [open]);

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    return q ? files.filter((f) => f.name.toLowerCase().includes(q)) : files;
  }, [files, query]);

  const send = async (file: CloudFile) => {
    if (!device) return;
    setSending(file.id);
    setNotice(null);
    try {
      await queueCommand(device, 'download_file', {
        fileId: file.id,
        name: file.name,
        mime: file.type || 'application/octet-stream',
        size: file.size || 0,
      });
      setNotice({ tone: 'ok', text: `Saved ${file.name} to the phone's Downloads.` });
    } catch (e) {
      setNotice({ tone: 'bad', text: e instanceof Error ? e.message : 'Could not send the file.' });
    } finally {
      setSending(null);
    }
  };

  return (
    <AlertDialog open={open} onOpenChange={onOpenChange}>
      <AlertDialogContent className="!max-w-2xl">
        <AlertDialogHeader>
          <AlertDialogTitle className="flex items-center gap-2">
            <Send className="h-4 w-4" />
            Send a file to {device?.device_name || device?.device_model || 'your phone'}
          </AlertDialogTitle>
          <AlertDialogDescription>
            The phone downloads it with your existing session and writes it to Downloads. Nothing is re-encrypted or copied to another account.
          </AlertDialogDescription>
        </AlertDialogHeader>
        <div className="relative">
          <Search className="absolute left-3 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-muted-foreground" />
          <Input
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Search your files"
            className="pl-9"
          />
        </div>
        <ScrollArea className="h-[340px] pr-2">
          {loading ? (
            <div className="flex h-40 items-center justify-center"><Loader2 className="h-5 w-5 animate-spin" /></div>
          ) : filtered.length === 0 ? (
            <p className="py-12 text-center text-sm text-muted-foreground">No files match.</p>
          ) : (
            <div className="space-y-1">
              {filtered.map((file) => (
                <div key={file.id} className="flex items-center gap-3 rounded-lg px-2 py-2 hover:bg-muted/50">
                  <div className="min-w-0 flex-1">
                    <p className="truncate text-sm">{file.name}</p>
                    <p className="font-mono text-[10px] text-muted-foreground">{formatBytes(file.size)} · {file.type || 'file'}</p>
                  </div>
                  <Button
                    size="sm"
                    variant="outline"
                    className="h-7 shrink-0 gap-1.5 px-2 text-[11px]"
                    disabled={!!sending}
                    onClick={() => send(file)}
                  >
                    {sending === file.id ? <Loader2 className="h-3 w-3 animate-spin" /> : <Send className="h-3 w-3" />}
                    Send
                  </Button>
                </div>
              ))}
            </div>
          )}
        </ScrollArea>
        {notice && (
          <p className={cn('text-xs', notice.tone === 'ok' ? 'text-green-600' : 'text-destructive')}>{notice.text}</p>
        )}
        <AlertDialogFooter>
          <AlertDialogCancel>Close</AlertDialogCancel>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  );
}

/* ── Browse the phone's media through a code-approved bridge ────── */

export function StorageBridgeDialog({
  device, open, onOpenChange,
}: { device: NativeDevice | null; open: boolean; onOpenChange: (open: boolean) => void }) {
  const [bridge, setBridge] = useState<{ id: string; code: string; status: string } | null>(null);
  const [roots, setRoots] = useState<StorageRoot[] | null>(null);
  const [rootId, setRootId] = useState<string | null>(null);
  const [entries, setEntries] = useState<StorageEntry[]>([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [pulling, setPulling] = useState<string | null>(null);
  const bridgeRef = useRef(bridge);
  bridgeRef.current = bridge;

  const loadRoots = useCallback(async (bridgeId: string) => {
    setBusy(true);
    setError(null);
    try {
      const result = await queueCommand(device!, 'list_storage', { bridgeId, op: 'roots' });
      setRoots((result.roots || []) as StorageRoot[]);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not read the phone.');
    } finally {
      setBusy(false);
    }
  }, [device]);

  const openBridge = useCallback(async () => {
    if (!device) return;
    setBusy(true);
    setError(null);
    setNotice(null);
    setRoots(null);
    setEntries([]);
    setRootId(null);
    try {
      const { data: auth } = await supabase.auth.getUser();
      const userId = auth.user?.id;
      if (!userId) throw new Error('Sign in again.');
      const code = String(Math.floor(100000 + Math.random() * 900000));
      const salt = crypto.randomUUID().replace(/-/g, '');
      const hash = await sha256Hex(code + salt);
      const { data, error: insertError } = await supabase
        .from('device_bridge_sessions')
        .insert({
          user_id: userId,
          device_id: device.id,
          code_hash: hash,
          code_salt: salt,
          status: 'pending',
        })
        .select('id')
        .single();
      if (insertError) throw insertError;
      setBridge({ id: data.id, code, status: 'pending' });
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not start the link.');
    } finally {
      setBusy(false);
    }
  }, [device]);

  useEffect(() => {
    if (!open) {
      setBridge(null);
      setRoots(null);
      setEntries([]);
      setRootId(null);
      setError(null);
      setNotice(null);
      return;
    }
    if (!bridge) openBridge();
  }, [open, bridge, openBridge]);

  useEffect(() => {
    if (!bridge || bridge.status === 'approved' || !open) return;
    let cancelled = false;
    const tick = async () => {
      const { data } = await supabase
        .from('device_bridge_sessions')
        .select('status')
        .eq('id', bridge.id)
        .single();
      if (cancelled || !data) return;
      if (data.status === 'approved') {
        setBridge((prev) => (prev ? { ...prev, status: 'approved' } : prev));
        loadRoots(bridge.id);
      } else if (data.status === 'expired' || data.status === 'denied') {
        setBridge((prev) => (prev ? { ...prev, status: data.status } : prev));
        setError(data.status === 'denied' ? 'The phone denied this link.' : 'The code expired. Start again.');
      }
    };
    tick();
    const interval = window.setInterval(tick, 2000);
    return () => { cancelled = true; window.clearInterval(interval); };
  }, [bridge, open, loadRoots]);

  const openRoot = async (root: StorageRoot) => {
    const current = bridgeRef.current;
    if (!current) return;
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const result = await queueCommand(device!, 'list_storage', {
        bridgeId: current.id, op: 'list', rootId: root.id,
      });
      setEntries((result.entries || []) as StorageEntry[]);
      setRootId(root.id);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not list that folder.');
    } finally {
      setBusy(false);
    }
  };

  const pull = async (entry: StorageEntry) => {
    const current = bridgeRef.current;
    if (!current) return;
    setPulling(entry.path);
    setError(null);
    setNotice(null);
    try {
      const result = await queueCommand(device!, 'fetch_storage_file', {
        bridgeId: current.id,
        path: entry.path,
        name: entry.name,
        mime: entry.mime,
        folder: entry.folder || undefined,
      });
      setNotice(`Pulled ${String(result.name || entry.name)} into your cloud files.`);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not pull that file.');
    } finally {
      setPulling(null);
    }
  };

  const pending = bridge?.status === 'pending';
  const rootLabel = roots?.find((r) => r.id === rootId)?.label;

  return (
    <AlertDialog open={open} onOpenChange={onOpenChange}>
      <AlertDialogContent className="!max-w-2xl">
        <AlertDialogHeader>
          <AlertDialogTitle className="flex items-center gap-2">
            <HardDrive className="h-4 w-4" />
            Browse {device?.device_name || device?.device_model || 'device'} storage
          </AlertDialogTitle>
          <AlertDialogDescription>
            Media stays on the phone until you pull a file. Every command is approved on the device with the code below.
          </AlertDialogDescription>
        </AlertDialogHeader>

        {pending && (
          <div className="rounded-xl border border-border/50 bg-muted/30 px-5 py-6 text-center">
            <p className="text-[10px] uppercase tracking-[0.18em] text-muted-foreground">Code on your phone</p>
            <p className="mt-2 font-mono text-4xl font-semibold tracking-[0.28em]">{bridge?.code}</p>
            <p className="mt-3 text-xs text-muted-foreground">
              The SquidCloud app opened an approval sheet. Enter this code there to allow browsing for this session.
            </p>
            <div className="mt-4 flex items-center justify-center gap-2 text-xs text-muted-foreground">
              <Loader2 className="h-3.5 w-3.5 animate-spin" /> Waiting for the phone…
            </div>
          </div>
        )}

        {bridge?.status === 'approved' && (
          <>
            <div className="flex items-center gap-2">
              {rootId ? (
                <Button
                  variant="ghost"
                  size="sm"
                  className="h-7 gap-1.5 px-2 text-xs"
                  onClick={() => { setRootId(null); setEntries([]); setNotice(null); }}
                >
                  <ArrowLeft className="h-3 w-3" /> Roots
                </Button>
              ) : (
                <span className="text-xs font-medium">Choose a media root</span>
              )}
              {rootId && <span className="text-xs text-muted-foreground">{rootLabel}</span>}
              <Button
                variant="ghost"
                size="sm"
                className="ml-auto h-7 gap-1.5 px-2 text-xs"
                disabled={busy}
                onClick={() => {
                  if (rootId && roots) openRoot(roots.find((r) => r.id === rootId)!);
                  else if (bridge) loadRoots(bridge.id);
                }}
              >
                <RefreshCw className={cn('h-3 w-3', busy && 'animate-spin')} /> Refresh
              </Button>
            </div>

            {!rootId ? (
              <div className="grid gap-2 sm:grid-cols-2">
                {(roots || []).map((root) => (
                  <button
                    key={root.id}
                    type="button"
                    onClick={() => openRoot(root)}
                    className="flex items-center gap-3 rounded-xl border border-border/50 bg-muted/20 px-4 py-3 text-left transition-colors hover:bg-muted/50"
                  >
                    <FolderOpen className="h-5 w-5 text-muted-foreground" />
                    <div className="min-w-0 flex-1">
                      <p className="text-sm font-medium">{root.label}</p>
                      <p className="font-mono text-[10px] text-muted-foreground">{root.count ? `${root.count} items` : 'MediaStore'}</p>
                    </div>
                    <Smartphone className="h-3.5 w-3.5 text-muted-foreground" />
                  </button>
                ))}
                {roots && roots.length === 0 && (
                  <p className="col-span-full py-8 text-center text-sm text-muted-foreground">
                    The phone reported no readable media roots.
                  </p>
                )}
              </div>
            ) : (
              <ScrollArea className="h-[330px] pr-2">
                {entries.length === 0 && !busy ? (
                  <p className="py-12 text-center text-sm text-muted-foreground">This root is empty.</p>
                ) : (
                  <div className="space-y-1">
                    {entries.map((entry) => (
                      <div key={entry.path} className="flex items-center gap-3 rounded-lg px-2 py-2 hover:bg-muted/50">
                        <div className="min-w-0 flex-1">
                          <p className="truncate text-sm">{entry.name}</p>
                          <p className="truncate font-mono text-[10px] text-muted-foreground">
                            {formatBytes(entry.size)} · {entry.mime}{entry.folder ? ` · ${entry.folder}` : ''}
                          </p>
                        </div>
                        <Button
                          size="sm"
                          variant="outline"
                          className="h-7 shrink-0 gap-1.5 px-2 text-[11px]"
                          disabled={!!pulling}
                          onClick={() => pull(entry)}
                        >
                          {pulling === entry.path
                            ? <Loader2 className="h-3 w-3 animate-spin" />
                            : <CloudUpload className="h-3 w-3" />}
                          Pull
                        </Button>
                      </div>
                    ))}
                  </div>
                )}
              </ScrollArea>
            )}
          </>
        )}

        {bridge?.status === 'denied' && (
          <div className="rounded-xl border border-red-500/30 bg-red-500/5 px-4 py-5 text-sm text-red-600">
            The phone denied this link. Start again if that was a mistake.
          </div>
        )}

        {error && <p className="text-xs text-destructive">{error}</p>}
        {notice && (
          <p className="flex items-center gap-1.5 text-xs text-green-600"><Check className="h-3 w-3" />{notice}</p>
        )}

        <AlertDialogFooter className="gap-2">
          {bridge?.status !== 'approved' && (
            <Button variant="outline" size="sm" disabled={busy} onClick={openBridge}>
              New code
            </Button>
          )}
          <AlertDialogCancel>Close</AlertDialogCancel>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  );
}
