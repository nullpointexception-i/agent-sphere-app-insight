import { useIntl } from '@umijs/max';
import { Empty, Tag, Typography } from 'antd';
import type { LedgerTopicChart } from '@/services/insight';
import styles from './LedgerMilestoneChart.module.less';

interface Props {
  chart: LedgerTopicChart;
  onSelect: (drillKey: string | null) => void;
}

const EFFICIENCY = 'efficiency';
/** Efficiency deltas at or above this many points render green, below render orange. */
const GREEN_TAG_POINTS = -1;
const TAG_BASE_POINTS = 100;

const pct = (value: number | null) =>
  value == null ? '—' : `${(value * 100).toFixed(2)}%`;
const hours = (value: number | null) =>
  value == null
    ? '—'
    : value.toLocaleString('zh-CN', {
        minimumFractionDigits: 2,
        maximumFractionDigits: 2,
      });

/** Milestone rows: per-equipment OEE or per-line labor efficiency, click drills the row. */
export function LedgerMilestoneChart({ chart, onSelect }: Props) {
  const intl = useIntl();
  const t = (key: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id: `pages.metrics.topics.${key}` }, values);
  const rows = chart.milestones ?? [];
  if (rows.length === 0) return <Empty description={t('empty')} />;
  const efficiency = chart.type === EFFICIENCY;
  return (
    <div className={styles.insightMilestoneList}>
      {rows.map((row) => {
        const points =
          row.value == null ? null : row.value * 100 - TAG_BASE_POINTS;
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
              {efficiency
                ? t('effDetail', {
                    std: hours(row.detailA),
                    act: hours(row.detailB),
                    extra: hours(row.detailC),
                  })
                : t('oeeDetail', {
                    a: pct(row.detailA),
                    p: pct(row.detailB),
                    q: pct(row.detailC),
                  })}
            </Typography.Text>
            <span className={styles.insightMilestoneValue}>
              <b>{pct(row.value)}</b>
              {efficiency && points != null ? (
                <Tag
                  color={points >= GREEN_TAG_POINTS ? 'green' : 'orange'}
                  style={{ marginInlineEnd: 0 }}
                >
                  {t('effTag', {
                    delta: `${points > 0 ? '+' : ''}${points.toFixed(2)}`,
                  })}
                </Tag>
              ) : null}
            </span>
          </button>
        );
      })}
    </div>
  );
}
