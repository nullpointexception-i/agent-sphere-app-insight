import messages from '@/locales/en-US';
import { resultValue } from '@/components/MetricEvidence';
import type { PackMetricResult } from '@/services/insight';

const translate = (id: string) => messages[id as keyof typeof messages] ?? id;

const result = (reason: string | null, value: number | null, status = 'NOT_CALCULABLE'): PackMetricResult => ({
  id: 19,
  packCode: 'manufacturing',
  metricCode: 'SALES_REVENUE_ATTAINMENT',
  metricVersion: '1.0.0',
  datasetVersionId: 7,
  period: '2026-11',
  asOf: '2026-11-30',
  scopeType: 'ALL',
  scopeKey: null,
  value,
  unit: 'RATIO',
  status,
  reason,
  formulaSnapshot: 'ratio(metric(SALES_REVENUE), target(SALES_REVENUE))',
  basis: null,
});

test('shows a real zero attainment separately from budget input states', () => {
  expect(resultValue(result(null, 0, 'COMPUTED'), translate)).toBe('0.00%');
  expect(resultValue(result('BUDGET_TARGET_MISSING', null, 'MISSING_INPUT'), translate))
    .toContain('Missing input: this budget target is absent');
  expect(resultValue(result('BUDGET_TARGET_NON_POSITIVE', null), translate))
    .toContain('Cannot calculate: the budget target must be positive');
  expect(resultValue(result('BUDGET_TARGET_CONFLICT', null), translate))
    .toContain('Cannot calculate: conflicting budget targets');
});
