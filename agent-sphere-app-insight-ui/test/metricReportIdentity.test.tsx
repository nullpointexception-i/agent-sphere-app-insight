/** @jest-environment jsdom */
import { act, fireEvent, render, screen, within } from '@testing-library/react';
import messages from '@/locales/en-US';
import type { PackMetricResult } from '@/services/insight';

const month = '2026-10';
const checked = {
  id: 41,
  metricCode: 'REV',
  metricVersion: '1.0.0',
  datasetVersionId: 7,
  period: month,
  asOf: '2026-10-31',
  scopeType: 'ALL',
  value: 123,
  unit: 'CNY',
  status: 'COMPUTED',
  packCode: 'manufacturing',
  formulaSnapshot: 'sum(net_revenue)',
  basis: { rowCount: 2, inputs: { net_revenue: 123 } },
};
const corrected = { ...checked, id: 42, datasetVersionId: 8, value: 987 };
const choices = [
  { id: 7, version: 'v-original', asOf: checked.asOf },
  { id: 8, version: 'v-revised', asOf: checked.asOf },
];
const salesInputs = {
  paidRows: 11,
  'countDistinctPaid(order_no)': 10,
  'countDistinctPaid(user_id)': 8,
  'countRepeatBuyers()': 2,
  'countDistinctPaid(product_code)': 7,
};
const buyers = {
  ...checked, id: 51, metricCode: 'REPURCHASE_RATE', unit: 'RATIO',
  value: 0.25, numerator: 2, denominator: 8,
  formulaSnapshot: 'ratio(countRepeatBuyers(), countDistinctPaid(user_id))',
  basis: {
    rowCount: 11, inputs: salesInputs, sourceVersionIds: { sales: 5, cost: 6 },
    source: { fileName: 'sales.xlsx', sheetName: 'Sales' },
  },
};
const skus = {
  ...buyers, id: 52, metricCode: 'SKU_AVG_CONTRIBUTION', unit: 'CNY/SKU',
  value: 9912.86, numerator: 69390, denominator: 7,
  formulaSnapshot: 'ratio(sumPaid(gross_gmv) - sumPaid(refund_amount), countDistinctPaid(product_code), 2)',
  basis: { ...buyers.basis, inputs: { ...salesInputs, gross_gmv: 71890, refund_amount: 2500 } },
};
let salesEnabled = false;
let versions = choices.slice(0, 1);
let performance: PackMetricResult[] = [checked];
let oldReport: Promise<string> | undefined;

jest.mock('@ant-design/plots', () => ({ Line: () => null }));
jest.mock('@umijs/max', () => ({
  useIntl: () => ({
    formatMessage: ({ id }: { id: string }) => messages[id as keyof typeof messages] ?? id,
  }),
  useNavigate: () => () => {},
  useModel: () => ({ getToken: () => 'test' }),
  request: async (url: string, options: { method: string; params?: Record<string, unknown>; data?: Record<string, unknown> }) => {
    if (url.endsWith('/datasets/periods')) {
      return { data: { periods: [month], latest: month, items: [{
        period: month, datasetVersionId: 7, asOf: checked.asOf, versions,
      }] } };
    }
    if (url.endsWith('/pack-metrics/definitions')) {
      if (salesEnabled) return { data: [buyers, skus].map((result) => ({
        code: result.metricCode, unit: result.unit, name: result === buyers ? 'Repeat purchase rate' : 'Average SKU contribution',
        version: result.metricVersion, formula: result.formulaSnapshot,
      })) };
      return { data: [{ code: 'REV', unit: 'CNY', name: 'Revenue', version: '1.0.0', formula: checked.formulaSnapshot }] };
    }
    if (salesEnabled && url.endsWith('/execute') && options.method === 'POST') {
      const data = [buyers, skus].find((item) => url.endsWith(`/pack-metrics/${item.metricCode}/execute`) &&
        item.period === options.params?.period && item.datasetVersionId === options.params?.datasetVersionId);
      if (!data) throw new Error('Missing pinned sales version');
      performance.push(data);
      return { data };
    }
    if (salesEnabled && url.includes('/pack-metrics/results/')) {
      return { data: performance.find((item) => url.endsWith(`/${item.id}`)) };
    }
    if (url.endsWith('/pack-metrics/performance')) {
      return { data: performance.filter((result) => result.datasetVersionId === options.params?.datasetVersionId && result.period === options.params?.period) };
    }
    if (url.endsWith('/pack-metrics/results/41')) return { data: checked };
    if (url.endsWith('/pack-metrics/results/42')) return { data: corrected };
    if (oldReport) {
      const rows = [
        { id: 30, period: month, scope: 'ALL', jsonBody: '{"metrics":[{"code":"REV","value":13}]}' },
        { id: 31, period: month, scope: 'ALL', jsonBody: '{"metrics":[{"code":"REV","resultId":41}]}' },
      ];
      if (url.endsWith('/reports')) return { data: rows };
      if (url.endsWith('/reports/30')) return { data: rows[0] };
      if (url.endsWith('/reports/31')) return { data: rows[1] };
    }
    if (url.endsWith('/reports/30/html')) return oldReport;
    if (url.endsWith('/reports/31/html')) return '<p>REV 123 CNY · #41</p>';
    if (url.endsWith('/state')) return { data: { available: true } };
    if (url.endsWith('/series')) return { data: { points: [] } };
    return { data: [] };
  },
}));

