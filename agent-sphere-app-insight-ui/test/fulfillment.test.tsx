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

import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { request } from '@umijs/max';
import { PeriodProvider } from '@/context/PeriodContext';
import DataSourcesPage from '@/pages/datasources';
import MetricsPage from '@/pages/metrics';

const period = '2026-11';
const stock = {
  tableType: 'inventory', sheet: 'Stock', headerRow: 2, layout: 'stock-layout',
  columns: { opening_inventory: 3, closing_inventory: 2 },
  units: { opening_inventory: 'WAN_CNY', closing_inventory: 'FEN' },
};
const picks = {
  tableType: 'picking', sheet: 'Dispatch', headerRow: 2, layout: 'picks-layout',
  columns: { picking_lines: 2, picking_error_lines: 3 }, units: {},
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

function preview(inventory: boolean) {
  const mapping = inventory ? stock : picks;
  const headers = inventory ? ['类别', '期末存货（分）', '期初存货（万元）'] : ['周次', '总拣货行数', '错误行数'];
  const sourceRows = inventory ? [3] : [3, 4, 5, 6];
  const month = { period, sourceRows, rowCount: sourceRows.length };
  const totals = inventory ? { opening_inventory: 36000, closing_inventory: 42000 }
    : { picking_lines: 790, picking_error_lines: 7 };
  return {
    sheets: [{ name: mapping.sheet, headers, columns: [] }],
    sales: {
      mapping, suggested: true, reused: false, sheetNames: [mapping.sheet], issues: [], monthlySummaries: [],
      businessDate: { period, periods: [month], source: 'IMPORT_PERIOD', issues: [] },
    },
    fulfillmentSummaries: [{ ...month, totals }],
  };
}

it('reviews balances and counts in their own units before submitting both confirmed mappings', async () => {
  const batches: FormData[] = [];
  request.mockImplementation(async (url, options) => {
    if (url.endsWith('/datasets/import/preview')) {
      return { data: preview(options.data.get('file').name === 'stock.xlsx') };
    }
    if (url.endsWith('/datasets/import/batch')) {
      batches.push(options.data);
      return { data: { id: 48, status: 'SUCCEEDED', files: [], totalFiles: 2, succeededFiles: 2, failedFiles: 0 } };
    }
    if (url.endsWith('/datasets/periods')) return { data: { items: [], periods: [], latest: null } };
    if (url.endsWith('/datasets/default')) return { data: null };
    if (url.endsWith('/datasets/monthly-releases')) return { data: {
      period: null, periods: [], current: null, history: [], candidates: [], tableTypes: ['inventory', 'picking'],
    } };
    return { data: [] };
  });
  const ui = render(<PeriodProvider><DataSourcesPage /></PeriodProvider>);
  fireEvent.change(screen.getByPlaceholderText(/数据期间/), { target: { value: period } });
  fireEvent.change(ui.container.querySelector('input[type=file]'), {
    target: { files: [new File(['one'], 'stock.xlsx'), new File(['two'], 'picks.xlsx')] },
  });
  expect(await screen.findByText(/期初存货 36000 元.*期末存货 42000 元/)).toBeTruthy();
  expect(screen.getByText(/拣货总行数 790.*错误行数 7/)).toBeTruthy();
  expect(screen.getByText(/原行号 3–6/)).toBeTruthy();
  expect(screen.queryByText('含税 GMV')).toBeNull();
  fireEvent.click(screen.getByRole('button', { name: '确认映射并导入' }));
  await waitFor(() => expect(batches).toHaveLength(1));
  expect(batches[0].get('period')).toBe(period);
  expect(JSON.parse(String(batches[0].get('salesMappings')))).toEqual([stock, picks]);
});

it('distinguishes picking lines from money and releases only explicitly selected sources', async () => {
  const stockSource = {
    id: 21, version: 'v1', tableType: 'inventory', batchId: 11, fileId: 20,
    fileName: 'stock.xlsx', sheetName: 'Stock', rowCount: 1, amount: 39000,
    carried: false, rowDelta: null, amountDelta: null,
  };
  const pickSource = {
    ...stockSource, id: 22, tableType: 'picking', batchId: 12, fileId: 23,
    fileName: 'picks.xlsx', sheetName: 'Dispatch', rowCount: 4, amount: 790,
  };
  const candidates = [stockSource, pickSource];
  const requests = [];
  request.mockImplementation(async (url, options) => {
    if (url.endsWith('/datasets/periods')) return { data: { items: [], periods: [], latest: null } };
    if (url.endsWith('/datasets/default')) return { data: null };
    if (url.endsWith('/datasets/versions')) return { data: candidates.map((c) => ({
      ...c, status: 'RELEASED', asOf: '2026-11-01',
    })) };
    if (url.endsWith('/datasets/monthly-releases')) {
      if (options.method === 'POST') {
        requests.push(options.data);
        return { data: { period, version: '2026-11-v1', datasetVersionId: 24,
          baseVersionId: 0, sources: [pickSource], missing: ['inventory'] } };
      }
      return { data: { period, periods: [period], current: null, history: [], candidates,
        tableTypes: ['inventory', 'picking'] } };
    }
    return { data: [] };
  });
  render(<PeriodProvider><DataSourcesPage /></PeriodProvider>);
  expect(await screen.findByText('1 行 · 平均存货 39000 元')).toBeTruthy();
  expect(screen.getByText('4 条明细 · 拣货 790 行')).toBeTruthy();
  expect(screen.getAllByText('请在月度数据组合中核对并发布')).toHaveLength(2);
  fireEvent.click(screen.getByRole('checkbox', { name: '选择仓储拣货 v1 #22' }));
  expect(screen.getByText('本次缺失：存货库存')).toBeTruthy();
  fireEvent.click(screen.getByRole('button', { name: '确认发布本月组合' }));
  await waitFor(() => expect(requests).toEqual([{ period, baseVersionId: 0, ids: [22], carryIds: [] }]));
});

it.each([
  {
    code: 'INVENTORY_TURNOVER_DAYS', name: '库存周转天数', value: 24.6, unit: 'DAY',
    formula: 'ratio((sum(opening_inventory) + sum(closing_inventory)) * daysInMonth() / 2, metric(DIRECT_COST), 1)',
    inputs: { opening_inventory: 36000, closing_inventory: 42000, average_inventory: 39000,
      month_days: 30, 'metric(DIRECT_COST)': 47552 },
    rowCount: 8, expected: '24.6 天', evidence: ['期初存货: 36,000 元', '期末存货: 42,000 元',
      '平均存货: 39,000 元', '业务月自然日数: 30 天', '直接成本: 47,552 元'],
  },
  {
    code: 'PICKING_ACCURACY', name: '拣货准确率', value: 0.991139, unit: 'RATIO',
    formula: 'ratio(sum(picking_lines) - sum(picking_error_lines), sum(picking_lines))',
    inputs: { picking_lines: 790, picking_error_lines: 7 },
    rowCount: 4, expected: '99.11%', evidence: ['拣货总行数: 790 行', '错误行数: 7 行'],
  },
])('shows $code and its saved inputs for the selected release', async (item) => {
  const asOf = '2026-11-01';
  const release = { id: 24, asOf, version: '2026-11-v1' };
  const result = {
    id: 72, period, asOf, datasetVersionId: 24, packCode: 'manufacturing', metricCode: item.code,
    metricVersion: '1.0.0', scopeType: 'ALL', status: 'COMPUTED', unit: item.unit, value: item.value,
    formulaSnapshot: item.formula, basis: { rowCount: item.rowCount, inputs: item.inputs,
      sourceVersionIds: { inventory: 21, picking: 22, cost: 23 } },
  };
  request.mockImplementation(async (url, options) => {
    if (url.endsWith('/datasets/periods')) return { data: { periods: [period], latest: period,
      items: [{ period, asOf, datasetVersionId: 24, versions: [release] }] } };
    if (url.endsWith('/pack-metrics/definitions')) return { data: [{
      code: item.code, name: item.name, unit: item.unit, version: '1.0.0', formula: item.formula,
    }] };
    if (url.endsWith(`/pack-metrics/${item.code}/execute`) && options.params.period === period &&
        options.params.datasetVersionId === release.id) return { data: result };
    if (url.endsWith('/pack-metrics/results/72')) return { data: result };
    if (url.endsWith('/state')) return { data: { available: true } };
    if (url.endsWith('/series')) return { data: { points: [] } };
    return { data: [] };
  });
  render(<PeriodProvider><MetricsPage /></PeriodProvider>);
  fireEvent.click(await screen.findByText(item.name));
  const drawer = within(await screen.findByRole('dialog'));
  fireEvent.click(await drawer.findByRole('button', { name: /执\s*行/ }));
  expect((await screen.findAllByText(item.expected)).length).toBeGreaterThan(0);
  for (const input of item.evidence) expect(await screen.findByText(input)).toBeTruthy();
  expect(screen.getByText('存货库存')).toBeTruthy();
  expect(screen.getByText('仓储拣货')).toBeTruthy();
  for (const id of ['#21', '#22', '#23']) expect(screen.getAllByText(id)).toHaveLength(1);
  expect(screen.queryByRole('button', { name: '查看料工费明细' })).toBeNull();
});
