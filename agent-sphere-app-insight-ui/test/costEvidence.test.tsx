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
import { LedgerTopicsPanel } from '@/components/ledger/LedgerTopicsPanel';
import { ReportEvidence } from '@/components/MetricEvidence';

const period = '2026-11';
const asOf = '2026-11-01';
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

it('opens gross margin with its formula and the original cost worksheet rows', async () => {
  const costTopic = {
    key: 'profit',
    name: '利润表现',
    kpis: [{
      code: 'GROSS_MARGIN', name: '毛利率', value: 0.225626, unit: '比例', status: 'COMPUTED',
      priorValue: 0.2, direction: 'U', drill: 'cost-detail', basisKind: null,
      basisA: null, basisB: null, basisName: null, basisC: null,
    }],
    minis: [],
    charts: [],
  };
  const drill = {
    key: 'cost-detail',
    title: '毛利率计算依据',
    formula: '毛利率 = (营业收入 − 直接成本) ÷ 营业收入',
    columns: ['产品编号', '产品', '来源', '材料成本_元', '人工成本_元', '制造费用_元'],
    rows: [
      { 产品编号: 'Part-5', 产品: '执行器', 来源: 'factory.xlsx / Factory', 材料成本_元: '4500', 人工成本_元: '500', 制造费用_元: '1500' },
      { 产品编号: 'Part-6', 产品: '控制器', 来源: 'factory.xlsx / Factory', 材料成本_元: '6296', 人工成本_元: '810', 制造费用_元: '1446' },
    ],
    rowCount: 2,
  };
  request.mockImplementation(async (url) => {
    if (url.endsWith('/ledger/topics')) return { data: [costTopic] };
    if (url.endsWith('/metric-goals')) return { data: [] };
    if (url.endsWith('/ledger/drill/cost-detail')) return { data: drill };
    throw new Error(`Unexpected request: ${url}`);
  });

  render(<LedgerTopicsPanel token="reviewer" period={period} />);
  fireEvent.click(await screen.findByText('毛利率'));

  const dialog = within(await screen.findByRole('dialog'));
  expect(dialog.getByText(drill.formula)).toBeTruthy();
  expect(dialog.getAllByText('factory.xlsx / Factory')).toHaveLength(2);
  expect(dialog.getByText('Part-6')).toBeTruthy();
  expect(dialog.getByText('6,296.00')).toBeTruthy();
  expect(dialog.getByText('810.00')).toBeTruthy();
  expect(dialog.getByText('1,446.00')).toBeTruthy();
  expect(dialog.getByText('共 2 条记录')).toBeTruthy();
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
