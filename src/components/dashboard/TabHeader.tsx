import React from 'react';
import type { Icon } from '@/lib/icon-map';

interface TabHeaderProps {
  title: string;
  subtitle?: string;
  count?: number | null;
  primaryLabel?: string;
  primaryIcon?: Icon;
  onPrimary?: () => void;
  /** Extra controls that belong on the title line, right of the primary action. */
  actions?: React.ReactNode;
}

/**
 * Single shared header for every dashboard tab.
 * Quiet title + one-line subtitle, optional live count, and at most
 * one primary action in the accent treatment. No per-tab header variants.
 */
export const TabHeader: React.FC<TabHeaderProps> = ({
  title,
  subtitle,
  count,
  primaryLabel,
  primaryIcon: PrimaryIcon,
  onPrimary,
  actions,
}) => {
  return (
    <div className="flex items-center justify-between gap-4">
      <div className="min-w-0">
        <h1 className="lg-title">
          {title}
          {typeof count === 'number' && (
            <span className="ml-2 align-middle font-mono text-[11px] font-normal tabular-nums opacity-45">
              {count}
            </span>
          )}
        </h1>
        {subtitle && <p className="lg-caption mt-1">{subtitle}</p>}
      </div>
      {(actions || (primaryLabel && onPrimary)) && (
        <div className="flex shrink-0 items-center gap-1">
          {actions}
          {primaryLabel && onPrimary && (
            <button type="button" className="sq-btn" data-variant="solid" onClick={onPrimary}>
              {PrimaryIcon && <PrimaryIcon className="h-3.5 w-3.5" />}
              {primaryLabel}
            </button>
          )}
        </div>
      )}
    </div>
  );
};

export default TabHeader;
