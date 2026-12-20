/** @jest-environment jsdom */

jest.mock('@ant-design/plots', () => ({ Line: () => null }));
jest.mock('@umijs/max', () => ({
  request: jest.fn(),
  useNavigate: () => () => {},
  useModel: () => ({ getToken: () => 'reviewer' }),
  useIntl: () => ({
    locale: 'zh-CN',
    formatMessage: ({ id }, values = {}) => {
      const messages = require('@/locales/zh-CN').default;
      return (messages[id] ?? id).replace(/\{(\w+)\}/g, (_, key) => values[key]);
    },
  }),
}));

import { fireEvent, render, screen, within } from '@testing-library/react';
import { request } from '@umijs/max';
import { ReportEvidence } from '@/components/MetricEvidence';
import { WorkbookReview } from '@/components/WorkbookReview';
import { PeriodProvider } from '@/context/PeriodContext';
import MetricsPage from '@/pages/metrics';

const period = '2026-11';
const asOf = '2026-11-01';
const profit = {
  id: 41, metricCode: 'OPERATING_PROFIT', period, asOf, datasetVersionId: 13, packCode: 'manufacturing',
  metricVersion: '1.0.0', scopeType: 'ALL', status: 'COMPUTED', value: 3684, unit: 'CNY',
  formulaSnapshot: 'metric(SALES_REVENUE) - metric(DIRECT_COST) - metric(VARIABLE_COST) - sum(management_expense)',
  basis: {
    rowCount: 27, sourceVersionIds: { sales: 9, cost: 10, expense: 11, after_sales: 12 },
    inputs: {
      'metric(SALES_REVENUE)': 61407, 'metric(DIRECT_COST)': 47552, 'metric(VARIABLE_COST)': 7500,
      management_expense: 2671, platform_fee: 1800, promotion_fee: 2000, logistics_fee: 1000,
      packaging_fee: 600, selling_expense: 1500, after_sales_expense: 600, after_sales_fee: 630,
      after_sales_difference: -30,
    },
  },
};
const ledger = {
  resultId: 41, period, asOf, datasetVersionId: 13, sourceVersionId: 11,
  source: { fileName: 'expenses.xlsx', sheetName: 'Ledger' },
  component: 'after_sales_expense', total: 2, page: 1, size: 20,
  rows: [{ rowNo: 8, subject: '售后费用', type: '可变', amount: 100 },
         { rowNo: 9, subject: '售后费用', type: '可变', amount: 500 }],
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

it.each([
  ['expense', ['费用金额', '费用科目', '科目类型'], { expense_amount: 1, expense_subject: 2, expense_type: 3 }, 'expense_amount', 10571],
  ['after_sales', ['工单编号', '售后费用'], { service_no: 1, after_sales_fee: 2 }, 'after_sales_fee', 600],
])('confirms the reviewed %s mapping and amount, not a sales summary', async (tableType, headers, columns, fee, amount) => {
  const mapping = { tableType, sheet: 'Ledger', headerRow: 2, columns, units: { [fee]: 'CNY' }, layout: 'layout' };
  const monthly = { period, rowCount: 2, sourceRows: [3, 4] };
  const file = new File([], 'ledger.xlsx');
  const decision = jest.fn();
  request.mockImplementation(async (url, options) => {
    if (url.endsWith('/datasets/import/preview') && options.data.get('period') === period) return { data: {
      fileName: file.name, sheets: [{ name: 'Ledger', headers, columns: [] }],
      sales: { mapping, suggested: true, issues: [], sheetNames: ['Ledger'], businessDate: {
        source: 'IMPORT_PERIOD', periods: [monthly], issues: [],
      } },
      financeSummaries: [{ ...monthly, amount }],
    } };
    throw new Error('Unexpected request');
  });
  render(<WorkbookReview token="reviewer" file={file} period={period} onDecision={decision} />);
  expect(await screen.findByText(new RegExp(`2026-11.*${amount} 元`))).toBeTruthy();
  expect(screen.getByText(tableType === 'expense' ? '费用科目' : '售后费用')).toBeTruthy();
  expect(screen.queryByText('含税 GMV')).toBeNull();
  expect(decision).toHaveBeenLastCalledWith(mapping);
});

it('shows the income breakdown and follows a service difference to the selected expense rows', async () => {
  request.mockImplementation(async (url, options) => {
    if (url.endsWith('/datasets/periods')) return { data: { periods: [period], latest: period,
      items: [{ period, asOf, datasetVersionId: 13, versions: [{ id: 13, version: '2026-11-v1', asOf }] }] } };
    if (url.endsWith('/pack-metrics/definitions')) return { data: [{
      code: 'OPERATING_PROFIT', name: '经营利润', unit: 'CNY', version: '1.0.0', formula: profit.formulaSnapshot,
    }] };
    if (url.endsWith('/pack-metrics/OPERATING_PROFIT/execute') && options.params.datasetVersionId === 13
        && options.params.period === period) return { data: profit };
    if (url.endsWith('/pack-metrics/results/41')) return { data: profit };
    if (url.endsWith('/pack-metrics/results/41/expense-rows') && options.params.component === 'after_sales_expense') {
      return { data: ledger };
    }
    if (url.endsWith('/state')) return { data: { available: true } };
    if (url.endsWith('/series')) return { data: { points: [] } };
    return { data: [] };
  });
  render(<PeriodProvider><MetricsPage /></PeriodProvider>);
  fireEvent.click(await screen.findByText('经营利润'));
  fireEvent.click(await screen.findByRole('button', { name: /执\s*行/ }));
  expect(await screen.findByText('收入与利润分解')).toBeTruthy();
  for (const amount of ['61,407 元', '47,552 元', '7,500 元', '2,671 元', '3,684 元', '630 元', '-30 元']) {
    expect(screen.getByText(amount)).toBeTruthy();
  }
  expect(screen.getByText('差额（费用明细 − 售后服务）')).toBeTruthy();
  expect(screen.getByText('#11')).toBeTruthy();
  expect(screen.getByText('#12')).toBeTruthy();
  expect(screen.queryByText('可变')).toBeNull();
  fireEvent.click(screen.getByLabelText('查看售后入账明细'));
  expect(await screen.findByText(/expenses.xlsx.*Ledger/)).toBeTruthy();
  expect(screen.getAllByText('可变')).toHaveLength(2);
  expect(screen.getByText('500 元')).toBeTruthy();
}, 15000);

it.each([
  ['granted', /support.xlsx.*Support/],
  ['denied', /没有查看该类记录的权限/],
  ['new release', /版本、范围或口径与结果不符/],
  ['wrong table', /版本、范围或口径与结果不符/],
])('reopens saved service evidence under current authorization: %s', async (scenario, expected) => {
  request.mockImplementation(async (url, options) => {
    if (url.endsWith('/pack-metrics/results/41')) return { data: profit };
    if (url.endsWith('/pack-metrics/results/41/expense-rows') && options.params.component === 'after_sales_fee') {
      if (scenario === 'denied') throw { response: { status: 403 } };
      return { data: {
        ...ledger, component: 'after_sales_fee', source: { fileName: 'support.xlsx', sheetName: 'Support' },
        datasetVersionId: scenario === 'new release' ? 100 : 13,
        sourceVersionId: scenario === 'wrong table' ? 11 : 12,
        rows: [{ rowNo: 3, serviceNo: 'T-001', amount: 200 }, { rowNo: 4, serviceNo: 'T-002', amount: 430 }],
      } };
    }
    throw new Error('Unexpected request');
  });
  render(<ReportEvidence body={JSON.stringify({ metrics: [{ code: 'OPERATING_PROFIT', resultId: 41 }] })} />);
  fireEvent.click(await screen.findByRole('button', { name: /OPERATING_PROFIT.*#41/ }));
  const basis = within(await screen.findByRole('dialog'));
  fireEvent.click(await basis.findByRole('button', { name: '查看售后服务明细' }));
  expect(await screen.findByText(expected)).toBeTruthy();
  expect(Boolean(screen.queryByText('T-002'))).toBe(scenario === 'granted');
  expect(screen.getByText('-30 元')).toBeTruthy();
});
