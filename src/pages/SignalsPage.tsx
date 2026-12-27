import React, { useMemo, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '@/contexts/AuthContext';
import { useSignals, type SignalList } from '@/hooks/useSignals';
import { PageFrame } from '@/components/layout/PageFrame';
import type { GlassNavItem } from '@/components/layout/GlassNav';
import {
  AlertTriangle, Bell, Check, Download, Eye, Inbox, Link, Shield, Trash2, Upload,
} from '@/lib/icon-map';
import { cn } from '@/lib/utils';

type Tab = 'all' | 'unread' | 'urgent';

const SG_CSS = `
.sg-bar{display:flex;align-items:center;justify-content:space-between;gap:12px;
  margin:0 0 14px;padding:0 0 12px;border-bottom:1px solid var(--sa-line,#1f2221)}
.sg-bar-t{display:flex;align-items:baseline;gap:8px;min-width:0}
.sg-bar-n{font-size:12px;font-weight:600;color:var(--sa-text,#e8e7e1);letter-spacing:-.01em}
.sg-bar-s{font-size:11px;color:var(--sa-dim,#62655f)}
.sg-bar-a{display:flex;align-items:center;gap:4px;flex:none}
.sg-a{display:inline-flex;align-items:center;gap:5px;height:28px;padding:0 9px;
  border:0;border-radius:7px;background:transparent;color:var(--sa-mute,#8d8f89);
  font-size:11.5px;font-weight:500;cursor:pointer;
  transition:background-color .16s,color .16s}
.sg-a:hover{background:var(--sa-bg-2,#0e1110);color:var(--sa-text,#e8e7e1)}
.sg-a:focus-visible{outline:2px solid var(--sa-line,#3a3d3a);outline-offset:1px}
.sg-a svg{width:13px;height:13px}

.sg-group{margin:0 0 18px}
.sg-group-h{display:flex;align-items:center;gap:8px;margin:0 0 8px;
  font-size:10px;font-weight:600;letter-spacing:.09em;text-transform:uppercase;
  color:var(--sa-dim,#62655f)}
.sg-group-h:after{content:"";flex:1 1 auto;height:1px;background:var(--sa-line,#1f2221)}

.sg-row{position:relative;display:flex;align-items:flex-start;gap:11px;width:100%;
  padding:12px 12px 12px 14px;border:0;border-bottom:1px solid var(--sa-line,#1f2221);
  background:transparent;color:inherit;font:inherit;text-align:left;cursor:pointer;
  transition:background-color .16s}
.sg-row:first-of-type{border-top:1px solid var(--sa-line,#1f2221)}
.sg-row:hover{background:var(--sa-bg-2,#0e1110)}
.sg-row:focus-visible{outline:2px solid var(--sa-line,#3a3d3a);outline-offset:-2px}
.sg-ticon{display:inline-flex;align-items:center;justify-content:center;flex:none;
  width:28px;height:28px;margin-top:1px;border-radius:8px;
  background:var(--sa-bg-3,#141816);color:var(--sa-mute,#8d8f89);
  transition:color .16s}
.sg-ticon svg{width:14px;height:14px}
.sg-row[data-unread="true"] .sg-ticon{color:var(--sa-text,#e8e7e1);background:#1b201d}
.sg-row[data-sev="urgent"] .sg-ticon{color:#ff9c92;background:rgba(255,107,94,.12)}
.sg-row[data-sev="warning"] .sg-ticon{color:#e0b252;background:rgba(216,166,76,.10)}
.sg-main{min-width:0;flex:1 1 auto}
.sg-line{display:flex;align-items:baseline;gap:10px}
.sg-title{margin:0;flex:1 1 auto;min-width:0;font-size:12.5px;font-weight:500;
  letter-spacing:-.004em;color:var(--sa-mute,#8d8f89);
  overflow:hidden;white-space:nowrap;text-overflow:ellipsis}
.sg-row[data-unread="true"] .sg-title{color:var(--sa-text,#e8e7e1);font-weight:600}
.sg-time{flex:none;font-size:10.5px;color:var(--sa-dim,#62655f);font-variant-numeric:tabular-nums}
.sg-body{margin:3px 0 0;font-size:11px;line-height:1.5;color:var(--sa-mute,#8d8f89);
  display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden}
.sg-meta{display:flex;align-items:center;gap:6px;margin-top:7px;flex-wrap:wrap}
.sg-chip{padding:1px 6px;border-radius:4px;background:var(--sa-bg-3,#141816);
  font-size:9px;letter-spacing:.06em;text-transform:uppercase;color:var(--sa-dim,#62655f)}
.sg-chip-sev{color:#e0b252}
.sg-chip-urgent{color:#ff9c92;background:rgba(255,107,94,.12)}
.sg-clear{align-self:center;display:inline-flex;align-items:center;justify-content:center;
  flex:none;width:26px;height:26px;border:0;border-radius:7px;background:transparent;
  color:var(--sa-dim,#62655f);cursor:pointer;opacity:0;
  transition:opacity .16s,color .16s,background-color .16s}
.sg-row:hover .sg-clear,.sg-row:focus-within .sg-clear,.sg-clear:focus-visible{opacity:1}
.sg-clear svg{width:14px;height:14px}
.sg-clear:hover{background:rgba(255,107,94,.14);color:#ff9c92}
.sg-clear:focus-visible{outline:2px solid var(--sa-line,#3a3d3a);outline-offset:1px}

.sg-empty{display:flex;flex-direction:column;align-items:center;justify-content:center;
  gap:8px;padding:56px 24px;text-align:center}
.sg-empty>svg{width:26px;height:26px;color:var(--sa-dim,#62655f)}
.sg-empty b{font-size:12.5px;font-weight:500;color:var(--sa-text,#e8e7e1)}
.sg-empty span{max-width:320px;font-size:11px;line-height:1.5;color:var(--sa-mute,#8d8f89)}
@media(max-width:640px){.sg-bar{flex-wrap:wrap}.sg-clear{opacity:1}}
`;

const dayBucket = (iso: string): string => {
  const then = new Date(iso);
  const now = new Date();
  const startOfDay = (d: Date) => new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime();
  const days = Math.round((startOfDay(now) - startOfDay(then)) / 86_400_000);
  if (days <= 0) return 'Today';
  if (days === 1) return 'Yesterday';
  if (days < 7) return 'This week';
  return 'Earlier';
};

const iconFor = (type: string): React.ReactNode => {
  const t = type.toLowerCase();
  if (t.includes('download')) return <Download />;
  if (t.includes('view') || t.includes('preview') || t.includes('open')) return <Eye />;
  if (t.includes('share') || t.includes('link')) return <Link />;
  if (t.includes('upload') || t.includes('import')) return <Upload />;
  if (t.includes('password') || t.includes('security') || t.includes('2fa') || t.includes('key')) return <Shield />;
  return <Bell />;
};

export default function SignalsPage() {
  const { user } = useAuth();
  const { signals, unreadCount, timeAgo, markRead, markAllRead, clear, clearAll } = useSignals(user?.id);
  const navigate = useNavigate();
  const [tab, setTab] = useState<Tab>('all');

  const urgentCount = useMemo(() => signals.filter((s) => s.severity === 'urgent').length, [signals]);

  const filtered = useMemo(() => {
    if (tab === 'unread') return signals.filter((s) => !s.read_at);
    if (tab === 'urgent') return signals.filter((s) => s.severity === 'urgent');
    return signals;
  }, [signals, tab]);

  const groups = useMemo(() => {
    const out: { label: string; items: SignalList }[] = [];
    for (const s of filtered) {
      const label = dayBucket(s.created_at);
      const last = out[out.length - 1];
      if (last && last.label === label) last.items.push(s);
      else out.push({ label, items: [s] });
    }
    return out;
  }, [filtered]);

  const handleItemClick = (s: SignalList[number]) => {
    if (!s.read_at) void markRead(s.id);
    if (s.link) navigate(s.link);
  };

  const navItems: GlassNavItem[] = [
    { key: 'all', label: `All${signals.length ? ` ${signals.length}` : ''}`, icon: <Inbox />, active: tab === 'all', onClick: () => setTab('all') },
    { key: 'unread', label: `Unread${unreadCount ? ` ${unreadCount}` : ''}`, icon: <Bell />, active: tab === 'unread', onClick: () => setTab('unread') },
    { key: 'urgent', label: `Urgent${urgentCount ? ` ${urgentCount}` : ''}`, icon: <AlertTriangle />, active: tab === 'urgent', onClick: () => setTab('urgent') },
  ];

  return (
    <PageFrame
      title="Signals"
      subtitle={unreadCount > 0 ? `${unreadCount} unread of ${signals.length}` : 'You are all caught up'}
      items={navItems}
      layoutId="signals-tabs"
      actions={signals.length > 0 ? (
        <>
          {unreadCount > 0 && (
            <button type="button" className="sg-a" onClick={() => void markAllRead()}>
              <Check />
              Mark all read
            </button>
          )}
          <button type="button" className="sg-a" onClick={() => void clearAll()}>
            <Trash2 />
            Clear all
          </button>
        </>
      ) : undefined}
    >
      <style>{SG_CSS}</style>

      {filtered.length === 0 ? (
        <div className="sg-empty">
          <Inbox />
          <b>{tab === 'all' ? 'No signals yet' : 'Nothing here'}</b>
          <span>
            {tab === 'all'
              ? 'Share links, views and downloads from CloudBliss and SquidVeil land here as they happen.'
              : 'No signal matches this filter right now.'}
          </span>
        </div>
      ) : (
        <>
          <div className="sg-bar">
            <div className="sg-bar-t">
              <span className="sg-bar-n">{filtered.length} signal{filtered.length === 1 ? '' : 's'}</span>
              <span className="sg-bar-s">
                {tab === 'unread' ? 'not read yet' : tab === 'urgent' ? 'needs attention' : `${unreadCount} unread`}
              </span>
            </div>
            <div className="sg-bar-a" />
          </div>

          {groups.map((group) => (
            <section className="sg-group" key={group.label}>
              <h2 className="sg-group-h">{group.label}</h2>
              {group.items.map((s) => (
                <div
                  key={s.id}
                  role="button"
                  tabIndex={0}
                  className={cn('sg-row')}
                  data-unread={!s.read_at}
                  data-sev={s.severity}
                  onClick={() => handleItemClick(s)}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter' || e.key === ' ') {
                      e.preventDefault();
                      handleItemClick(s);
                    }
                  }}
                >
                  <span className="sg-ticon" aria-hidden="true">{iconFor(s.type)}</span>
                  <div className="sg-main">
                    <div className="sg-line">
                      <p className="sg-title" title={s.title}>{s.title}</p>
                      <span className="sg-time">{timeAgo(s.created_at)}</span>
                    </div>
                    {s.body && <p className="sg-body">{s.body}</p>}
                    <div className="sg-meta">
                      <span className="sg-chip">{s.service_id}</span>
                      <span className="sg-chip">{s.type.replace(/_/g, ' ')}</span>
                      {s.severity === 'urgent' && <span className="sg-chip sg-chip-urgent">urgent</span>}
                      {s.severity === 'warning' && <span className="sg-chip sg-chip-sev">warning</span>}
                    </div>
                  </div>
                  <button
                    type="button"
                    className="sg-clear"
                    aria-label={`Clear ${s.title}`}
                    onClick={(e) => {
                      e.stopPropagation();
                      void clear(s.id);
                    }}
                  >
                    <Trash2 />
                  </button>
                </div>
              ))}
            </section>
          ))}
        </>
      )}
    </PageFrame>
  );
}
