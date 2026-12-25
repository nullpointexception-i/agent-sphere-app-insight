import { useIntl } from '@umijs/max';
import { Empty, Tag, Typography } from 'antd';
import type { LedgerTopicChart } from '@/services/insight';
import styles from './LedgerSignRows.module.less';

interface Props {
  chart: LedgerTopicChart;
  onSelect: (drillKey: string | null) => void;
}

const qty = (value: number | null) =>
  (value ?? 0).toLocaleString('zh-CN', { maximumFractionDigits: 0 });

/** Per-product ordered vs on-time signed rows; late quantity tags red, fully on-time green. */
export function LedgerSignRows({ chart, onSelect }: Props) {
  const intl = useIntl();
  const t = (key: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id: `pages.metrics.topics.${key}` }, values);
  const rows = chart.milestones ?? [];
  if (rows.length === 0) return <Empty description={t('empty')} />;
  return (
    <div className={styles.insightSignList}>
      {rows.map((row) => {
        const late = row.detailC ?? 0;
        return (
          <button
            key={row.name}
            type="button"
            className={styles.insightSignRow}
            onClick={() => onSelect(row.drill || chart.drill)}
          >
            <Typography.Text strong style={{ minWidth: 150 }}>
              {row.name}
            </Typography.Text>
            <Typography.Text type="secondary" style={{ flex: 1, fontSize: 12 }}>
              {t('signDetail', {
                ordered: qty(row.detailA),
                ontime: qty(row.detailB),
              })}
            </Typography.Text>
            <Tag
              color={late > 0 ? 'red' : 'green'}
              style={{ marginInlineEnd: 0 }}
            >
              {late > 0 ? t('signLate', { late: qty(late) }) : t('signOnTime')}
            </Tag>
          </button>
        );
      })}
    </div>
  );
}
