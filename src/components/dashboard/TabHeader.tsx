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
 * The one header for every dashboard tab.
 *
 * It renders the same `.df-head` primitives the file browser uses, so a tab
 * header and the Files header are the same object with different content. The
 * drift between "every tab has its own title block" and "Files has its own" is
 * what made the product feel assembled from two apps.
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
  const hasTools = Boolean(actions) || Boolean(primaryLabel && onPrimary);
  return (
    <header className="df-head">
      <div className="df-head-l">
        <div className="df-head-t">
          <h1 className="df-title">
            {title}
            {typeof count === 'number' && <span className="df-count">{count}</span>}
          </h1>
          {subtitle && <p className="df-sub">{subtitle}</p>}
        </div>
      </div>
      {hasTools && (
        <div className="df-tools">
          {actions}
          {primaryLabel && onPrimary && (
            <button type="button" className="df-b pg-primary" onClick={onPrimary}>
              {PrimaryIcon && <PrimaryIcon size={13} aria-hidden="true" />}
              {primaryLabel}
            </button>
          )}
        </div>
      )}
    </header>
  );
};

export default TabHeader;
