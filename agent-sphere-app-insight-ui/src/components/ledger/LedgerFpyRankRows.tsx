import { useIntl } from '@umijs/max';
import { Empty, Typography } from 'antd';
import type { LedgerTopicChart } from '@/services/insight';
import styles from './LedgerMilestoneChart.module.less';

interface Props {
  chart: LedgerTopicChart;
  onSelect: (drillKey: string | null) => void;
}

const PERCENT_SCALE = 100;
const WARN = '#d48806';

/** Product first-pass-yield rows ascending; the lowest rate renders orange. */
export function LedgerFpyRankRows({ chart, onSelect }: Props) {
  const intl = useIntl();
  const t = (key: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id: `pages.metrics.topics.${key}` }, values);
  const rows = chart.milestones ?? [];
  if (rows.length === 0) return <Empty description={t('empty')} />;
  return (
    <div className={styles.insightMilestoneList}>
      {rows.map((row, index) => (
        <button
          key={row.name}
          type="button"
          className={styles.insightMilestoneRow}
          onClick={() => onSelect(row.drill || chart.drill)}
        >
          <Typography.Text strong style={{ minWidth: 150 }}>
            {row.name}
          </Typography.Text>
          <Typography.Text type="secondary" style={{ flex: 1, fontSize: 12 }}>
            {t('fpyRankFraction', { a: row.detailA ?? 0, b: row.detailB ?? 0 })}
          </Typography.Text>
          <span className={styles.insightMilestoneValue}>
            <b style={{ color: index === 0 ? WARN : undefined }}>
              {row.value == null
                ? '—'
                : `${(row.value * PERCENT_SCALE).toFixed(2)}%`}
            </b>
          </span>
        </button>
      ))}
    </div>
  );
}
