import { useIntl } from '@umijs/max';
import { Typography } from 'antd';
import type { LedgerTopicChart } from '@/services/insight';

const BLUE = '#1677ff';
const ORANGE = '#fa8c16';
const TRACK = '#f0f0f0';
const LABEL_WIDTH = 96;
const VALUE_WIDTH = 72;
const TRACK_HEIGHT = 8;

interface Props {
  chart: LedgerTopicChart;
  onSelect: (drillKey: string | null) => void;
  ordered?: boolean;
  colors?: string[];
  /** Highlight the largest row orange (defect ranking). */
  highlightTop?: boolean;
  trackHeight?: number;
}

/** Categorical bars as clickable label + rounded track + value rows, per design. */
export function LedgerBarList({
  chart,
  onSelect,
  ordered,
  colors,
  highlightTop,
  trackHeight = TRACK_HEIGHT,
}: Props) {
  const intl = useIntl();
  const t = (key: string) =>
    intl.formatMessage({ id: `pages.metrics.topics.${key}` });
  const rows = ordered
    ? [...(chart.groups ?? [])]
    : [...(chart.groups ?? [])].sort((a, b) => b.value - a.value);
  const max = Math.max(...rows.map((r) => Math.abs(r.value)), Number.EPSILON);
  if (rows.length === 0)
    return <Typography.Text type="secondary">{t('empty')}</Typography.Text>;
  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
      {rows.map((row, index) => (
        <button
          type="button"
          key={row.name}
          onClick={() =>
            onSelect(
              chart.drillPrefix
                ? `${chart.drillPrefix}-${row.name}`
                : chart.drill,
            )
          }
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
            style={{ width: LABEL_WIDTH, flex: 'none', fontSize: 13 }}
          >
            {row.name}
          </Typography.Text>
          <div
            style={{
              flex: 1,
              height: trackHeight,
              borderRadius: 999,
              background: TRACK,
              overflow: 'hidden',
            }}
          >
            <div
              style={{
                width: `${Math.max(1, (Math.abs(row.value) / max) * 100)}%`,
                height: '100%',
                borderRadius: 999,
                background:
                  highlightTop && index === 0
                    ? ORANGE
                    : colors
                      ? colors[index % colors.length]
                      : BLUE,
              }}
            />
          </div>
          <b
            style={{
              width: VALUE_WIDTH,
              flex: 'none',
              textAlign: 'right',
              fontVariantNumeric: 'tabular-nums',
            }}
          >
            {Math.abs(row.value) >= 10000
              ? (row.value / 10000).toFixed(2)
              : row.value.toLocaleString('zh-CN', {
                  maximumFractionDigits: 2,
                })}
          </b>
        </button>
      ))}
    </div>
  );
}
