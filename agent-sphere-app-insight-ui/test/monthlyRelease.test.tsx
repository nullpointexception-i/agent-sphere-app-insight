/** @jest-environment jsdom */

jest.mock('@umijs/max', () => ({
  request: jest.fn(),
  useModel: () => ({ getToken: () => 'reviewer' }),
  useIntl: () => ({
    formatMessage: ({ id }, values = {}) => {
      const messages = require('@/locales/zh-CN').default;
      return (messages[id] ?? id).replace(/\{(\w+)\}/g, (_, key) => values[key]);
    },
  }),
}));

import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { request } from '@umijs/max';
import { PeriodProvider } from '@/context/PeriodContext';
import DataSourcesPage from '@/pages/datasources';

const sales = {
  id: 11, tableType: 'sales', version: 's1', rowCount: 2, amount: 100, fileName: 'sales.xlsx',
  fileId: 10, batchId: 7, sheetName: 'Data', carried: false, rowDelta: null, amountDelta: null,
};
const cost = {
  ...sales, id: 12, version: 'c1', tableType: 'cost', rowCount: 7, amount: 875, fileName: 'original.xlsx',
  fileId: 20, batchId: 8, sheetName: 'Ledger',
};
const correction = {
  ...cost, id: 14, version: 'c2', rowCount: 5, amount: 625, fileName: 'corrected.xlsx',
  fileId: 25, batchId: 9, rowDelta: -2, amountDelta: -250,
};
const review = {
  period: '2026-11', periods: ['2026-11'], tableTypes: ['sales', 'cost'], history: [13],
  current: { period: '2026-11', version: '2026-11-v1', datasetVersionId: 13, baseVersionId: 0, sources: [sales, cost], missing: [] },
  candidates: [correction, ...[sales,cost].map((row) => ({...row, carried: true, rowDelta: 0, amountDelta: 0}))],
};

beforeAll(() => {
  window.MessageChannel = class {
    port1 = { onmessage: undefined };
    port2 = { postMessage: () => setTimeout(() => this.port1.onmessage?.(), 0) };
  };
  window.ResizeObserver = class { observe() {} unobserve() {} disconnect() {} };
  window.matchMedia = () => ({matches: false, addListener() {}, removeListener() {}, addEventListener() {}, removeEventListener() {}});
  const compute = window.getComputedStyle;
  window.getComputedStyle = (element) => compute(element);
});

it('does not publish business sources via the generic release table and refreshes after a cost-only release', async () => {
  const sent = [];
  const revised = {
    period: '2026-11', version: '2026-11-v2', datasetVersionId: 15,
    baseVersionId: 13, sources: [correction], missing: ['sales'],
  };
  request.mockImplementation(async (url, options) => {
    if (url.endsWith('/datasets/periods')) return {data: {items: [], periods: [], latest: null}};
    if (url.endsWith('/datasets/default')) return {data: null};
    if (url.endsWith('/datasets/versions')) return { data: [{ ...correction, status: 'RELEASED', asOf: '2026-11-01' }] };
    if (url.endsWith('/datasets/monthly-releases')) {
      if (options.method === 'POST') {
        sent.push(options.data);
        return {data: revised};
      }
      return {data: sent.length ? {...review, current: revised, history: [15,13], candidates: []} : review};
    }
    return {data: []};
  });
  await act(async () => { render(<PeriodProvider><DataSourcesPage /></PeriodProvider>); });
  const select = await screen.findByRole('checkbox', { name: '选择制造成本 c2 #14' });
  expect(screen.getByText('请在月度数据组合中核对并发布')).toBeTruthy();
  fireEvent.click(select);
  fireEvent.click(screen.getByRole('button', {name: '确认发布本月组合'}));
  expect(await screen.findByText('当前组合：2026-11-v2 #15')).toBeTruthy();
  expect(sent).toEqual([{period: '2026-11', baseVersionId: 13, ids: [14], carryIds: []}]);
  expect(screen.getByText('本次缺失：销售明细')).toBeTruthy();
});

it('reviews changes on the Excel page, cancels without writing and sends only explicit choices once', async () => {
  const sent = [];
  let finish;
  request.mockImplementation(async (url, options) => {
    if (url.endsWith('/datasets/periods')) return { data: { items: [], periods: [], latest: null } };
    if (url.endsWith('/datasets/default')) return { data: null };
    if (url.endsWith('/datasets/monthly-releases')) {
      if (options.method === 'POST') {
        sent.push(options.data);
        return new Promise((resolve) => { finish = resolve; });
      }
      return { data: review };
    }
    return { data: [] };
  });
  await act(async () => { render(<PeriodProvider><DataSourcesPage /></PeriodProvider>); });
  const select = await screen.findByRole('checkbox', { name: '选择制造成本 c2 #14' });
  expect(screen.getByText(/-2 行/).textContent).toContain('-250');
  expect(screen.getByText(/corrected.xlsx/).textContent).toContain('Ledger');
  const carry = screen.getByRole('checkbox', { name: '沿用销售明细 s1 #11' });
  expect(carry.checked).toBe(false);
  fireEvent.click(select);
  expect(screen.getByText('本次缺失：销售明细')).toBeTruthy();
  fireEvent.click(screen.getByRole('button', { name: '取消选择' }));
  expect(select.checked).toBe(false);
  expect(sent).toEqual([]);
  fireEvent.click(screen.getByRole('checkbox', { name: '沿用制造成本 c1 #12' }));
  fireEvent.click(select);
  expect(screen.getByRole('checkbox', { name: '沿用制造成本 c1 #12' }).checked).toBe(false);
  fireEvent.click(carry);
  const confirm = screen.getByRole('button', { name: '确认发布本月组合' });
  fireEvent.click(confirm);
  fireEvent.click(confirm);
  await waitFor(() => expect(sent).toEqual([{ period: '2026-11', baseVersionId: 13, ids: [14], carryIds: [11] }]));
  await act(async () => finish({ data: null }));
  expect(await screen.findByText(/发布未确认/)).toBeTruthy();
  expect(screen.getByText(/当前组合：2026-11-v1/)).toBeTruthy();
});
