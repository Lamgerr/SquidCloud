/**
 * SquidEmbed Modal
 * Preview on the left, settings/code on the right. Surfaces are painted by the
 * scoped sheet below: the dashboard shell flattens `bg-card`/`bg-muted`.
 */

import React, { useState, useEffect, useCallback } from 'react';
import { supabase } from '@/integrations/supabase/client';
import { useToast } from '@/hooks/use-toast';
import { useIsMobile } from '@/hooks/use-mobile';
import { cn } from '@/lib/utils';
import { buildPublicUrl } from '@/lib/appLinks';
import {
  X, Copy, Check, Eye, Code, SlidersHorizontal, Monitor,
  Palette, ExternalLink, FileText, Folder,
} from '@/lib/icon-map';
import { Dialog, DialogContent } from '@/components/ui/dialog';
import { BottomSheet, BottomSheetContent } from '@/components/ui/bottom-sheet';

interface EmbedModalProps {
  open: boolean;
  onClose: () => void;
  entityId: string;
  entityType: 'file' | 'folder';
  entityName: string;
}

interface EmbedConfig {
  theme: 'dark' | 'light' | 'auto';
  width: string;
  height: string;
  layout: 'grid' | 'list' | 'gallery';
  showBranding: boolean;
  borderRadius: number;
}

const DEFAULT_CONFIG: EmbedConfig = {
  theme: 'dark',
  width: '100%',
  height: '400',
  layout: 'grid',
  showBranding: true,
  borderRadius: 12,
};

