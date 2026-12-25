import { Typography } from 'antd';

/** Palette frozen from the design mockup mini visualizations. */
const MINI_BAR_COLOR = '#efdbff';
const MINI_BAR_LAST = '#722ed1';
const TICK_COLOR = '#1677ff';
const TICK_MISS = '#faad14';
const RING_TRACK = '#f0f0f0';
const STRIPED_TRACK =
  'repeating-linear-gradient(45deg,#fff7e6,#fff7e6 4px,#ffe7ba 4px,#ffe7ba 8px)';
const LABEL_FONT = 11;

interface MiniBarsProps {
  values: (number | null)[];
}

/** Trailing-month sparkline bars; the latest month is highlighted. */
export function MiniBars({ values }: MiniBarsProps) {
  const max = Math.max(...values.map((v) => v ?? 0), Number.EPSILON);
  return (
    <div
      style={{
        display: 'flex',
        alignItems: 'flex-end',
        gap: 4,
        height: 34,
        flex: 1,
      }}
    >
      {values.map((value, index) => (
        <i
          // biome-ignore lint/suspicious/noArrayIndexKey: positional bars
          key={index}
          style={{
            flex: 1,
            minWidth: 6,
            borderRadius: '2px 2px 0 0',
            height: `${Math.max(4, ((value ?? 0) / max) * 100)}%`,
            background:
              index === values.length - 1 ? MINI_BAR_LAST : MINI_BAR_COLOR,
          }}
        />
      ))}
    </div>
  );
}

interface TickBarProps {
  met: number;
  total: number;
}

/** One tick per due order line: met lines blue, missed lines gold. */
export function TickBar({ met, total }: TickBarProps) {
  return (
    <div style={{ display: 'flex', gap: 2, flex: 1, alignItems: 'center' }}>
      {Array.from({ length: total }, (_, index) => (
        <i
          // biome-ignore lint/suspicious/noArrayIndexKey: positional ticks
          key={index}
          style={{
            flex: 1,
            height: 18,
            borderRadius: 2,
            background: index < met ? TICK_COLOR : TICK_MISS,
          }}
        />
      ))}
    </div>
  );
}

interface MarkedProgressProps {
  barPercent: number;
  markPercent?: number;
  barColor: string;
  markColor?: string;
  trackColor: string;
  striped?: boolean;
}

/** Horizontal progress with a target/ceiling mark; striped variant for over-ceiling risk. */
export function MarkedProgress({
  barPercent,
  markPercent,
  barColor,
  markColor,
  trackColor,
  striped,
}: MarkedProgressProps) {
  const bar = Math.min(100, Math.max(0, barPercent));
  const mark =
    markPercent == null ? null : Math.min(100, Math.max(0, markPercent));
  return (
    <div
      style={{
        position: 'relative',
        height: 8,
        borderRadius: 999,
        background: striped ? STRIPED_TRACK : trackColor,
        width: '100%',
      }}
    >
      <div
        style={{
          position: 'absolute',
          left: 0,
          top: 0,
          bottom: 0,
          width: `${bar}%`,
          borderRadius: 999,
          background: barColor,
        }}
      />
      {mark != null ? (
        <div
          style={{
            position: 'absolute',
            left: `${mark}%`,
            top: -2,
            bottom: -2,
            width: 2,
            background: markColor,
          }}
        />
      ) : null}
    </div>
  );
}

export interface DualBarRow {
  label: string;
  value: number | null;
  color: string;
  dot?: string;
}

interface DualBarProps {
  rows: DualBarRow[];
  trackColor: string;
  labelWidth?: number;
}