const { PeriodProvider } = require('@/context/PeriodContext');
const { default: MetricsPage } = require('@/pages/metrics');
const { default: ReportsPage } = require('@/pages/reports');

beforeAll(() => {
  Object.assign(global, {
    MessageChannel: class {
      port1 = { onmessage: () => {} };
      port2 = { postMessage: () => setTimeout(() => this.port1.onmessage(), 0) };
    },
  });
  window.matchMedia = (query) => ({
    matches: false, media: query, onchange: null, addListener() {}, removeListener() {},
    addEventListener() {}, removeEventListener() {}, dispatchEvent: () => true,
  });
  global.ResizeObserver = class { observe() {} unobserve() {} disconnect() {} };
  const getStyle = window.getComputedStyle;
  window.getComputedStyle = (element) => getStyle(element);
});

beforeEach(() => {
  salesEnabled = false;
  versions = choices.slice(0, 1);
  performance = [checked];
  oldReport = undefined;
});

it('runs the chosen sales month from performance and explains distinct paid orders without exposing buyer IDs', async () => {
  salesEnabled = true;
  performance = [];
  render(<PeriodProvider><MetricsPage /></PeriodProvider>);
  fireEvent.click(await screen.findByText('Repeat purchase rate'));
  const drawer = within(await screen.findByRole('dialog'));
  fireEvent.click(await drawer.findByRole('button', { name: 'Run' }));
  expect((await screen.findAllByText('25.00%')).length).toBeGreaterThan(0);
  expect(await screen.findByText('sales.xlsx')).toBeTruthy();
  expect(screen.getByText('Sales details')).toBeTruthy();
  expect(screen.getByText('#5')).toBeTruthy();
  expect(screen.getByText('#7')).toBeTruthy();
  expect(screen.getByText('Sales')).toBeTruthy();
  for (const input of ['Paid lines: 11', 'Distinct paid orders: 10', 'Paying users: 8', 'Repeat buyers: 2', 'Distinct sold SKUs: 7']) {
    expect(screen.getByText(input)).toBeTruthy();
  }
  expect(screen.getByText(/at least two distinct paid orders/i)).toBeTruthy();
  expect(screen.getByText('Numerator')).toBeTruthy();
  expect(screen.getByText('Denominator')).toBeTruthy();
});

it('shows net GMV per sold SKU, not profit, with a verifiable denominator', async () => {
  salesEnabled = true;
  performance = [skus];
  render(<PeriodProvider><MetricsPage /></PeriodProvider>);
  expect(await screen.findByText('9,912.86 CNY/SKU')).toBeTruthy();
  fireEvent.click(screen.getByText('Average SKU contribution'));
  expect(await screen.findByText(/not profit/i)).toBeTruthy();
  expect(screen.getByText(/listed but unsold/i)).toBeTruthy();
  expect(screen.getByText('Tax-inclusive GMV: 71890')).toBeTruthy();
  expect(screen.getByText('Refunds: 2500')).toBeTruthy();
  expect(screen.getByText('69390')).toBeTruthy();
  expect(screen.getByText('7')).toBeTruthy();
  expect(screen.getByText('Distinct sold SKUs: 7')).toBeTruthy();
});

