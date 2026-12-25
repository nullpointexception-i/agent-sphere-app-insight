import { useIntl } from '@umijs/max';
import { Empty, Typography } from 'antd';
import type { LedgerTopicChart } from '@/services/insight';

interface Props {
  chart: LedgerTopicChart;
  onSelect: (drillKey: string | null) => void;
}

const BLUE = '#1677ff';
const WARN = '#faad14';
/** Track scale tops out at 120% so the 100% full-load tick sits inside the track. */
const SCALE_MAX = 1.2;
const FULL_LOAD = 1;
const WARN_RATIO = 0.95;
const LABEL_WIDTH = 88;
const TRACK_HEIGHT = 12;

/** Per-process capacity usage bars with a full-load tick; click drills the process. */
export function LedgerCapacityChart({ chart, onSelect }: Props) {
  const intl = useIntl();
  const rows = chart.milestones ?? [];
  if (rows.length === 0)
    return (
      <Empty
        description={intl.formatMessage({ id: 'pages.metrics.topics.empty' })}
      />
    );
  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
      {rows.map((row) => {
        const ratio = row.value ?? 0;
        return (
          <button
            key={row.name}
            type="button"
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
              style={{ width: LABEL_WIDTH, flex: 'none', fontSize: 13 }}
            >
              {row.name}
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
                  left: 0,
                  width: `${Math.min(100, (ratio / SCALE_MAX) * 100)}%`,
                  borderRadius: 999,
                  background: ratio >= WARN_RATIO ? WARN : BLUE,
                }}
              />
              <i
                style={{
                  position: 'absolute',
                  top: -3,
                  bottom: -3,
                  left: `${(FULL_LOAD / SCALE_MAX) * 100}%`,
                  width: 2,
                  background: WARN,
                  borderRadius: 1,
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
              {`${(ratio * 100).toFixed(2)}%`}
            </b>
          </button>
        );
      })}
    </div>
  );
}