/** Two-row mini bar chart comparing prior and current period values. */
export function DualBar({ rows, trackColor, labelWidth = 34 }: DualBarProps) {
  const max = Math.max(...rows.map((r) => r.value ?? 0), Number.EPSILON);
  return (
    <div
      style={{
        display: 'flex',
        flexDirection: 'column',
        gap: 6,
        width: '100%',
      }}
    >
      {rows.map((row) => (
        <div
          key={row.label}
          style={{ display: 'flex', alignItems: 'center', gap: 6 }}
        >
          <span
            style={{
              width: labelWidth,
              flex: 'none',
              display: 'inline-flex',
              alignItems: 'center',
              gap: 5,
            }}
          >
            {row.dot ? (
              <i
                style={{
                  width: 6,
                  height: 6,
                  borderRadius: '50%',
                  background: row.dot,
                  flex: 'none',
                }}
              />
            ) : null}
            <Typography.Text type="secondary" style={{ fontSize: LABEL_FONT }}>
              {row.label}
            </Typography.Text>
          </span>
          <div
            style={{
              flex: 1,
              height: 8,
              borderRadius: 999,
              background: trackColor,
              overflow: 'hidden',
            }}
          >
            <div
              style={{
                width: `${Math.min(100, ((row.value ?? 0) / max) * 100)}%`,
                height: '100%',
                borderRadius: 999,
                background: row.color,
              }}
            />
          </div>
        </div>
      ))}
    </div>
  );
}

interface DoubleRingProps {
  outer: number | null;
  inner: number | null;
  outerColor: string;
  innerColor: string;
}

const RING_SIZE = 74;
const RING_CENTER = RING_SIZE / 2;
const OUTER_RADIUS = 30;
const OUTER_WIDTH = 7;
const INNER_RADIUS = 19;
const INNER_WIDTH = 6;

function ringArc(
  ratio: number | null,
  radius: number,
  width: number,
  color: string,
  key: string,
) {
  const pct = Math.min(100, Math.max(0, (ratio ?? 0) * 100));
  const circumference = 2 * Math.PI * radius;
  return (
    <g key={key}>
      <circle
        cx={RING_CENTER}
        cy={RING_CENTER}
        r={radius}
        fill="none"
        stroke={RING_TRACK}
        strokeWidth={width}
      />
      {pct > 0 ? (
        <circle
          cx={RING_CENTER}
          cy={RING_CENTER}
          r={radius}
          fill="none"
          stroke={color}
          strokeWidth={width}
          strokeLinecap="round"
          strokeDasharray={`${(pct / 100) * circumference} ${circumference}`}
          transform={`rotate(-90 ${RING_CENTER} ${RING_CENTER})`}
        />
      ) : null}
    </g>
  );
}

/** Double donut gauge: outer ring this month, inner ring prior month. */
export function DoubleRing({
  outer,
  inner,
  outerColor,
  innerColor,
}: DoubleRingProps) {
  return (
    <svg
      width={RING_SIZE}
      height={RING_SIZE}
      viewBox={`0 0 ${RING_SIZE} ${RING_SIZE}`}
      role="img"
      aria-hidden="true"
    >
      {ringArc(outer, OUTER_RADIUS, OUTER_WIDTH, outerColor, 'outer')}
      {ringArc(inner, INNER_RADIUS, INNER_WIDTH, innerColor, 'inner')}
    </svg>
  );
}

interface MiniRingProps {
  ratio: number | null;
  color?: string;
  size?: number;
}

/** Small single-arc gauge for ratio metrics without a formal target. */
export function MiniRing({
  ratio,
  color = '#13c2c2',
  size = 28,
}: MiniRingProps) {
  const center = size / 2;
  const radius = center - 3;
  const width = 4;
  const pct = Math.min(100, Math.max(0, (ratio ?? 0) * 100));
  const circumference = 2 * Math.PI * radius;
  return (
    <svg
      width={size}
      height={size}
      viewBox={`0 0 ${size} ${size}`}
      aria-hidden="true"
    >
      <circle
        cx={center}
        cy={center}
        r={radius}
        fill="none"
        stroke={RING_TRACK}
        strokeWidth={width}
      />
      {pct > 0 ? (
        <circle
          cx={center}
          cy={center}
          r={radius}
          fill="none"
          stroke={color}
          strokeWidth={width}
          strokeLinecap="round"
          strokeDasharray={`${(pct / 100) * circumference} ${circumference}`}
          transform={`rotate(-90 ${center} ${center})`}
        />
      ) : null}
    </svg>
  );
}