it('distinguishes missing identifiers from a computed zero and a zero divisor', async () => {
  salesEnabled = true;
  performance = [
    { ...buyers, value: null, status: 'MISSING_INPUT', reason: 'countDistinctPaid(user_id)' },
    { ...skus, value: null, status: 'NOT_CALCULABLE', reason: 'ZERO_DENOMINATOR' },
  ];
  const app = render(<PeriodProvider><MetricsPage /></PeriodProvider>);
  expect(await screen.findByText('Missing input: User ID')).toBeTruthy();
  expect(screen.getByText('Cannot calculate: zero denominator')).toBeTruthy();
  expect(screen.queryByText('0.00%')).toBeNull();
  app.unmount();
  performance = [{ ...buyers, value: 0 }, { ...skus, value: 0 }];
  render(<PeriodProvider><MetricsPage /></PeriodProvider>);
  expect(await screen.findByText('0.00%')).toBeTruthy();
  expect(screen.getByText('0.00 CNY/SKU')).toBeTruthy();
});

it('does not show an amount from a different cutoff as a company metric', async () => {
  performance = [{ ...checked, asOf: '2026-10-15', value: 389 }];
  render(<PeriodProvider><MetricsPage /></PeriodProvider>);
  expect(await screen.findByText(/The period, cutoff, version/)).toBeTruthy();
  expect(screen.queryByText('389 CNY')).toBeNull();
});

it('does not mix an old report response into the newly opened snapshot', async () => {
  let complete: (html: string) => void;
  oldReport = new Promise<string>((resolve) => { complete = resolve; });
  render(<PeriodProvider><ReportsPage /></PeriodProvider>);
  const history = within(await screen.findByRole('region', { name: 'Report history' }));
  const view = await history.findAllByRole('button', { name: 'View' }, { timeout: 5000 });
  expect(view).toHaveLength(2);
  fireEvent.click(view[0]);
  expect(screen.queryByRole('button', { name: /REV.*#/ })).toBeNull();
  fireEvent.click(view[1]);
  const preview = await screen.findByTitle('Report content');
  expect(preview.getAttribute('srcdoc')).toContain('REV 123 CNY');
  await act(async () => { complete('<p>REV 13 CNY</p>'); });
  const dialog = within(screen.getByRole('dialog'));
  expect(dialog.getByTitle('Report content').getAttribute('srcdoc')).toContain('REV 123 CNY');
  expect(dialog.getByRole('button', { name: /REV.*#41/ })).toBeTruthy();
});

it('requires an explicit version when a correction exists and rejects a mismatched period', async () => {
  versions = choices;
  performance = [checked, corrected];
  const app = render(<PeriodProvider><MetricsPage /></PeriodProvider>);
  expect(await screen.findByText('Revenue')).toBeTruthy();
  expect(screen.queryByText('123 CNY')).toBeNull();
  fireEvent.mouseDown(screen.getByRole('combobox', { name: 'Published dataset version' }));
  fireEvent.click(await screen.findByText(/v-revised/));
  expect(await screen.findByText('987 CNY')).toBeTruthy();
  expect(screen.queryByText('123 CNY')).toBeNull();
  app.rerender(<PeriodProvider><ReportsPage /></PeriodProvider>);
  expect(screen.queryByText(/Legacy report builder/)).toBeNull();
  expect(screen.getByText('Chapter outline')).toBeTruthy();
});

it('keeps the reviewed metric entry on the current outline path without the retired builder', async () => {
  const app = render(<PeriodProvider><MetricsPage /></PeriodProvider>);
  expect(await screen.findByText(/123 CNY/)).toBeTruthy();
  fireEvent.click(screen.getByText('Revenue'));
  expect(await screen.findByText('2026-10-31')).toBeTruthy();
  expect(screen.getByText(/net_revenue: 123/)).toBeTruthy();
  expect(screen.getAllByText(/#41/).length).toBeGreaterThan(0);
  app.rerender(<PeriodProvider><ReportsPage /></PeriodProvider>);
  expect(screen.queryByText(/Legacy report builder/)).toBeNull();
  expect(screen.getByText('Chapter outline')).toBeTruthy();
});
