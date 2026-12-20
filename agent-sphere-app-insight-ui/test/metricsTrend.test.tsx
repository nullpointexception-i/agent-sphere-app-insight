/** @jest-environment jsdom */
import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import messages from '@/locales/en-US';

const current = {
  id: 11,
  metricCode: 'REV',
  metricVersion: '1.0.0',
  datasetVersionId: 7,
  period: '2026-11',
  asOf: '2026-11-30',
  scopeType: 'ALL',
  scopeKey: null,
  value: 123,
  unit: 'CNY',
  status: 'COMPUTED',
  packCode: 'manufacturing',
  formulaSnapshot: 'sum(gross_gmv)',
  basis: { rowCount: 2, inputs: { gross_gmv: 123 } },
};
const historical = {
  ...current,
  id: 10,
  datasetVersionId: 6,
  period: '2026-10',
  asOf: '2026-10-31',
  value: 100,
};
let historyResponse = historical;
let actor = 'reviewer';
let firstFavorites: Promise<string[]> | undefined;
let rejectTrend = false;
let requests: string[] = [];

jest.mock('@ant-design/plots', () => ({
  Line: ({ onEvent }: { onEvent?: (chart: unknown, event: unknown) => void }) => (
    <button
      type="button"
      aria-label="Trend chart point"
      onClick={() =>
        onEvent?.(null, {
          type: 'click',
          data: { data: { period: '2026-10', resultId: 10 } },
        })
      }
    />
  ),
}));

jest.mock('@umijs/max', () => ({
  useNavigate: () => () => {},
  useIntl: () => ({
    formatMessage: ({ id }: { id: string }, values?: Record<string, unknown>) => {
      const text = messages[id as keyof typeof messages] ?? id;
      return Object.entries(values ?? {}).reduce(
        (result, [key, value]) => result.replace(`{${key}}`, String(value)),
        text,
      );
    },
  }),
  useModel: () => ({
    getToken: () => actor,
    appConfig: { packCode: 'manufacturing' },
  }),
  request: async (url: string, options?: { method?: string; data?: unknown }) => {
    requests.push(url);
    if (url.endsWith('/datasets/periods')) {
      return {
        data: {
          periods: ['2026-11'],
          latest: '2026-11',
          items: [{
            period: '2026-11',
            datasetVersionId: 7,
            asOf: '2026-11-30',
            versions: [{ id: 7, version: 'v7', asOf: '2026-11-30' }],
          }],
        },
      };
    }
    if (url.endsWith('/pack-metrics/definitions')) {
      return {
        data: [{
          code: 'REV',
          name: 'Revenue',
          unit: 'CNY',
          aggregation: 'SUM',
          formula: 'sum(gross_gmv)',
          grain: 'order',
          timeBasis: 'month',
          kind: 'REGISTERED',
          department: 'Sales',
          definition: 'Tax-inclusive revenue',
          tags: ['sales'],
          version: '1.0.0',
        }],
      };
    }
    if (url.endsWith('/pack-metrics/performance')) return { data: [current] };
    if (url.endsWith('/metric-favorites')) {
      return { data: actor === 'reviewer' && firstFavorites ? await firstFavorites : [] };
    }
    if (url.endsWith('/metric-goals')) return { data: [{
      id: 1, metricCode: 'REV', period: '2026-11', status: 'APPROVED',
      unit: 'CNY', targetValue: 200,
    }] };
    if (url.endsWith('/metric-benchmarks')) return { data: [] };
    if (url.endsWith('/pack-metrics/results/10')) return { data: historyResponse };
    if (url.endsWith('/pack-metrics/results/11')) return { data: current };
    if (url.endsWith('/series')) {
      if (rejectTrend) throw { response: { status: 400 } };
      const { periods } = options?.data as { periods: string[] };
      return {
        data: {
          code: 'REV', name: 'Revenue', unit: 'CNY',
          points: periods.map((period) => {
            const result = [historical, current].find((item) => item.period === period);
            return { period, value: result?.value ?? null, datasetVersionId: result?.datasetVersionId ?? null, resultId: result?.id ?? null };
          }),
        },
      };
    }
    if (url.endsWith('/state')) return { data: { available: true } };
    return { data: options?.method === 'GET' ? [] : {} };
  },
}));

const { PeriodProvider } = require('@/context/PeriodContext');
const { default: MetricsPage } = require('@/pages/metrics');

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
  requests = [];
  actor = 'reviewer';
  firstFavorites = undefined;
  rejectTrend = false;
  historyResponse = historical;
  window.localStorage.clear();
});

