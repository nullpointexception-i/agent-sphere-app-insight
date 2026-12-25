import { useIntl } from '@umijs/max';
import { Empty, Typography } from 'antd';
import type { LedgerTopicChart } from '@/services/insight';
import styles from './LedgerContribChart.module.less';

interface Props {
  chart: LedgerTopicChart;
  onSelect: (drillKey: string | null) => void;
}

const wan = (value: number) => (value / 10000).toFixed(2);

/** Per-customer margin / fee / contribution rows; click opens the customer drill. */
export function LedgerContribChart({ chart, onSelect }: Props) {
  const intl = useIntl();
  const t = (key: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id: `pages.metrics.topics.${key}` }, values);
  if (chart.contrib.length === 0) return <Empty description={t('empty')} />;
  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
      {chart.contrib.map((row) => (
        <button
          key={row.customer}
          type="button"
          onClick={() => onSelect(`contrib-${row.customer}`)}
          className={styles.insightContribRow}
        >
          <Typography.Text strong style={{ minWidth: 120 }}>
            {row.name || row.customer}
          </Typography.Text>
          <Typography.Text type="secondary" style={{ flex: 1, fontSize: 12 }}>
            {t('contribMarginFee', {
              margin: wan(row.margin),
              fee: wan(row.fee),
            })}
          </Typography.Text>
          <Typography.Text
            type="secondary"
            style={{ fontVariantNumeric: 'tabular-nums' }}
          >
            {t('contribContrib', { value: wan(row.contribution) })}
          </Typography.Text>
        </button>
      ))}
    </div>
  );
}
