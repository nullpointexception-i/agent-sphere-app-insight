import { useIntl } from '@umijs/max';
import { Empty, Typography } from 'antd';
import type { LedgerTopicChart } from '@/services/insight';
import styles from './LedgerMilestoneChart.module.less';
import { yuanAmount } from './ledgerFormat';

interface Props {
  chart: LedgerTopicChart;
  onSelect: (drillKey: string | null) => void;
}

const PERCENT_SCALE = 100;

/** Customer claim rows: name left, "amount 元 · share%" right, click drills the customer. */
export function LedgerClaimShareRows({ chart, onSelect }: Props) {
  const intl = useIntl();
  const t = (key: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id: `pages.metrics.topics.${key}` }, values);
  const rows = chart.milestones ?? [];
  if (rows.length === 0) return <Empty description={t('empty')} />;
  return (
    <div className={styles.insightMilestoneList}>
      {rows.map((row) => (
        <button
          key={row.name}
          type="button"
          className={styles.insightMilestoneRow}
          onClick={() => onSelect(row.drill || chart.drill)}
        >
          <Typography.Text strong style={{ flex: 1 }}>
            {row.name}
          </Typography.Text>
          <Typography.Text type="secondary" style={{ fontSize: 12 }}>
            {t('claimShareValue', {
              v: yuanAmount(row.detailA, 2),
              pct:
                row.value == null
                  ? '—'
                  : (row.value * PERCENT_SCALE).toFixed(2),
            })}
          </Typography.Text>
        </button>
      ))}
    </div>
  );
}
