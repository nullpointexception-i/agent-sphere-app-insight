import { Typography } from 'antd';
import type { ReactNode } from 'react';

export interface PageShellProps {
  title: string;
  description: string;
  /** Optional actions rendered at the top-right corner of the title row. */
  extra?: ReactNode;
  children?: ReactNode;
}

export function PageShell({
  title,
  description,
  extra,
  children,
}: PageShellProps) {
  return (
    <div style={{ padding: 24 }} className="insight-page-shell">
      <div
        className="insight-page-shell-head"
        style={{
          display: 'flex',
          alignItems: 'flex-start',
          justifyContent: 'space-between',
          gap: 16,
        }}
      >
        <Typography.Title level={4} style={{ marginTop: 0 }}>
          {title}
        </Typography.Title>
        {extra ? <div style={{ flexShrink: 0 }}>{extra}</div> : null}
      </div>
      <Typography.Paragraph
        type="secondary"
        className="insight-page-shell-desc"
      >
        {description}
      </Typography.Paragraph>
      {children}
    </div>
  );
}
