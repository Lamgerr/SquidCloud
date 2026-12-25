/**
 * PageFrame — the one shell for a content page: a compact left-aligned header,
 * an optional floating nav, and a single calm content column.
 *
 * It used to centre a 40px light-weight title, which made every content page
 * look like a different product from the dashboard. The header now matches
 * `TabHeader` exactly (18px/600 title, 11.5px subtitle, hairline rule).
 *
 * `bare` drops the outer padding and the 100vh floor for pages that are
 * mounted inside the dashboard shell, which already provides both.
 */
import React from 'react';
import { GlassNav, type GlassNavItem } from './GlassNav';
import { cn } from '@/lib/utils';

export function PageFrame({
  title,
  subtitle,
  items,
  layoutId,
  actions,
  children,
  className,
  wide = false,
  bare = false,
}: {
  title: string;
  subtitle?: string;
  items?: GlassNavItem[];
  layoutId?: string;
  /** Primary / secondary controls that sit on the title line. */
  actions?: React.ReactNode;
  children: React.ReactNode;
  className?: string;
  wide?: boolean;
  bare?: boolean;
}) {
  return (
    <div className={cn('pf-root', bare && 'pf-bare', className)}>
      <style>{CSS}</style>
      <div className={cn('pf-inner', wide && 'pf-wide')}>
        <header className="pf-head">
          <div className="pf-head-t">
            <h1>{title}</h1>
            {subtitle && <p>{subtitle}</p>}
          </div>
          {actions && <div className="pf-actions">{actions}</div>}
        </header>
        {items && items.length > 0 && (
          <div className="pf-nav"><GlassNav items={items} layoutId={layoutId} /></div>
        )}
        <main className="pf-content">{children}</main>
      </div>
    </div>
  );
}

const CSS = `
.pf-root{min-height:100vh;background:transparent;color:var(--sa-text,#f5f5f7)}
.pf-root.pf-bare{min-height:0}
.pf-inner{width:100%;max-width:880px;margin:0 auto;padding:32px 24px 72px}
.pf-bare .pf-inner{padding:0;max-width:none}
.pf-wide{max-width:1180px}
.pf-bare .pf-wide{max-width:none}

.pf-head{display:flex;align-items:flex-end;justify-content:space-between;gap:14px 18px;
  flex-wrap:wrap;padding-bottom:16px;margin-bottom:24px;border-bottom:1px solid var(--sa-line,#242424)}
.pf-bare .pf-head{border-bottom:0;padding-bottom:22px;margin-bottom:0}
.pf-head-t{min-width:0}
.pf-head h1{margin:0;font-size:18px;font-weight:600;letter-spacing:-.016em;line-height:1.3;
  color:var(--sa-text,#f5f5f7)}
.pf-head p{margin:4px 0 0;max-width:640px;font-size:11.5px;font-weight:500;line-height:1.5;
  letter-spacing:.005em;color:var(--sa-mute,#8d8d92)}
.pf-actions{display:flex;align-items:center;gap:7px;flex-wrap:wrap}
.pf-nav{display:flex;margin-bottom:24px}
.pf-content{display:block}
@media(max-width:720px){.pf-inner{padding:24px 16px 56px}.pf-bare .pf-inner{padding:0}}
`;
