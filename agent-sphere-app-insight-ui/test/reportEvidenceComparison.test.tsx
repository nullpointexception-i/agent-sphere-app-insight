/** @jest-environment jsdom */

jest.mock('@umijs/max', () => ({
  useIntl: () => ({
    formatMessage: ({ id }: { id: string }) => {
      const messages = require('@/locales/zh-CN').default;
      return messages[id] ?? id;
    },
  }),
  useModel: () => undefined,
  request: jest.fn(),
}));

import { render, screen } from '@testing-library/react';
import { ReportEvidence } from '@/components/MetricEvidence';

beforeAll(() => {
  window.matchMedia = () => ({
    matches: false,
    addListener() {},
    removeListener() {},
    addEventListener() {},
    removeEventListener() {},
  }) as unknown as MediaQueryList;
  const computed = window.getComputedStyle;
  window.getComputedStyle = (element) => computed(element);
});

test('renders frozen prior, year-ago and formal benchmark facts from the report snapshot', () => {
  render(<ReportEvidence body={JSON.stringify({
    metrics: [{
      code: 'SALES_REVENUE', value: 120, unit: 'CNY', status: 'COMPUTED', resultId: 30,
      comparison: {
        previous: {
          period: '2026-11', value: 100, unit: 'CNY', status: 'COMPUTED', resultId: 20,
          datasetVersionId: 11, datasetVersion: '2026-11-v1', asOf: '2026-11-30', delta: 20,
          relativeChange: 0.2,
        },
        yearAgo: {
          period: '2025-12', value: 80, unit: 'CNY', status: 'COMPUTED', resultId: 10,
          datasetVersionId: 9, datasetVersion: '2025-12-v2', asOf: '2025-12-31', delta: 40,
          relativeChange: 0.5,
        },
        benchmark: {
          period: '2026-12', value: 90, unit: 'CNY', status: 'AVAILABLE', benchmarkId: 7,
          name: 'Approved standard', source: 'source-register', version: '7', delta: 30,
        },
        benchmarks: [],
      },
    }],
  })} />);

  expect(screen.getByText('同口径上期')).toBeTruthy();
  expect(screen.getByText('去年同期')).toBeTruthy();
  expect(screen.getByText('正式标杆')).toBeTruthy();
  expect(screen.getByText(/100 CNY/)).toBeTruthy();
  expect(screen.getByText(/2026-11-30/)).toBeTruthy();
  expect(screen.getByText(/source-register/)).toBeTruthy();
  expect(screen.getByText(/差额: 20/)).toBeTruthy();
});
