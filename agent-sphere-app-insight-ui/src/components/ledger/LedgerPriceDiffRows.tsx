import { useIntl } from '@umijs/max';
import { Empty, Tag, Typography } from 'antd';
import type { LedgerTopicChart } from '@/services/insight';
import styles from './LedgerPriceDiffRows.module.less';

interface Props {
  chart: LedgerTopicChart;
  onSelect: (drillKey: string | null) => void;
}

const amount = (value: number) =>
  Math.abs(value).toLocaleString('zh-CN', {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  });

/** Supplier price-variance rows: name · code, affected line counts, amount tag. */
export function LedgerPriceDiffRows({ chart, onSelect }: Props) {
  const intl = useIntl();
  const t = (key: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id: `pages.metrics.topics.${key}` }, values);
  const rows = chart.milestones ?? [];
  if (rows.length === 0) return <Empty description={t('empty')} />;
  return (
    <div className={styles.insightPriceDiffList}>
      {rows.map((row) => {
        const value = row.value ?? 0;
        const tone = value > 0 ? 'up' : value < 0 ? 'down' : 'flat';
        return (
          <button
            key={row.name}
            type="button"
            className={styles.insightPriceDiffRow}
            onClick={() => onSelect(row.drill || chart.drill)}
          >
            <Typography.Text strong style={{ minWidth: 120 }}>
              {row.name}
            </Typography.Text>
            <Typography.Text type="secondary" style={{ flex: 1, fontSize: 12 }}>
              {t('priceDiffRows', {
                diff: row.detailA ?? 0,
                total: row.detailB ?? 0,
              })}
            </Typography.Text>
            <Tag
              color={tone === 'up' ? 'orange' : 'green'}
              style={{ marginInlineEnd: 0 }}
            >
              {t(
                tone === 'up'
                  ? 'priceUp'
                  : tone === 'down'
                    ? 'priceDown'
                    : 'priceFlat',
                {
                  v: amount(value),
                },
              )}
            </Tag>
          </button>
        );
      })}
    </div>
  );
}