test.each([
  { period: '2026-09', asOf: '2026-09-30' },
  { datasetVersionId: 7 },
  { metricVersion: '0.9.0' },
  { formulaSnapshot: 'sum(other)' },
])('rejects conflicting evidence even when the result ID matches: %o', async (change) => {
  historyResponse = { ...historical, ...change };
  render(<PeriodProvider><MetricsPage /></PeriodProvider>);
  fireEvent.click(await screen.findByText('Revenue'));
  fireEvent.click(await screen.findByLabelText('Open 2026-10 result'));
  expect(await screen.findByText(/The period, cutoff, version/)).toBeTruthy();
  expect(screen.queryByText('#10')).toBeNull();
  expect(screen.queryByText('#11')).toBeNull();
});

test('a rejected trend requests a new selection instead of reporting empty history', async () => {
  rejectTrend = true;
  render(<PeriodProvider><MetricsPage /></PeriodProvider>);
  fireEvent.click(await screen.findByText('Revenue'));
  expect(await screen.findByText(/The period, cutoff, version/)).toBeTruthy();
  expect(screen.queryByText(/No comparable published results/)).toBeNull();
});

test('a late favorite response from the previous user cannot populate the new list', async () => {
  let complete!: (codes: string[]) => void;
  firstFavorites = new Promise((resolve) => { complete = resolve; });
  const view = () => <PeriodProvider><MetricsPage /></PeriodProvider>;
  const app = render(view());
  await screen.findByText('Revenue');
  actor = 'peer';
  app.rerender(view());
  fireEvent.click(await screen.findByText('Favorites'));
  await screen.findByText('No metrics match the current filters');
  await act(async () => { complete(['REV']); });
  expect(screen.queryByText('Revenue')).toBeNull();
  expect(screen.getByText('No metrics match the current filters')).toBeTruthy();
});

test('a personal comparison never changes the approved target or below-target list', async () => {
  render(<PeriodProvider><MetricsPage /></PeriodProvider>);
  fireEvent.click(await screen.findByText('Below target'));
  expect(await screen.findByText('MoM: -')).toBeTruthy();
  fireEvent.click(await screen.findByText('Revenue'));
  expect(await screen.findByText('Approved target: 200 CNY')).toBeTruthy();
  const input = screen.getByLabelText(/Personal comparison/);
  fireEvent.change(input, { target: { value: '100' } });
  expect(await screen.findByText('Difference: +23 CNY')).toBeTruthy();
  expect(screen.getByText('Approved target: 200 CNY')).toBeTruthy();
  const drawer = within(screen.getByRole('dialog'));
  fireEvent.click(drawer.getByRole('button', { name: /close/i }));
  await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
  fireEvent.click(await screen.findByText('Revenue'));
  const reopened = await screen.findByLabelText<HTMLInputElement>(/Personal comparison/);
  expect(reopened.value).toBe('');
});

test('opens the exact historical trend result and keeps the current period context', async () => {
  render(
    <PeriodProvider>
      <MetricsPage />
    </PeriodProvider>,
  );

  const search = await screen.findByPlaceholderText('Search name, code or definition');
  fireEvent.change(search, { target: { value: 'tax-inclusive' } });
  fireEvent.click(screen.getByText('List'));
  fireEvent.click(await screen.findByText('Revenue'));
  expect(await screen.findByText('2026-06')).toBeTruthy();
  fireEvent.click(screen.getByText('12 months'));
  expect(await screen.findByText('2025-12')).toBeTruthy();
  fireEvent.click(screen.getByText('3 months'));
  await screen.findByText('2026-09');
  fireEvent.click(await screen.findByLabelText('Trend chart point'));
  expect(await screen.findByText('Historical result: 2026-10')).toBeTruthy();
  expect(await screen.findByText('2026-10-31')).toBeTruthy();
  expect(screen.getByText('#10')).toBeTruthy();
  expect(screen.getByText('#6')).toBeTruthy();
  expect(screen.getByText('100 CNY')).toBeTruthy();
  expect(screen.queryByLabelText('Open 2026-09 result')).toBeNull();
  expect(requests.some((url) => url.endsWith('/pack-metrics/results/10'))).toBe(true);
  fireEvent.click(screen.getByText('Back to 2026-11'));
  expect(await screen.findByText('#11')).toBeTruthy();
  expect(screen.getByText('2026-11-30')).toBeTruthy();
  expect(screen.getByText('2026-09')).toBeTruthy();
  expect(screen.queryByText('2026-08')).toBeNull();
  expect(screen.queryByText('Historical result: 2026-10')).toBeNull();
  const drawer = within(screen.getByRole('dialog'));
  fireEvent.click(drawer.getByRole('button', { name: /close/i }));
  await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
  expect(screen.getByDisplayValue('tax-inclusive')).toBeTruthy();
  expect(screen.getByRole('button', { name: 'Revenue' })).toBeTruthy();
  expect(screen.getByText('123 CNY')).toBeTruthy();
});
