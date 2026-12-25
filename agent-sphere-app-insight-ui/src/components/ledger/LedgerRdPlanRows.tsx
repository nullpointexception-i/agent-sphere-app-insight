import { useIntl } from '@umijs/max';
import { Empty, Tag, Typography } from 'antd';
import type { LedgerTopicChart } from '@/services/insight';
import styles from './LedgerMilestoneChart.module.less';

interface Props {
  chart: LedgerTopicChart;
  onSelect: (drillKey: string | null) => void;
}

/** YYYYMMDD numeric date -> MM-DD for the design "计划 MM-DD → 实际 MM-DD" line. */
const monthDay = (value: number | null) =>
  value == null
    ? null
    : `${String(value).slice(4, 6)}-${String(value).slice(6, 8)}`;

/** R&D release-plan rows: product, plan vs actual release date, on-time / pending tag. */
export function LedgerRdPlanRows({ chart, onSelect }: Props) {
  const intl = useIntl();
  const t = (key: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id: `pages.metrics.topics.${key}` }, values);
  const rows = chart.milestones ?? [];
  if (rows.length === 0) return <Empty description={t('empty')} />;
  return (
    <div className={styles.insightMilestoneList}>
      {rows.map((row) => {
        const plan = monthDay(row.detailA);
        const actual = monthDay(row.detailB);
        return (
          <button
            key={row.name}
            type="button"
            className={styles.insightMilestoneRow}
            onClick={() => onSelect(row.drill || chart.drill)}
          >
            <Typography.Text strong style={{ minWidth: 120 }}>
              {row.name}
            </Typography.Text>
            <Typography.Text type="secondary" style={{ flex: 1, fontSize: 12 }}>
              {actual == null
                ? t('rdPlanPending', { plan: plan ?? '—' })
                : t('rdPlanProgress', { plan: plan ?? '—', actual })}
            </Typography.Text>
            <Tag
              color={actual == null ? 'orange' : 'green'}
              style={{ marginInlineEnd: 0 }}
            >
              {actual == null ? t('rdPlanNotReleased') : t('rdPlanOnTime')}
            </Tag>
          </button>
        );
      })}
    </div>
  );
}
