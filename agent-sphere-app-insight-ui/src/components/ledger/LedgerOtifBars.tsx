import { useIntl } from '@umijs/max';
import { Empty, Typography } from 'antd';
import type { LedgerTopicChart } from '@/services/insight';

const BLUE = '#1677ff';
const WARN = '#faad14';
const TRACK = '#f0f0f0';
const LABEL_WIDTH = 110;
const MONTH_LABEL_WIDTH = 52;
const TRACK_HEIGHT = 12;
const FULL_RATE = 1;
const PERCENT_SCALE = 100;

interface Props {
  chart: LedgerTopicChart;
  onSelect: (drillKey: string | null) => void;
  /** Monthly delivery variant: month labels and a rate-first "pct · met / due 行" value. */
  monthMode?: boolean;
}

/** On-time-in-full bars: label + rounded track + value rows (supplier or monthly delivery). */
export function LedgerOtifBars({ chart, onSelect, monthMode }: Props) {
  const intl = useIntl();
  const t = (key: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id: `pages.metrics.topics.${key}` }, values);
  const rows = chart.milestones ?? [];
  if (rows.length === 0) return <Empty description={t('empty')} />;
  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
      {rows.map((row) => {
        const rate = row.value ?? 0;
        const pct = (rate * PERCENT_SCALE).toFixed(2);
        return (
          <button
            type="button"
            key={row.name}
            onClick={() => onSelect(row.drill || chart.drill)}
            style={{
              display: 'flex',
              alignItems: 'center',
              gap: 10,
              cursor: 'pointer',
              width: '100%',
              border: 'none',
              background: 'none',
              padding: 0,
              font: 'inherit',
              textAlign: 'left',
            }}
          >
            <Typography.Text
              type="secondary"
              ellipsis
              style={{
                width: monthMode ? MONTH_LABEL_WIDTH : LABEL_WIDTH,
                flex: 'none',
                fontSize: 13,
              }}
            >
              {monthMode
                ? intl.formatMessage(
                    { id: 'pages.metrics.topics.monthLabel' },
                    { m: row.name.slice(5) },
                  )
                : row.name}
            </Typography.Text>
            <div
              style={{
                flex: 1,
                height: TRACK_HEIGHT,
                borderRadius: 999,
                background: TRACK,
                overflow: 'hidden',
              }}
            >
              <div
                style={{
                  width: `${Math.min(PERCENT_SCALE, Math.max(0, rate * PERCENT_SCALE))}%`,
                  height: '100%',
                  borderRadius: 999,
                  background: rate >= FULL_RATE ? BLUE : WARN,
                }}
              />
            </div>
            <b style={{ flex: 'none', fontVariantNumeric: 'tabular-nums' }}>
              {t(monthMode ? 'otifMonthValue' : 'otifValue', {
                met: row.detailA ?? 0,
                due: row.detailB ?? 0,
                pct,
              })}
            </b>
          </button>
        );
      })}
    </div>
  );
}
