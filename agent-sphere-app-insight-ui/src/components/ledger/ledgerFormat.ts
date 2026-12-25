import type { LedgerCard } from '@/services/insight';

export type Tone = 'good-up' | 'good-down' | 'bad-up' | 'bad-down' | 'muted';

const RATIO_UNITS = new Set(['比例', '%']);

export function isRatio(unit: string | null): boolean {
  return RATIO_UNITS.has(unit ?? '');
}

/** Formats a metric value for overview cards: amounts in 万元, ratios in percent. */
export function formatValue(value: number | null, unit: string | null): string {
  if (value == null) return '待取数';
  if (isRatio(unit)) return `${(value * 100).toFixed(2)}%`;
  if (unit === '元') return `${(value / 10000).toFixed(2)}`;
  if (unit === '天') return `${value.toFixed(2)} 天`;
  return value.toLocaleString('zh-CN', { maximumFractionDigits: 2 });
}

/** Raw value label with unit suffix (used in comparison rows). */
export function formatRaw(value: number | null, unit: string | null): string {
  if (value == null) return '—';
  if (isRatio(unit)) return `${(value * 100).toFixed(2)}%`;
  if (unit === '元') return `${(value / 10000).toFixed(2)} 万元`;
  if (unit === '小时')
    return `${value.toLocaleString('zh-CN', { maximumFractionDigits: 2 })} 小时`;
  if (unit === '天') return `${value.toFixed(2)} 天`;
  return value.toLocaleString('zh-CN', { maximumFractionDigits: 2 });
}

/** Library card value with its unit suffix (e.g. 303.17万元, 54.14%, 926.94元/台). */
export function formatWithUnit(
  value: number | null,
  unit: string | null,
): string {
  if (value == null) return '待取数';
  if (isRatio(unit)) return `${(value * 100).toFixed(2)}%`;
  if (unit === '元') return `${(value / 10000).toFixed(2)} 万元`;
  if (unit === '天') return `${value.toFixed(2)}天`;
  const num = value.toLocaleString('zh-CN', { maximumFractionDigits: 2 });
  return unit ? `${num}${unit}` : num;
}

/** Core-card sub-line amount: in 万元 without a unit suffix (header states the unit). */
export function formatWan(value: number | null, unit: string | null): string {
  if (value == null) return '—';
  if (isRatio(unit)) return `${(value * 100).toFixed(2)}%`;
  if (unit === '元') return (value / 10000).toFixed(2);
  if (unit === '天') return `${value.toFixed(2)} 天`;
  return value.toLocaleString('zh-CN', { maximumFractionDigits: 2 });
}

/** Year-over-year change using the same tone rules as the month-over-month delta. */
export function yoyDelta(
  value: number | null,
  priorYearValue: number | null,
  unit: string | null,
  direction: string,
): Delta {
  return delta({
    code: '',
    name: '',
    category: '',
    value,
    unit,
    status: '',
    priorValue: priorYearValue,
    target: null,
    direction,
    attainment: null,
    highRisk: false,
    reason: null,
  });
}

export interface Delta {
  text: string;
  tone: Tone;
}

/** Period-over-period change: percentage points for ratios, percent for positive-base amounts. */
export function delta(card: LedgerCard): Delta {
  const { value, priorValue, unit, direction } = card;
  if (value == null || priorValue == null) return { text: '—', tone: 'muted' };
  const diff = value - priorValue;
  let text: string;
  if (isRatio(unit)) {
    text = `${diff >= 0 ? '+' : ''}${(diff * 100).toFixed(2)} 点`;
  } else if (priorValue > 0) {
    text = `${diff >= 0 ? '+' : ''}${((diff / priorValue) * 100).toFixed(2)}%`;
  } else {
    text = `${diff >= 0 ? '+' : ''}${formatRaw(diff, unit)}`;
  }
  if (diff === 0 || direction === 'N' || direction === '')
    return { text, tone: 'muted' };
  // Per walkthrough decision: any negative change renders red (design error color);
  // positive changes keep semantic coloring (favorable green, unfavorable gold).
  if (diff < 0) return { text, tone: 'bad-down' };
  return { text, tone: direction === 'U' ? 'good-up' : 'bad-up' };
}

export function toneColor(tone: Tone): string {
  switch (tone) {
    case 'good-up':
    case 'good-down':
      return '#52c41a';
    case 'bad-down':
      return '#ff4d4f';
    case 'bad-up':
      return '#d48806';
    default:
      return '#8c8c8c';
  }
}

/** Target attainment label: lower-bound达成率, upper-bound占用率. */
export function attainmentLabel(card: LedgerCard): string | null {
  if (card.attainment == null || card.target == null) return null;
  const pct = (card.attainment * 100).toFixed(2);
  return card.direction === 'D' ? `上限占用 ${pct}%` : `达成 ${pct}%`;
}

/** Formats a drill source cell: amounts (_元) and quantities (_台/_件) get thousands separators. */
export function formatDrillCell(column: string, value: string): string {
  if (value == null || value === '') return value ?? '';
  if (column.endsWith('_元')) {
    const n = Number(value);
    if (!Number.isFinite(n)) return value;
    return n.toLocaleString('zh-CN', {
      minimumFractionDigits: 2,
      maximumFractionDigits: 2,
    });
  }
  if (column.endsWith('_台') || column.endsWith('_件')) {
    const n = Number(value);
    if (!Number.isFinite(n)) return value;
    return n.toLocaleString('zh-CN', { maximumFractionDigits: 0 });
  }
  return value;
}

/** Raw yuan number with thousands separators; small quality amounts stay in 元, not 万元. */
export function yuanAmount(value: number | null, fractionDigits = 2): string {
  if (value == null) return '—';
  return value.toLocaleString('zh-CN', {
    minimumFractionDigits: fractionDigits,
    maximumFractionDigits: fractionDigits,
  });
}

/** Days in the business month of a YYYY-MM period. */
export function daysInMonth(period: string): number {
  const [year, month] = period.split('-').map(Number);
  return new Date(year, month, 0).getDate();
}

/** Previous YYYY-MM period. */
export function priorPeriod(period: string): string {
  const [year, month] = period.split('-').map(Number);
  return month === 1
    ? `${year - 1}-12`
    : `${year}-${String(month - 1).padStart(2, '0')}`;
}