const EM_CSS = `
.em { display:flex; flex-direction:column; height:100%; min-height:0;
  background:#111312; color:#F5F5F7;
  font:13px/1.5 -apple-system, BlinkMacSystemFont, Inter, sans-serif; }
.em * { box-sizing:border-box; }
.em-head { display:flex; align-items:center; gap:11px; padding:13px 14px 12px 16px; flex:none;
  border-bottom:1px solid rgba(255,255,255,.07); }
.em-mark { display:flex; align-items:center; justify-content:center; width:32px; height:32px; flex:none;
  border-radius:9px; background:rgba(255,255,255,.07); box-shadow:inset 0 0 0 1px rgba(255,255,255,.05);
  color:rgba(255,255,255,.82); }
.em-head-t { min-width:0; flex:1 1 auto; }
.em-head-t h3 { margin:0; font-size:13.5px; font-weight:600; letter-spacing:-.01em; }
.em-head-t p { margin:1px 0 0; font-size:11px; color:rgba(255,255,255,.42);
  overflow:hidden; text-overflow:ellipsis; white-space:nowrap; }
.em-x { display:inline-flex; align-items:center; justify-content:center; width:28px; height:28px;
  flex:none; border:0; border-radius:8px; background:transparent; cursor:pointer;
  color:rgba(255,255,255,.5); transition:background-color .18s, color .18s; }
.em-x:hover { background:rgba(255,255,255,.08); color:#fff; }
.em-x:focus-visible { outline:1px solid rgba(255,255,255,.35); outline-offset:2px; }

.em-body { display:grid; grid-template-columns:minmax(0,1fr) 320px; flex:1 1 auto; min-height:0; }
.em-stage { display:flex; flex-direction:column; min-width:0; min-height:0;
  background:rgba(255,255,255,.014); border-right:1px solid rgba(255,255,255,.07); }
.em-stage-bar { display:flex; align-items:center; gap:8px; padding:10px 14px; flex:none;
  border-bottom:1px solid rgba(255,255,255,.06); font-size:10.5px; font-weight:600;
  letter-spacing:.14em; text-transform:uppercase; color:rgba(255,255,255,.4); }
.em-stage-bar a { margin-left:auto; display:inline-flex; align-items:center; gap:4px;
  text-transform:none; letter-spacing:0; font-size:11px; color:rgba(255,255,255,.55); text-decoration:none; }
.em-stage-bar a:hover { color:#fff; }
.em-canvas { flex:1 1 auto; min-height:0; display:flex; align-items:center; justify-content:center;
  padding:18px; overflow:auto; }
.em-frame { width:100%; max-width:100%; overflow:hidden;
  box-shadow:0 24px 60px -30px rgba(0,0,0,.9), inset 0 0 0 1px rgba(255,255,255,.08); }
.em-frame iframe { width:100%; height:100%; border:0; display:block; }
.em-wait { display:flex; flex-direction:column; align-items:center; gap:8px;
  color:rgba(255,255,255,.35); font-size:12px; }
.em-spin { width:16px; height:16px; border-radius:99px; border:1.5px solid rgba(255,255,255,.2);
  border-top-color:rgba(255,255,255,.75); animation:em-spin .8s linear infinite; }
@keyframes em-spin { to { transform:rotate(360deg); } }

.em-side { display:flex; flex-direction:column; min-height:0; }
.em-tabs { display:flex; gap:2px; padding:8px; flex:none; border-bottom:1px solid rgba(255,255,255,.06); }
.em-tab { flex:1 1 0; display:inline-flex; align-items:center; justify-content:center; gap:6px;
  height:28px; border:0; border-radius:8px; background:transparent; cursor:pointer;
  font:600 11.5px/1 inherit; color:rgba(255,255,255,.48);
  transition:background-color .18s, color .18s; }
.em-tab:hover { color:rgba(255,255,255,.8); background:rgba(255,255,255,.05); }
.em-tab[data-on="true"] { background:rgba(255,255,255,.11); color:#fff; }
.em-pane { flex:1 1 auto; min-height:0; overflow-y:auto; padding:14px; }
.em-group + .em-group { margin-top:16px; }
.em-label { display:flex; align-items:center; justify-content:space-between; gap:8px;
  font-size:10.5px; font-weight:600; letter-spacing:.08em; text-transform:uppercase;
  color:rgba(255,255,255,.38); margin-bottom:7px; }
.em-label b { font-weight:600; letter-spacing:0; text-transform:none;
  font-size:11px; color:rgba(255,255,255,.66); font-variant-numeric:tabular-nums; }
.em-seg { display:flex; gap:3px; padding:3px; border-radius:10px;
  border:1px solid rgba(255,255,255,.08); background:rgba(255,255,255,.028); }
.em-seg button { flex:1 1 0; height:26px; border:0; border-radius:7px; background:transparent;
  cursor:pointer; font:500 11.5px/1 inherit; color:rgba(255,255,255,.55); text-transform:capitalize;
  transition:background-color .18s, color .18s; }
.em-seg button:hover { color:#fff; background:rgba(255,255,255,.06); }
.em-seg button[data-on="true"] { background:rgba(255,255,255,.13); color:#fff; }
.em-inputs { display:grid; grid-template-columns:1fr 1fr; gap:8px; }
.em-input { width:100%; height:30px; padding:0 9px; border-radius:8px;
  border:1px solid rgba(255,255,255,.09); background:rgba(255,255,255,.04);
  color:#F5F5F7; font:12px/1 inherit; outline:none; transition:border-color .18s, background-color .18s; }
.em-input:hover { background:rgba(255,255,255,.055); }
.em-input:focus { border-color:rgba(255,255,255,.22); background:rgba(255,255,255,.06); }
.em-range { width:100%; margin:2px 0 0; accent-color:#8fa7ff; }
.em-switch { display:flex; align-items:center; justify-content:space-between; gap:10px; }
.em-toggle { position:relative; width:38px; height:20px; flex:none; border:0; border-radius:99px;
  cursor:pointer; background:rgba(255,255,255,.14); transition:background-color .2s; }
.em-toggle[data-on="true"] { background:#5f79ff; }
.em-toggle span { position:absolute; top:2px; left:2px; width:16px; height:16px; border-radius:99px;
  background:#fff; transition:transform .2s; }
.em-toggle[data-on="true"] span { transform:translateX(18px); }
.em-code { border-radius:9px; border:1px solid rgba(255,255,255,.08); background:rgba(0,0,0,.35);
  padding:9px 10px; margin:0; font:11px/1.55 ui-monospace, SFMono-Regular, Menlo, monospace;
  color:rgba(255,255,255,.72); white-space:pre-wrap; overflow-wrap:anywhere; }
.em-code-head { display:flex; align-items:center; justify-content:space-between; gap:8px; margin-bottom:6px; }
.em-copy { display:inline-flex; align-items:center; gap:4px; height:22px; padding:0 8px;
  border:1px solid rgba(255,255,255,.1); border-radius:6px; background:rgba(255,255,255,.05);
  cursor:pointer; font:600 10.5px/1 inherit; color:rgba(255,255,255,.62);
  transition:background-color .18s, color .18s, border-color .18s; }
.em-copy:hover { background:rgba(255,255,255,.1); color:#fff; border-color:rgba(255,255,255,.18); }
.em-copy[data-done="true"] { color:#9be3b0; border-color:rgba(155,227,176,.3); }
.em-all { width:100%; margin-top:14px; height:32px; border:1px solid rgba(255,255,255,.14);
  border-radius:9px; background:rgba(255,255,255,.1); color:#fff; cursor:pointer;
  display:inline-flex; align-items:center; justify-content:center; gap:6px;
  font:600 11.5px/1 inherit; transition:background-color .18s; }
.em-all:hover { background:rgba(255,255,255,.17); }
@media (max-width: 860px) {
  .em-body { grid-template-columns:minmax(0,1fr); }
  .em-stage { border-right:0; border-bottom:1px solid rgba(255,255,255,.07); min-height:220px; }
  .em-side { min-height:280px; }
}
@media (prefers-reduced-motion: reduce) { .em-spin { animation:none; } }
`;

