import {
  filterMetricDefinitions,
  getMetricCategories,
  getStaleMetricFavorites,
  getTrendPeriods,
  type MetricFilterOptions,
} from '@/pages/metricsModel';
import type {
  MetricGoal,
  PackMetricDefinition,
  PackMetricResult,
} from '@/services/insight';

const definitions: PackMetricDefinition[] = [
  {
    code: 'REVENUE',
    name: 'Revenue',
    unit: 'CNY',
    aggregation: 'SUM',
    formula: 'sum(gross_gmv)',
    grain: 'order',
    timeBasis: 'month',
    kind: 'REGISTERED',
    department: 'Sales',
    definition: 'Tax-inclusive revenue',
    limitations: null,
    tags: ['sales', 'core'],
    version: '1.0.0',
  },
  {
    code: 'REFUND_RATE',
    name: 'Refund rate',
    unit: 'RATIO',
    aggregation: 'RATIO',
    formula: 'ratio(refund_amount, gross_gmv)',
    grain: 'order',
    timeBasis: 'month',
    kind: 'REGISTERED',
    department: 'Sales',
    definition: 'Refunds divided by gross GMV',
    limitations: null,
    tags: ['sales'],
    version: '1.0.0',
  },
];

const result = (code: string, value: number): PackMetricResult => ({
  id: code === 'REVENUE' ? 11 : 12,
  metricCode: code,
  metricVersion: '1.0.0',
  datasetVersionId: 7,
  period: '2026-11',
  asOf: '2026-11-30',
  scopeType: 'ALL',
  scopeKey: null,
  value,
  unit: code === 'REVENUE' ? 'CNY' : 'RATIO',
  status: 'COMPUTED',
  packCode: 'manufacturing',
  formulaSnapshot: null,
  basis: null,
  reason: null,
});

const options = (overrides: Partial<MetricFilterOptions> = {}): MetricFilterOptions => ({
  query: '',
  department: '',
  category: '',
  mode: 'all',
  favorites: new Set(),
  results: {},
  goals: [],
  ...overrides,
});

test('filters by category, favorites, and approved below-target goals', () => {
  const goals: MetricGoal[] = [{
    id: 1,
    metricCode: 'REVENUE',
    period: '2026-11',
    department: null,
    targetValue: 200,
    unit: 'CNY',
    source: 'approved plan',
    status: 'APPROVED',
  }];
  const results = {
    REVENUE: result('REVENUE', 100),
    REFUND_RATE: result('REFUND_RATE', 0.02),
  };

  expect(getMetricCategories(definitions)).toEqual(['core', 'sales']);
  expect(filterMetricDefinitions(definitions, options({ category: 'core', results })))
    .toEqual([definitions[0]]);
  expect(filterMetricDefinitions(definitions, options({
    mode: 'favorite',
    favorites: new Set(['REFUND_RATE']),
    results,
  }))).toEqual([definitions[1]]);
  expect(filterMetricDefinitions(definitions, options({
    mode: 'belowGoal',
    goals,
    results,
  }))).toEqual([definitions[0]]);
});

test('below-target results need one matching approved company target for the business month', () => {
  const goal: MetricGoal = {
    id: 1, metricCode: 'REVENUE', period: '2026-11',
    targetValue: 200, unit: 'CNY', status: 'APPROVED',
  };
  for (const goals of [
    [{ ...goal, period: '2026-10' }],
    [{ ...goal, department: 'Sales' }],
    [{ ...goal, unit: 'RATIO' }],
    [{ ...goal, status: 'DRAFT' }],
    [goal, { ...goal, id: 2, targetValue: 90 }],
  ]) {
    expect(filterMetricDefinitions(definitions, options({
      mode: 'belowGoal', goals, results: { REVENUE: result('REVENUE', 100) },
    }))).toEqual([]);
  }
});

test('keeps missing results out of the filter but includes a real zero below target', () => {
  const goals: MetricGoal[] = [{
    id: 2,
    metricCode: 'REVENUE',
    period: '2026-11',
    department: null,
    targetValue: 200,
    unit: 'CNY',
    source: 'approved plan',
    status: 'APPROVED',
  }];
  expect(filterMetricDefinitions(definitions, options({ mode: 'belowGoal', goals })))
    .toEqual([]);
  expect(filterMetricDefinitions(definitions, options({
    mode: 'belowGoal',
    goals,
    results: { REVENUE: result('REVENUE', 0) },
  }))).toEqual([definitions[0]]);
});

test('reports legacy favorites without remapping them to a new definition', () => {
  expect(
    getStaleMetricFavorites(
      ['REV', 'SALES_REVENUE'],
      [...definitions, { ...definitions[0], code: 'SALES_REVENUE' }],
    ),
  ).toEqual(['REV']);
});

  expect(getTrendPeriods('2026-11', 3)).toEqual(['2026-09', '2026-10', '2026-11']);
  expect(getTrendPeriods('2026-11', 6)).toEqual([
    '2026-06',
    '2026-07',
    '2026-08',
    '2026-09',
    '2026-10',
    '2026-11',
  ]);
  expect(getTrendPeriods('2026-11', 99)).toHaveLength(12);
});
