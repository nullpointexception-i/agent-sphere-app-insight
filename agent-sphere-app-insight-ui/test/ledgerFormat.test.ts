import {
  daysInMonth,
  priorPeriod,
  attainmentLabel,
  delta,
  formatDrillCell,
  formatValue,
  isRatio,
} from '@/components/ledger/ledgerFormat';
import type { LedgerCard } from '@/services/insight';

function card(overrides: Partial<LedgerCard>): LedgerCard {
  return {
    code: 'REV',
    name: '净收入',
    category: '销售与订单',
    value: null,
    unit: '元',
    status: 'COMPUTED',
    priorValue: null,
    target: null,
    direction: 'U',
    attainment: null,
    highRisk: false,
    reason: null,
    numerator: null,
    denominator: null,
    priorNumerator: null,
    recent: null,
    ...overrides,
  };
}

describe('ledgerFormat', () => {
  it('formats amounts in 万元 and ratios in percent', () => {
    expect(formatValue(3031659.12, '元')).toBe('303.17');
    expect(formatValue(0.5414, '比例')).toBe('54.14%');
    expect(formatValue(null, '元')).toBe('待取数');
    expect(isRatio('比例')).toBe(true);
    expect(isRatio('元')).toBe(false);
  });

  it('computes percentage-point delta for ratios with direction tone', () => {
    const d = delta(card({ value: 0.4954, priorValue: 0.3426, unit: '比例', direction: 'D' }));
    expect(d.text).toBe('+15.28 点');
    expect(d.tone).toBe('bad-up');
  });

  it('renders any negative change red regardless of direction', () => {
    const d = delta(card({ value: 100, priorValue: 125, unit: '元', direction: 'D' }));
    expect(d.text).toBe('-20.00%');
    expect(d.tone).toBe('bad-down');
    const ratio = delta(card({ value: 0.3085, priorValue: 0.4954, unit: '比例', direction: 'D' }));
    expect(ratio.tone).toBe('bad-down');
  });

  it('returns muted when prior missing or direction neutral', () => {
    expect(delta(card({ value: 100, priorValue: null })).tone).toBe('muted');
    expect(delta(card({ value: 100, priorValue: 90, direction: 'N' })).tone).toBe('muted');
  });

  it('formats drill amount cells with separators and rounds float artifacts', () => {
    expect(formatDrillCell('销售成本_元', '99507.73999999999')).toBe('99,507.74');
    expect(formatDrillCell('净收入_元', '227136')).toBe('227,136.00');
    expect(formatDrillCell('销售数量_台', '78')).toBe('78');
    expect(formatDrillCell('产品编码', 'P001')).toBe('P001');
    expect(formatDrillCell('订单行编码', 'SO202611011-01')).toBe('SO202611011-01');
    expect(formatDrillCell('净收入_元', '')).toBe('');
  });

  it('labels attainment and ceiling occupancy', () => {
    expect(attainmentLabel(card({ attainment: 0.9119, target: 100, direction: 'U' }))).toBe('达成 91.19%');
    expect(attainmentLabel(card({ attainment: 2.5136, target: 100, direction: 'D' }))).toBe('上限占用 251.36%');
    expect(attainmentLabel(card({ attainment: null, target: null }))).toBeNull();
  });
});

describe('period helpers', () => {
  it('computes days in month including leap years', () => {
    expect(daysInMonth('2026-11')).toBe(30);
    expect(daysInMonth('2026-02')).toBe(28);
    expect(daysInMonth('2024-02')).toBe(29);
  });

  it('computes the prior period across year boundary', () => {
    expect(priorPeriod('2026-11')).toBe('2026-10');
    expect(priorPeriod('2026-01')).toBe('2025-12');
  });
});