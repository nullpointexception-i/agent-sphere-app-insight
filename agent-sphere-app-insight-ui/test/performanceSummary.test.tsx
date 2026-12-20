/** @jest-environment jsdom */
import { fireEvent, render, screen } from '@testing-library/react';
import messages from '@/locales/en-US';
import type {
  PackMetricDefinition,
  PackMetricResult,
} from '@/services/insight';

jest.mock('@umijs/max', () => ({
  useIntl: () => ({
    locale: 'en-US',
    formatMessage: ({ id }: { id: string }, values?: Record<string, unknown>) => {
      const text = String(messages[id as keyof typeof messages] ?? id);
      return text.replace(/\{(\w+)\}/g, (_, key) => String(values?.[key] ?? `{${key}}`));
    },
  }),
}));

const { MetricPerformanceSummary } = require('@/components/MetricPerformanceSummary');

const definition = (code: string, name: string, unit = 'CNY'): PackMetricDefinition => ({
  code,
  name,
  unit,
  aggregation: unit === 'RATIO' ? 'RATIO' : 'SUM',
  formula: 'formula',
  grain: 'enterprise_month',
  timeBasis: 'business_month',
  kind: 'REGISTERED',
  department: 'Finance',
  version: '1.0.0',
});

const result = (
  code: string,
  value: number | null,
  overrides: Partial<PackMetricResult> = {},
): PackMetricResult => ({
  id: code.length,
  packCode: 'manufacturing',
  metricCode: code,
  metricVersion: '1.0.0',
  datasetVersionId: 7,
  period: '2026-11',
  asOf: '2026-11-30',
  scopeType: 'ALL',
  scopeKey: null,
  value,
  unit: code.includes('RATE') || code === 'GROSS_MARGIN' ? 'RATIO' : 'CNY',
  status: value == null ? 'NOT_CALCULABLE' : 'COMPUTED',
  reason: null,
  formulaSnapshot: 'formula',
  basis: null,
  ...overrides,
});

const t = (id: string, values?: Record<string, string | number>) => {
  const text = String(messages[id as keyof typeof messages] ?? id);
  return text.replace(/\{(\w+)\}/g, (_, key) => String(values?.[key] ?? `{${key}}`));
};

const metricMap = (items: PackMetricResult[]) =>
  Object.fromEntries(items.map((item) => [item.metricCode, item]));

beforeAll(() => {
  window.matchMedia = () => ({
    matches: false,
    media: '',
    onchange: null,
    addListener() {},
    removeListener() {},
    addEventListener() {},
    removeEventListener() {},
    dispatchEvent: () => true,
  });
  window.ResizeObserver = class {
    observe() {}
    unobserve() {}
    disconnect() {}
  };
});

test('shows four core cards, a reconciled breakdown, and formal target attention from the metric entry', () => {
  const definitions = [
    definition('SALES_REVENUE', 'Operating revenue'),
    definition('OPERATING_PROFIT', 'Operating profit'),
    definition('GROSS_MARGIN', 'Gross margin', 'RATIO'),
    definition('EXPENSE_RATE', 'Expense rate', 'RATIO'),
    definition('DIRECT_COST', 'Direct costs'),
    definition('VARIABLE_COST', 'Variable costs'),
  ];
  const current = metricMap([
    result('SALES_REVENUE', 61407),
    result('OPERATING_PROFIT', 3684, {
      basis: { rowCount: 10, inputs: { management_expense: 2671 } },
    }),
    result('GROSS_MARGIN', 0.2256),
    result('EXPENSE_RATE', 0.1221),
    result('DIRECT_COST', 47552),
    result('VARIABLE_COST', 7500),
    result('SALES_REVENUE_ATTAINMENT', 0, {
      numerator: 0,
      denominator: 65000,
      unit: 'RATIO',
    }),
  ]);
  const previous = metricMap([result('SALES_REVENUE', 60000)]);
  const onOpen = jest.fn();

  render(
    <MetricPerformanceSummary
      period="2026-11"
      definitions={definitions}
      current={current}
      previous={previous}
      onOpen={onOpen}
      t={t}
    />,
  );

  expect(screen.getByText('Performance summary')).toBeTruthy();
  expect(screen.getAllByText('61,407 CNY').length).toBeGreaterThan(0);
  expect(screen.getAllByText('3,684 CNY').length).toBeGreaterThan(0);
  expect(screen.getByText('22.56%')).toBeTruthy();
  expect(screen.getByText('12.21%')).toBeTruthy();
  expect(screen.getByText('The breakdown reconciles.')).toBeTruthy();
  expect(screen.getByText('Actual is zero')).toBeTruthy();

  fireEvent.click(screen.getAllByText('View evidence')[0]);
  expect(onOpen).toHaveBeenCalled();
});

test('shows a missing budget target without changing the real zero distinction', () => {
  const definitions = [
    definition('SALES_REVENUE', 'Operating revenue'),
    definition('OPERATING_PROFIT', 'Operating profit'),
    definition('GROSS_MARGIN', 'Gross margin', 'RATIO'),
    definition('EXPENSE_RATE', 'Expense rate', 'RATIO'),
  ];
  const current = metricMap([
    result('SALES_REVENUE', 0),
    result('SALES_REVENUE_ATTAINMENT', null, {
      reason: 'BUDGET_TARGET_MISSING',
      status: 'MISSING_INPUT',
      unit: 'RATIO',
    }),
  ]);

  render(
    <MetricPerformanceSummary
      period="2026-11"
      definitions={definitions}
      current={current}
      previous={}
      onOpen={jest.fn()}
      t={t}
    />,
  );

  expect(screen.getAllByText('0 CNY').length).toBeGreaterThan(0);
  expect(screen.getByText('Missing input: this budget target is absent')).toBeTruthy();
  expect(screen.queryByText('Actual is zero')).toBeNull();
});
