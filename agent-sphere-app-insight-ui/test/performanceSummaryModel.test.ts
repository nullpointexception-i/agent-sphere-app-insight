import type { PackMetricResult } from '@/services/insight';
import {
  buildPerformanceAttention,
  buildRevenueBreakdown,
  CORE_METRIC_CODES,
  type PerformanceResultMap,
} from '@/pages/metricsModel';

const baseResult = (overrides: Partial<PackMetricResult>): PackMetricResult => ({
  id: 1,
  packCode: 'manufacturing',
  metricCode: CORE_METRIC_CODES.REVENUE,
  metricVersion: '1.0.0',
  datasetVersionId: 7,
  period: '2026-11',
  asOf: '2026-11-30',
  scopeType: 'ALL',
  scopeKey: null,
  value: 61407,
  unit: 'CNY',
  status: 'COMPUTED',
  reason: null,
  formulaSnapshot: null,
  basis: null,
  ...overrides,
});

const results = (items: PackMetricResult[]): PerformanceResultMap =>
  Object.fromEntries(items.map((item) => [item.metricCode, item]));

test('builds a reconciled revenue decomposition from the selected metric results', () => {
  const operatingProfit = baseResult({
    id: 4,
    metricCode: CORE_METRIC_CODES.OPERATING_PROFIT,
    value: 3684,
    basis: { rowCount: 10, inputs: { management_expense: 2671 } },
  });
  const breakdown = buildRevenueBreakdown(results([
    baseResult({ id: 1, value: 61407 }),
    baseResult({ id: 2, metricCode: 'DIRECT_COST', value: 47552 }),
    baseResult({ id: 3, metricCode: 'VARIABLE_COST', value: 7500 }),
    operatingProfit,
  ]));

  expect(breakdown.managementExpense.value).toBe(2671);
  expect(breakdown.operatingProfit.value).toBe(3684);
  expect(breakdown.expectedOperatingProfit).toBe(3684);
  expect(breakdown.reconciled).toBe(true);
  expect(breakdown.items.map((item) => item.sourceResultId)).toEqual([1, 2, 3, 4, 4]);
});

test('keeps missing management expense distinct from a real zero and reports the missing reason', () => {
  const operatingProfit = baseResult({
    id: 8,
    metricCode: CORE_METRIC_CODES.OPERATING_PROFIT,
    value: null,
    status: 'MISSING_INPUT',
    reason: 'management_expense',
    basis: { rowCount: 10, inputs: { management_expense: null } },
  });
  const breakdown = buildRevenueBreakdown(results([
    baseResult({ id: 5, value: 1000 }),
    baseResult({ id: 6, metricCode: 'DIRECT_COST', value: 400 }),
    baseResult({ id: 7, metricCode: 'VARIABLE_COST', value: 200 }),
    operatingProfit,
  ]));

  expect(breakdown.managementExpense.value).toBeNull();
  expect(breakdown.managementExpense.status).toBe('MISSING_INPUT');
  expect(breakdown.reconciled).toBeNull();
});

test('prioritizes a formal budget deviation over ordinary month-over-month movement', () => {
  const currentRevenue = baseResult({ value: 0 });
  const attention = buildPerformanceAttention(
    results([
      currentRevenue,
      baseResult({
        id: 10,
        metricCode: 'SALES_REVENUE_ATTAINMENT',
        value: 0,
        numerator: 0,
        denominator: 65000,
        unit: 'RATIO',
      }),
    ]),
    results([baseResult({ id: 11, value: 1000 })]),
  );

  expect(attention).toHaveLength(1);
  expect(attention[0].metricCode).toBe(CORE_METRIC_CODES.REVENUE);
  expect(attention[0].outcome.kind).toBe('REAL_ZERO');
  expect(attention[0].delta).toBe(-1000);
});

test('distinguishes missing, conflicting, non-positive and real-zero budget outcomes', () => {
  const makeAttainment = (reason: string | null, value: number | null) =>
    baseResult({
      metricCode: 'SALES_REVENUE_ATTAINMENT',
      value,
      numerator: value,
      denominator: value === null ? null : 100,
      unit: 'RATIO',
      status: value === null ? 'NOT_CALCULABLE' : 'COMPUTED',
      reason,
    });
  expect(buildPerformanceAttention(results([makeAttainment('BUDGET_MISSING', null)]), {})[0].outcome.kind)
    .toBe('MISSING');
  expect(buildPerformanceAttention(results([makeAttainment('BUDGET_TARGET_CONFLICT', null)]), {})[0].outcome.kind)
    .toBe('TARGET_CONFLICT');
  expect(buildPerformanceAttention(results([makeAttainment('BUDGET_TARGET_NON_POSITIVE', null)]), {})[0].outcome.kind)
    .toBe('TARGET_NON_POSITIVE');
  expect(buildPerformanceAttention(results([makeAttainment(null, 0)]), {})[0].outcome.kind)
    .toBe('REAL_ZERO');
});
