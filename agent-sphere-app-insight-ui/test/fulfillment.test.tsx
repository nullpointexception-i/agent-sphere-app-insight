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

import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { request } from '@umijs/max';
import { LedgerOverviewPanel } from '@/components/ledger/LedgerOverviewPanel';
import { PeriodProvider } from '@/context/PeriodContext';
import DataSourcesPage from '@/pages/datasources';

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
    code: 'ledger-9', name: '库存周转', value: 24.6, unit: '天', expected: '24.60 天',
    detail: null,
  },
  {
    code: 'DUE_LINE_OTIF', name: '按时足量交付率', value: 0.991139, unit: '比例',
    expected: '99.11%', detail: '782 / 790 行达标 · 8 行未达',
  },
])('shows $name from the current ledger overview contract', async (item) => {
  const card = {
    code: item.code, name: item.name, category: 'fulfillment', value: item.value, unit: item.unit,
    status: 'COMPUTED', priorValue: null, target: null, direction: 'U', attainment: null,
    highRisk: false, reason: null, numerator: item.code === 'DUE_LINE_OTIF' ? 782 : null,
    denominator: item.code === 'DUE_LINE_OTIF' ? 790 : null,
  };
  request.mockImplementation(async (url, options) => {
    if (url.endsWith('/ledger/overview')) return {
      data: { period, core: [card], ratios: [] },
    };
    if (url.endsWith('/ledger/series')) return {
      data: { code: String(options.params.code), unit: item.unit, points: [] },
    };
    throw new Error(`Unexpected request: ${url}`);
  });

  render(<LedgerOverviewPanel token="reviewer" period={period} />);

  expect(await screen.findByText(item.name)).toBeTruthy();
  expect(screen.getAllByText(item.expected).length).toBeGreaterThan(0);
  if (item.detail) {
    expect((await screen.findAllByText(item.detail)).length).toBeGreaterThan(0);
  }
});
