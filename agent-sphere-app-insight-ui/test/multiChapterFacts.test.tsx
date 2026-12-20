/** @jest-environment jsdom */

// F8 regression: confirming a multi-chapter outline must offer generation without a prior
// metrics-page visit. Only the report page is rendered here; nothing seeds PeriodContext.results.

jest.mock('@umijs/max', () => ({
  request: jest.fn(),
  useModel: () => ({
    getToken: () => 'test-token',
    getUser: () => ({ id: 7, name: 'writer', tenantId: 9 }),
    appConfig: { packCode: 'manufacturing' },
    navigate: jest.fn(),
  }),
  useNavigate: () => jest.fn(),
  useIntl: () => ({
    formatMessage: (
      { id }: { id: string },
      values: Record<string, unknown> = {},
    ) => {
      const messages = require('@/locales/zh-CN').default;
      return String(messages[id] ?? id).replace(/\{(\w+)\}/g, (_, key) =>
        String(values[key] ?? ''),
      );
    },
  }),
}));

import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { request } from '@umijs/max';
import { MonthlyReport } from '@/components/MonthlyReport';
import { PeriodProvider } from '@/context/PeriodContext';
import type { ReportOutlineRequest } from '@/services/insight';

jest.setTimeout(30000);

const month = {
  period: '2026-11',
  asOf: '2026-11-30',
  datasetVersionId: 31,
  rowCount: 2,
  version: 'v1',
};
const sections = [
  'REVENUE_AND_BUDGET',
  'ORDER_VALUE',
  'REFUNDS_AND_REPURCHASE',
  'PRODUCT_CONTRIBUTION',
  'SALES_REVIEW',
];
const outline: ReportOutlineRequest = {
  period: '2026-11',
  datasetVersionId: 31,
  perspective: 'SALES',
  sections,
  salesRankings: [],
};

function fact(id: number, metricCode: string, value: number, unit: string) {
  return {
    id,
    metricCode,
    packCode: 'manufacturing',
    metricVersion: '1.0.0',
    datasetVersionId: 31,
    period: '2026-11',
    asOf: '2026-11-30',
    scopeType: 'ALL',
    value,
    unit,
    status: 'COMPUTED',
  };
}
const rows = [
  fact(72, 'AOV', 6939, 'CNY/ORDER'),
  fact(73, 'SALES_REVENUE', 61407, 'CNY'),
  fact(74, 'REFUND_RATE', 0.04, 'RATIO'),
];

let submitted: Record<string, unknown>[] = [];
let performanceCalls = 0;

function mockRequests(performance: 'fail' | typeof rows) {
  submitted = [];
  performanceCalls = 0;
  (request as jest.Mock).mockImplementation(async (url: string, options) => {
    if (url.endsWith('/datasets/periods')) {
      return {
        data: { items: [month], periods: ['2026-11'], latest: '2026-11' },
      };
    }
    if (url.endsWith('/pack-metrics/performance')) {
      performanceCalls += 1;
      if (performance === 'fail') throw { response: { status: 500 } };
      return { data: performance };
    }
    if (url.endsWith('/reports/generate')) {
      submitted.push(options.data);
      const body = options.data as {
        period: string;
        perspective: string;
        sections: string[];
        metricResultIds: number[];
      };
      return {
        data: {
          id: 91,
          status: 'FAILED',
          scope: 'ALL',
          period: body.period,
          sections: body.sections,
          reviewStatus: 'DRAFT',
          jsonBody: JSON.stringify({
            perspective: body.perspective,
            period: body.period,
            metrics: rows
              .filter((row) => body.metricResultIds.includes(row.id))
              .map((row) => ({ ...row, code: row.metricCode, resultId: row.id })),
            chapters: body.sections.map(() => ({
              status: 'FAILED',
              error: 'AS_INVALID_BODY',
            })),
          }),
        },
      };
    }
    return { data: [] };
  });
}

function renderReport(target: ReportOutlineRequest = outline) {
  render(
    <PeriodProvider>
      <MonthlyReport
        outline={target}
        month={month}
        titles={{}}
        onSaved={() => {}}
      />
    </PeriodProvider>,
  );
}

beforeAll(() => {
  window.MessageChannel = class {
    port1 = { onmessage: undefined };
    port2 = {
      postMessage: () => setTimeout(() => this.port1.onmessage?.(), 0),
    };
  } as unknown as typeof MessageChannel;
  window.ResizeObserver = class {
    observe() {}
    unobserve() {}
    disconnect() {}
  };
  window.matchMedia = () => ({
    matches: false,
    addListener() {},
    removeListener() {},
    addEventListener() {},
    removeEventListener() {},
  }) as unknown as MediaQueryList;
  const compute = window.getComputedStyle;
  window.getComputedStyle = (element) => compute(element);
});

beforeEach(() => {
  localStorage.clear();
});

test('multi-chapter generate is available without visiting the metrics page first', async () => {
  mockRequests(rows);
  renderReport();
  const generate = await screen.findByRole(
    'button',
    { name: '生成经营月报' },
    { timeout: 5000 },
  );
  fireEvent.click(generate);
  await waitFor(() => expect(submitted).toHaveLength(1));
  expect(submitted[0]).toEqual(
    expect.objectContaining({
      period: '2026-11',
      datasetVersionId: 31,
      perspective: 'SALES',
      scope: 'ALL',
      sections,
      metricResultIds: [72, 73, 74],
      packCode: 'manufacturing',
    }),
  );
  expect(performanceCalls).toBe(1);
});

test('pinned result ids are used without loading the metrics page facts', async () => {
  mockRequests(rows);
  renderReport({ ...outline, metricResultIds: [72] });
  const generate = await screen.findByRole('button', { name: '生成经营月报' });
  fireEvent.click(generate);
  await waitFor(() => expect(submitted).toHaveLength(1));
  expect(submitted[0].metricResultIds).toEqual([72]);
  expect(performanceCalls).toBe(0);
});

test('without company-scope facts the confirmed outline still cannot generate', async () => {
  mockRequests([]);
  renderReport();
  expect(await screen.findByText(/尚未生成月报/)).toBeTruthy();
  await waitFor(() => expect(performanceCalls).toBe(1));
  expect(screen.queryByRole('button', { name: '生成经营月报' })).toBeNull();
});

test('a failed fact load never offers generation', async () => {
  mockRequests('fail');
  renderReport();
  expect(await screen.findByText(/尚未生成月报/)).toBeTruthy();
  await waitFor(() => expect(performanceCalls).toBe(1));
  expect(screen.queryByRole('button', { name: '生成经营月报' })).toBeNull();
});
