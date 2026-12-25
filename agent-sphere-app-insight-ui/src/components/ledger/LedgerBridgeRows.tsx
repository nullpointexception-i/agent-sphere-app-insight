import { useIntl } from '@umijs/max';
import { Typography } from 'antd';
import type { LedgerTopicChart } from '@/services/insight';

const BLUE = '#1677ff';
const GREEN = '#52c41a';
const ORANGE = '#fa8c16';
const GRAY = '#d9d9d9';
const LABEL_WIDTH = 88;
const TRACK_HEIGHT = 12;

interface Props {
  chart: LedgerTopicChart;
  onSelect: (drillKey: string | null) => void;
}

interface Row {
  label: string;
  left: number;
  width: number;
  color: string;
  text: string;
}

/** Waterfall rendered as clickable CSS dual-bar rows, matching the design mockup. */
export function LedgerBridgeRows({ chart, onSelect }: Props) {
  const intl = useIntl();
  const t = (key: string) =>
    intl.formatMessage({ id: `pages.metrics.topics.${key}` });
  const steps = chart.bridge ?? [];
  const scale = 10000;
  // Running total drives each floating bar's offset; the max sets the track scale.
  let running = 0;
  let max = Number.EPSILON;
  const rows: Row[] = steps.map((step) => {
    const value = step.value / scale;
    if (step.kind === 'start' || step.kind === 'end') {
      running = value;
      max = Math.max(max, Math.abs(value));
      return {
        label: step.label,
        left: 0,
        width: Math.abs(value),
        color: BLUE,
        text: value.toFixed(2),
      };
    }
    const before = running;
    running += value;
    max = Math.max(max, Math.abs(before), Math.abs(running));
    if (value >= 0) {
      return {
        label: step.label,
        left: before,
        width: value,
        color: value === 0 ? GRAY : GREEN,
        text: `+${value.toFixed(2)}`,
      };
    }
    return {
      label: step.label,
      left: running,
      width: -value,
      color: ORANGE,
      text: value.toFixed(2),
    };
  });

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
      {rows.map((row) => (
        <button
          type="button"
          key={row.label}
          onClick={() => onSelect(chart.drill)}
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
            style={{ width: LABEL_WIDTH, flex: 'none', fontSize: 13 }}
          >
            {row.label}
          </Typography.Text>
          <div
            style={{
              position: 'relative',
              flex: 1,
              height: TRACK_HEIGHT,
              borderRadius: 999,
              background: '#fafafa',
            }}
          >
            <div
              style={{
                position: 'absolute',
                top: 0,
                bottom: 0,
                left: `${(row.left / max) * 100}%`,
                width: `${Math.max(0.4, (row.width / max) * 100)}%`,
                borderRadius: 999,
                background: row.color,
              }}
            />
          </div>
          <b
            style={{
              width: 64,
              textAlign: 'right',
              fontVariantNumeric: 'tabular-nums',
            }}
          >
            {row.text}
          </b>
        </button>
      ))}
      <Typography.Text type="secondary" style={{ fontSize: 12 }}>
        {t('bridgeUnit')}
      </Typography.Text>
    </div>
  );
}
