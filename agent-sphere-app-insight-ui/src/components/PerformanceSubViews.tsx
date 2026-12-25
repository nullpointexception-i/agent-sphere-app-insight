import { useIntl } from '@umijs/max';
import { Segmented } from 'antd';
import { useState } from 'react';
import { LedgerLibraryPanel } from './ledger/LedgerLibraryPanel';
import { LedgerOverviewPanel } from './ledger/LedgerOverviewPanel';
import { LedgerTopicsPanel } from './ledger/LedgerTopicsPanel';

interface Props {
  token: string;
  period: string;
}

/** Segmented sub-views of the metric performance tab: overview / topics / library. */
export function PerformanceSubViews({ token, period }: Props) {
  const intl = useIntl();
  const t = (key: string) =>
    intl.formatMessage({ id: `pages.metrics.overview.${key}` });
  const [sub, setSub] = useState('overview');
  return (
    <div>
      <Segmented
        value={sub}
        onChange={(value) => setSub(String(value))}
        style={{ marginBottom: 16 }}
        options={[
          { label: t('subOverview'), value: 'overview' },
          { label: t('subTopics'), value: 'topics' },
          { label: t('subLibrary'), value: 'library' },
        ]}
      />
      {sub === 'overview' ? (
        <LedgerOverviewPanel token={token} period={period} />
      ) : null}
      {sub === 'topics' ? (
        <LedgerTopicsPanel token={token} period={period} />
      ) : null}
      {sub === 'library' ? (
        <LedgerLibraryPanel token={token} period={period} />
      ) : null}
    </div>
  );
}
