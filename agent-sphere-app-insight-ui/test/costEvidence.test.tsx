/** @jest-environment jsdom */

jest.mock('@ant-design/plots', () => ({ Line: () => null }));
jest.mock('@umijs/max', () => ({
  request: jest.fn(),
  useNavigate: () => () => {},
  useModel: () => ({ getToken: () => 'reviewer' }),
  useIntl: () => ({
    formatMessage: ({ id }, values = {}) => {
      const messages = require('@/locales/zh-CN').default;
      return (messages[id] ?? id).replace(/\{(\w+)\}/g, (_, key) => values[key]);
    },
  }),
}));

import { fireEvent, render, screen, within } from '@testing-library/react';
import { request } from '@umijs/max';
import { ReportEvidence } from '@/components/MetricEvidence';
import { PeriodProvider } from '@/context/PeriodContext';
import MetricsPage from '@/pages/metrics';

const period = '2026-11';
const asOf = '2026-11-01';
const release = { id: 13, version: '2026-11-v1', asOf };
const margin = {
  id: 45, period, asOf, datasetVersionId: 13, packCode: 'manufacturing',
  metricCode: 'GROSS_MARGIN', metricVersion: '1.0.0', scopeType: 'ALL',
  status: 'COMPUTED', value: 0.225626, unit: 'RATIO', numerator: 13855, denominator: 61407,
  formulaSnapshot: 'ratio(metric(SALES_REVENUE) - metric(DIRECT_COST), metric(SALES_REVENUE))',
  basis: {
    rowCount: 8, sourceVersionIds: { cost: 12, sales: 11 },
    source: { fileName: 'sales.xlsx', sheetName: 'Orders' },
    inputs: {
      material_cost: 33296, labor_cost: 3810, manufacturing_overhead: 10446,
      'metric(DIRECT_COST)': 47552, 'metric(SALES_REVENUE)': 61407,
      gross_gmv: 71890, refund_amount: 2500,
    },
  },
};
const ledger = {
  period, asOf, resultId: 45, datasetVersionId: 13, costVersionId: 12,
  source: { fileName: 'factory.xlsx', sheetName: 'Factory' },
  total: 7, page: 1, size: 20,
  rows: [
    ...Array.from({ length: 6 }, (_, i) => ({ rowNo: i + 3, productCode: `Part-${i}`,
      materialCost: 4500, laborCost: 500, manufacturingOverhead: 1500 })),
    { rowNo: 9, productCode: 'Part-6', materialCost: 6296, laborCost: 810, manufacturingOverhead: 1446 },
  ],
};

beforeAll(() => {
  window.MessageChannel = class {
    port1 = { onmessage: undefined };
    port2 = { postMessage: () => setTimeout(() => this.port1.onmessage?.(), 0) };
  };
  window.ResizeObserver = class { observe() {} unobserve() {} disconnect() {} };
  window.matchMedia = () => ({ matches: false, addListener() {}, removeListener() {}, addEventListener() {}, removeEventListener() {} });
  const compute = window.getComputedStyle;
  window.getComputedStyle = (element) => compute(element);
});

it('runs gross margin on the reviewed month and reveals only the original cost worksheet on demand', async () => {
  request.mockImplementation(async (url, options) => {
    if (url.endsWith('/datasets/periods')) return { data: { periods: [period], latest: period,
      items: [{ period, asOf, datasetVersionId: 13, versions: [release] }] } };
    if (url.endsWith('/pack-metrics/definitions')) return { data: [{
      code: 'GROSS_MARGIN', name: '毛利率', unit: 'RATIO', version: '1.0.0', formula: margin.formulaSnapshot,
    }] };
    if (url.endsWith('/pack-metrics/GROSS_MARGIN/execute') && options.params.datasetVersionId === 13
        && options.params.period === period) return { data: margin };
    if (url.endsWith('/pack-metrics/results/45')) return { data: margin };
    if (url.endsWith('/pack-metrics/results/45/cost-rows')) return { data: ledger };
    if (url.endsWith('/state')) return { data: { available: true } };
    if (url.endsWith('/series')) return { data: { points: [] } };
    return { data: [] };
  });
  render(<PeriodProvider><MetricsPage /></PeriodProvider>);
  fireEvent.click(await screen.findByText('毛利率'));
  const drawer = within(await screen.findByRole('dialog'));
  fireEvent.click(await drawer.findByRole('button', { name: /执\s*行/ }));
  expect((await screen.findAllByText('22.56%')).length).toBeGreaterThan(0);
  expect(await screen.findByText('营业收入（去税取整）: 61,407 元')).toBeTruthy();
  expect(screen.getByText('直接成本: 47,552 元')).toBeTruthy();
  expect(screen.getByText('材料成本: 33,296 元')).toBeTruthy();
  expect(screen.getByText('人工成本: 3,810 元')).toBeTruthy();
  expect(screen.getByText('制造费用: 10,446 元')).toBeTruthy();
  expect(screen.getByText('#11')).toBeTruthy();
  expect(screen.getByText('#12')).toBeTruthy();
  expect(screen.getByText('sales.xlsx')).toBeTruthy();
  expect(screen.queryByText('Part-6')).toBeNull();
  fireEvent.click(drawer.getByRole('button', { name: '查看料工费明细' }));
  expect(await screen.findByText('Part-6')).toBeTruthy();
  expect(screen.getByText(/factory.xlsx.*Factory/)).toBeTruthy();
  expect(screen.getByText('9')).toBeTruthy();
  expect(screen.getByText('6,296')).toBeTruthy();
  expect(screen.getByText('810')).toBeTruthy();
  expect(screen.getByText('1,446')).toBeTruthy();
});

it.each([
  ['denied', /没有查看制造成本明细的权限/],
  ['mismatched', /版本、范围或口径与结果不符/],
])('keeps the saved report amounts but withholds %s detail rows', async (scenario, expected) => {
  const direct = {
    ...margin, metricCode: 'DIRECT_COST', unit: 'CNY', value: 47552, id: 44,
    formulaSnapshot: 'sum(material_cost) + sum(labor_cost) + sum(manufacturing_overhead)',
    numerator: null, denominator: null,
    basis: { ...margin.basis, source: ledger.source, rowCount: 7,
      inputs: { material_cost: 33296, labor_cost: 3810, manufacturing_overhead: 10446 } },
  };
  request.mockImplementation(async (url) => {
    if (url.endsWith('/pack-metrics/results/44')) return { data: direct };
    if (url.endsWith('/pack-metrics/results/44/cost-rows')) {
      if (scenario === 'denied') throw { response: { status: 403 } };
      return { data: { ...ledger, resultId: 44, costVersionId: 14 } };
    }
    throw new Error('Unexpected request');
  });
  render(<ReportEvidence body={JSON.stringify({ metrics: [{ code: 'DIRECT_COST', resultId: 44 }] })} />);
  fireEvent.click(await screen.findByRole('button', { name: /DIRECT_COST.*#44/ }));
  expect(await screen.findByText('47,552 CNY')).toBeTruthy();
  fireEvent.click(screen.getByRole('button', { name: '查看料工费明细' }));
  expect(await screen.findByText(expected)).toBeTruthy();
  expect(screen.queryByText('Part-6')).toBeNull();
  expect(screen.getByText('47,552 CNY')).toBeTruthy();
});