export function SquidEmbedModal({ open, onClose, entityId, entityType, entityName }: EmbedModalProps) {
  const [embedToken, setEmbedToken] = useState<string | null>(null);
  const [config, setConfig] = useState<EmbedConfig>(DEFAULT_CONFIG);
  const [loading, setLoading] = useState(false);
  const [copied, setCopied] = useState<string | null>(null);
  const [panel, setPanel] = useState<'settings' | 'code'>('code');
  const { toast } = useToast();
  const isMobile = useIsMobile();

  const fetchOrCreateToken = useCallback(async () => {
    if (!open || !entityId) return;
    setLoading(true);
    try {
      const { data, error } = await supabase.rpc('get_or_create_embed_token' as any, {
        p_entity_id: entityId,
        p_entity_type: entityType,
      });
      if (error) throw error;
      setEmbedToken(data?.id || null);
      if (data?.embed_config) {
        setConfig({ ...DEFAULT_CONFIG, ...data.embed_config });
      }
    } catch (e: any) {
      console.error('Failed to get embed token:', e);
    } finally {
      setLoading(false);
    }
  }, [open, entityId, entityType]);

  useEffect(() => { fetchOrCreateToken(); }, [fetchOrCreateToken]);

  const updateConfig = async (updates: Partial<EmbedConfig>) => {
    const newConfig = { ...config, ...updates };
    setConfig(newConfig);
    if (embedToken) {
      await supabase.rpc('update_embed_config' as any, {
        p_token_id: embedToken,
        p_config: newConfig,
      });
    }
  };

  const embedUrl = embedToken ? buildPublicUrl(`/embed/${embedToken}`) : '';

  const embedCode = entityType === 'folder'
    ? `<iframe\n  src="${embedUrl}?theme=${config.theme}&layout=${config.layout}"\n  width="${config.width}"\n  height="${config.height}"\n  frameborder="0"\n  style="border-radius: ${config.borderRadius}px; overflow: hidden;"\n  allow="fullscreen"\n></iframe>`
    : `<iframe\n  src="${embedUrl}?theme=${config.theme}"\n  width="${config.width}"\n  height="${config.height}"\n  frameborder="0"\n  style="border-radius: ${config.borderRadius}px; overflow: hidden;"\n  allow="fullscreen"\n></iframe>`;

  const runtimeScript = `<script src="${window.location.origin}/embed.js"></script>\n<squidcloud-embed\n  token="${embedToken || 'YOUR_TOKEN'}"\n  theme="${config.theme}"\n  width="${config.width}"\n  height="${config.height}"\n></squidcloud-embed>`;

  const copyToClipboard = (text: string, label: string) => {
    navigator.clipboard.writeText(text);
    setCopied(label);
    toast({ title: 'Copied', description: `${label} copied to clipboard` });
    setTimeout(() => setCopied(null), 2000);
  };

  const EntityIcon = entityType === 'file' ? FileText : Folder;
  const previewHeight = Math.min(Math.max(parseInt(config.height, 10) || 400, 160), 520);

  const preview = (
    <div className="em-stage">
      <div className="em-stage-bar">
        <Eye size={12} /> Live preview
        {embedUrl && (
          <a href={embedUrl} target="_blank" rel="noreferrer noopener">
            Open <ExternalLink size={11} />
          </a>
        )}
      </div>
      <div className="em-canvas">
        {embedUrl ? (
          <div
            className="em-frame"
            style={{
              height: previewHeight,
              borderRadius: config.borderRadius,
              background: config.theme === 'light' ? '#fff' : '#0d1117',
            }}
          >
            <iframe
              src={`${embedUrl}?theme=${config.theme}&layout=${config.layout}`}
              title="Embed preview"
              sandbox="allow-scripts allow-same-origin"
            />
          </div>
        ) : (
          <div className="em-wait">
            {loading ? <span className="em-spin" /> : <Monitor size={22} />}
            <span>{loading ? 'Building embed…' : 'No embed token yet'}</span>
          </div>
        )}
      </div>
    </div>
  );

  const settings = (
    <div className="em-pane">
      <div className="em-group">
        <div className="em-label">Theme</div>
        <div className="em-seg">
          {(['dark', 'light', 'auto'] as const).map((theme) => (
            <button key={theme} type="button" data-on={config.theme === theme} onClick={() => updateConfig({ theme })}>
              {theme}
            </button>
          ))}
        </div>
      </div>

      <div className="em-group">
        <div className="em-label">Size</div>
        <div className="em-inputs">
          <label>
            <span className="em-label" style={{ marginBottom: 4 }}>Width</span>
            <input
              className="em-input"
              value={config.width}
              onChange={(e) => updateConfig({ width: e.target.value })}
              aria-label="Embed width"
            />
          </label>
          <label>
            <span className="em-label" style={{ marginBottom: 4 }}>Height</span>
            <input
              className="em-input"
              value={config.height}
              onChange={(e) => updateConfig({ height: e.target.value })}
              aria-label="Embed height"
            />
          </label>
        </div>
      </div>

      {entityType === 'folder' && (
        <div className="em-group">
          <div className="em-label">Layout</div>
          <div className="em-seg">
            {(['grid', 'list', 'gallery'] as const).map((layout) => (
              <button key={layout} type="button" data-on={config.layout === layout} onClick={() => updateConfig({ layout })}>
                {layout}
              </button>
            ))}
          </div>
        </div>
      )}

      <div className="em-group">
        <div className="em-label">Corner radius <b>{config.borderRadius}px</b></div>
        <input
          type="range"
          className="em-range"
          min={0}
          max={24}
          value={config.borderRadius}
          onChange={(e) => updateConfig({ borderRadius: parseInt(e.target.value, 10) })}
          aria-label="Corner radius"
        />
      </div>

      <div className="em-group em-switch">
        <div className="em-label" style={{ margin: 0 }}><Palette size={11} /> Show branding</div>
        <button
          type="button"
          className="em-toggle"
          data-on={config.showBranding}
          onClick={() => updateConfig({ showBranding: !config.showBranding })}
          aria-pressed={config.showBranding}
          aria-label="Show branding"
        >
          <span />
        </button>
      </div>
    </div>
  );

  const code = (
    <div className="em-pane">
      <div className="em-code-head">
        <span className="em-label" style={{ margin: 0 }}>Iframe</span>
        <button type="button" className="em-copy" data-done={copied === 'Iframe'} onClick={() => copyToClipboard(embedCode, 'Iframe')}>
          {copied === 'Iframe' ? <Check size={11} /> : <Copy size={11} />}
          {copied === 'Iframe' ? 'Copied' : 'Copy'}
        </button>
      </div>
      <pre className="em-code">{embedCode}</pre>

      <div className="em-code-head" style={{ marginTop: 14 }}>
        <span className="em-label" style={{ margin: 0 }}>Web component</span>
        <button type="button" className="em-copy" data-done={copied === 'Web Component'} onClick={() => copyToClipboard(runtimeScript, 'Web Component')}>
          {copied === 'Web Component' ? <Check size={11} /> : <Copy size={11} />}
          {copied === 'Web Component' ? 'Copied' : 'Copy'}
        </button>
      </div>
      <pre className="em-code">{runtimeScript}</pre>

      <button
        type="button"
        className="em-all"
        onClick={() => copyToClipboard(`${runtimeScript}\n\n<!-- Or use iframe: -->\n${embedCode}`, 'All Code')}
      >
        {copied === 'All Code' ? <Check size={12} /> : <Copy size={12} />}
        {copied === 'All Code' ? 'Copied' : 'Copy both'}
      </button>
    </div>
  );

  const content = (
    <div className="em">
      <style>{EM_CSS}</style>
      <div className="em-head">
        <span className="em-mark"><EntityIcon size={15} /></span>
        <div className="em-head-t">
          <h3>Embed</h3>
          <p>{entityName}</p>
        </div>
        <button type="button" className="em-x" onClick={onClose} aria-label="Close embed dialog">
          <X size={15} />
        </button>
      </div>

      {isMobile ? (
        <>
          <div className="em-tabs">
            <button type="button" className="em-tab" data-on={panel === 'settings'} onClick={() => setPanel('settings')}>
              <SlidersHorizontal size={12} /> Settings
            </button>
            <button type="button" className="em-tab" data-on={panel === 'code'} onClick={() => setPanel('code')}>
              <Code size={12} /> Code
            </button>
          </div>
          <div className="em-body" style={{ gridTemplateColumns: 'minmax(0,1fr)' }}>
            {preview}
            <div className="em-side">{panel === 'settings' ? settings : code}</div>
          </div>
        </>
      ) : (
        <div className="em-body">
          {preview}
          <div className="em-side">
            <div className="em-tabs">
              <button type="button" className="em-tab" data-on={panel === 'settings'} onClick={() => setPanel('settings')}>
                <SlidersHorizontal size={12} /> Settings
              </button>
              <button type="button" className="em-tab" data-on={panel === 'code'} onClick={() => setPanel('code')}>
                <Code size={12} /> Code
              </button>
            </div>
            {panel === 'settings' ? settings : code}
          </div>
        </div>
      )}
    </div>
  );

  if (isMobile) {
    return (
      <BottomSheet open={open} onOpenChange={onClose}>
        <BottomSheetContent hideClose className="max-w-full h-[90vh] p-0 gap-0 rounded-t-[24px] rounded-b-none overflow-hidden bg-[#111312]">
          {content}
        </BottomSheetContent>
      </BottomSheet>
    );
  }

  return (
    <Dialog open={open} onOpenChange={onClose}>
      <DialogContent className={cn('!p-0 !gap-0 overflow-hidden !rounded-2xl border-white/10',
        '!max-w-[min(96vw,1040px)] h-[min(78vh,760px)]')}>
        {content}
      </DialogContent>
    </Dialog>
  );
}
