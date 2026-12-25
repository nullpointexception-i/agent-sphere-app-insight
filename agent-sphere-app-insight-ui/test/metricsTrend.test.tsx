/** @jest-environment jsdom */

jest.mock('@umijs/max', () => ({
  request: jest.fn(),
  useIntl: () => ({
    locale: 'en-US',
    formatMessage: ({ id }: { id: string }, values: Record<string, unknown> = {}) => {
      const messages = require('@/locales/en-US').default;
      return String(messages[id] ?? id).replace(/\{(\w+)\}/g, (_, key) =>
        String(values[key] ?? ''),
      );
    },
  }),
}));

import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { request } from '@umijs/max';
import { LedgerOverviewPanel } from '@/components/ledger/LedgerOverviewPanel';
import type { LedgerCard, LedgerOverview } from '@/services/ledgerApi';

const period = '2026-11';

function card(overrides: Partial<LedgerCard>): LedgerCard {
  return {
    code: 'REV',
    name: 'Revenue',
    category: 'growth',
    value: 1_230_000,
    unit: '元',
    status: 'COMPUTED',
    priorValue: 1_000_000,
    target: 1_500_000,
    direction: 'U',
    attainment: 0.82,
    highRisk: false,
    reason: null,
    ...overrides,
  };
}

const overview: LedgerOverview = {
  period,
  core: [
    card({}),
    card({
      code: 'ledger-9',
      name: 'Inventory days',
      category: 'operations',
      value: 24.6,
      unit: '天',
      priorValue: 27.2,
      target: 30,
      direction: 'D',
      attainment: 0.82,
    }),
  ],
  ratios: [
    card({
      code: 'OP_RATE',
      name: 'Operating margin',
      category: 'profit',
      value: 0.12,
      unit: '比例',
      priorValue: 0.1,
      target: 0.15,
      attainment: 0.8,
    }),
  ],
};

let seriesRequests: string[] = [];

beforeAll(() => {
  window.matchMedia = (query) => ({
    matches: false,
    media: query,
    onchange: null,
    addListener() {},
    removeListener() {},
    addEventListener() {},
    removeEventListener() {},
    dispatchEvent: () => true,
  });
  global.ResizeObserver = class {
    observe() {}
    unobserve() {}
    disconnect() {}
  };
  const getStyle = window.getComputedStyle;
  window.getComputedStyle = (element) => getStyle(element);
});

beforeEach(() => {
  seriesRequests = [];
  (request as jest.Mock).mockImplementation(async (url: string, options) => {
    if (url.endsWith('/ledger/overview')) return { data: overview };
    if (url.endsWith('/ledger/series')) {
      const code = String(options.params.code);
      seriesRequests.push(code);
      return {
        data: {
          code,
          unit: code === 'REV' ? '元' : code === 'ledger-9' ? '天' : '比例',
          points: [
            { period: '2025-11', value: code === 'REV' ? 860000 : 0.1, status: 'OK', resultId: 1 },
            { period: '2026-11', value: code === 'REV' ? 1230000 : 24.6, status: 'OK', resultId: 2 },
          ],
        },
      };
    }
    throw new Error(`Unexpected request: ${url}`);
  });
});

it('renders the published overview and loads the default revenue trend', async () => {
  render(<LedgerOverviewPanel token="reviewer" period={period} />);

  expect(await screen.findByText('Core metrics')).toBeTruthy();
  expect(screen.getAllByText('Revenue').length).toBeGreaterThan(0);
  expect(screen.getAllByText('123.00').length).toBeGreaterThan(0);
  expect(screen.getByText('Inventory turnover')).toBeTruthy();
  expect(screen.getByText('24.60 天')).toBeTruthy();
  await waitFor(() => expect(seriesRequests).toContain('REV'));
  expect(screen.getByText('Revenue trend')).toBeTruthy();
});

it('switches both the selected card and its trend series', async () => {
  render(<LedgerOverviewPanel token="reviewer" period={period} />);
  await screen.findByText('Core metrics');

  fireEvent.click(screen.getByText('Inventory turnover'));

  expect(await screen.findByText('Inventory turnover trend')).toBeTruthy();
  await waitFor(() => expect(seriesRequests).toContain('ledger-9'));
  expect(seriesRequests[seriesRequests.length - 1]).toBe('ledger-9');
});

it('opens a ratio with both prior-month and current-month values', async () => {
  render(<LedgerOverviewPanel token="reviewer" period={period} />);
  await screen.findByText('Core metrics');

  fireEvent.click(screen.getByText('Operating margin'));

  const dialog = within(await screen.findByRole('dialog'));
  expect(dialog.getByText('Prior month')).toBeTruthy();
  expect(dialog.getByText(period)).toBeTruthy();
  expect(dialog.getByText('10.00%')).toBeTruthy();
  expect(dialog.getByText('12.00%')).toBeTruthy();
});
