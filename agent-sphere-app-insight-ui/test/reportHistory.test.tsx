/** @jest-environment jsdom */

jest.mock('@umijs/max', () => ({
  request: jest.fn(),
  useModel: () => ({ getToken: () => session }),
  useNavigate: () => jest.fn(),
  useIntl: () => ({
    formatMessage: ({ id }) => require('@/locales/en-US').default[id] ?? id,
  }),
}));

import { act, fireEvent, isInaccessible, render, screen, waitFor, within } from '@testing-library/react';
import { request } from '@umijs/max';
import { PeriodProvider } from '@/context/PeriodContext';
import ReportsPage from '@/pages/reports';

jest.setTimeout(15000);

const original = {
  id: 74,
  period: '2026-10',
  scope: 'ALL',
  status: 'DRAFT',
  perspective: 'SALES',
  datasetVersion: 'first-release',
  datasetVersionId: 91,
  templateName: 'Brief',
  templateVersion: 1,
  createdAt: '2026-11-02T10:30:00',
  createdByName: 'Compiler',
  sections: ['ORDER_VALUE', 'REFUNDS_AND_REPURCHASE'],
  sectionTitles: { ORDER_VALUE: 'Original title' },
  jsonBody: JSON.stringify({ metrics: [{ code: 'AOV', value: 100, resultId: 510 }] }),
};
const revised = {
  ...original, id: 75, datasetVersion: 'correction', datasetVersionId: 95,
  templateVersion: 2, sections: ['ORDER_VALUE'], sectionTitles: { ORDER_VALUE: 'Revised title' },
  jsonBody: JSON.stringify({ metrics: [{ code: 'AOV', value: 150, resultId: 513 }] }),
};
const legacy = {
  id: 12, period: '2026-09', scope: 'ALL', status: 'DRAFT', perspective: 'LEGACY',
  sections: ['SUMMARY'], jsonBody: '{"metrics":[{"code":"REV","value":12}]}',
};
const snapshots = [revised, original, legacy];

beforeAll(() => {
  window.MessageChannel = class {
    port1 = { onmessage: undefined };
    port2 = { postMessage: () => setTimeout(() => this.port1.onmessage?.(), 0) };
  };
  window.ResizeObserver = class { observe() {} unobserve() {} disconnect() {} };
  window.matchMedia = () => ({ matches: false, addListener() {}, removeListener() {}, addEventListener() {}, removeEventListener() {} });
  const style = window.getComputedStyle;
  window.getComputedStyle = (element) => style(element);
});

let session: string;

function openReports(handle) {
  session = 'reader';
  request.mockImplementation(async (url, options) => {
    if (url.endsWith('/datasets/periods')) return { data: { items: [], periods: [] } };
    if (url.endsWith('/state')) return { data: { available: true } };
    if (url.endsWith('/reports/perspectives')) return { data: [] };
    if (url.includes('/reports')) return handle(url, options);
    return { data: [] };
  });
  return render(<PeriodProvider><ReportsPage /></PeriodProvider>);
}

test('a shell sign-out clears the report and its history even before new claims arrive', async () => {
  const app = openReports((url) => {
    if (url.endsWith('/reports')) return { data: [original] };
    if (url.endsWith('/reports/74')) return { data: original };
    if (url.endsWith('/reports/74/html')) return '<p>Original: 100</p>';
    throw new Error('Unexpected report');
  });
  fireEvent.click(await screen.findByRole('button', { name: 'View' }));
  expect(await screen.findByRole('dialog')).toBeTruthy();
  session = '';
  app.rerender(<PeriodProvider><ReportsPage /></PeriodProvider>);
  expect(screen.queryByTitle('Report content')).toBeNull();
  expect(screen.queryByText(/Original title/)).toBeNull();
});

function deferred() {
  let resolve;
  const promise = new Promise((done) => { resolve = done; });
  return { promise, resolve };
}

async function select(name, label) {
  fireEvent.mouseDown(screen.getByRole('combobox', { name }));
  // A closed Select can keep its options mounted in a hidden portal.
  await screen.findByRole('listbox');
  const choices = screen.getAllByTitle(label).filter((choice) => !isInaccessible(choice));
  expect(choices).toHaveLength(1);
  fireEvent.click(choices[0]);
  await waitFor(() => expect(screen.queryByRole('listbox')).toBeNull());
}

test('opening another snapshot is atomic: a failed HTML read keeps the displayed report and retry uses the requested ID', async () => {
  let unavailable = true;
  openReports((url) => {
    if (url.endsWith('/reports')) return { data: snapshots.map(({ jsonBody, ...row }) => row) };
    if (url.endsWith('/reports/75')) return { data: revised };
    if (url.endsWith('/reports/75/html')) return '<p>Revised: 150</p>';
    if (url.endsWith('/reports/74')) return { data: original };
    if (url.endsWith('/reports/74/html')) {
      if (unavailable) throw new Error('Interrupted');
      return '<p>Original: 100</p>';
    }
    throw new Error('Unexpected report');
  });
  fireEvent.click((await screen.findAllByRole('button', { name: 'View' }))[0]);
  const preview = within(await screen.findByRole('dialog'));
  expect((await preview.findByTitle('Report content')).getAttribute('srcdoc')).toContain('Revised: 150');
  expect(preview.getByRole('button', { name: /AOV.*#513/ })).toBeTruthy();
  await select('Open another report', '#74 · 2026-10 · Sales');
  expect(await preview.findByText(/Unable to open report.*#74/)).toBeTruthy();
  expect(preview.getByTitle('Report content').getAttribute('srcdoc')).toContain('Revised: 150');
  expect(preview.queryByRole('button', { name: /AOV.*#510/ })).toBeNull();
  unavailable = false;
  fireEvent.click(preview.getByRole('button', { name: 'Retry' }));
  expect(await preview.findByRole('button', { name: /AOV.*#510/ })).toBeTruthy();
  expect(preview.getByTitle('Report content').getAttribute('srcdoc')).toContain('Original: 100');
  expect(preview.queryByRole('button', { name: /AOV.*#513/ })).toBeNull();
});

test('only the selected left and right reports are compared, with missing and changed definitions kept separate', async () => {
  const slow = deferred();
  const aov = { unit: 'CNY/ORDER', status: 'COMPUTED', metricVersion: 'v1' };
  const ratio = { unit: 'RATIO', status: 'COMPUTED', metricVersion: 'v1' };
  const comparison = {
    base: original, target: revised, baseFindingCount: 0, targetFindingCount: 0,
    metrics: [
      { code: 'AOV', base: 100, target: 150, delta: 50, baseMetric: { ...aov, resultId: 510 }, targetMetric: { ...aov, resultId: 513 } },
      { code: 'REFUND_RATE', base: 0, target: 0.020866, delta: 0.020866, percentagePoints: 2.0866, baseMetric: ratio, targetMetric: ratio },
      { code: 'REV', base: 500, target: 700, delta: null, reason: 'INCOMPARABLE_DEFINITION', baseMetric: { unit: 'CNY' }, targetMetric: { unit: 'CNY' } },
      { code: 'COST', base: 100, target: null, delta: null, reason: 'MISSING_METRIC', baseMetric: { unit: 'CNY' } },
    ],
  };
  let fail = true;
  openReports((url, { params }) => {
    if (url.endsWith('/reports')) return { data: snapshots };
    if (url.endsWith('/reports/12/compare') && params.againstId === 74) return slow.promise;
    if (url.endsWith('/reports/75/compare') && params.againstId === 74 && !fail) return { data: comparison };
    throw new Error('Unavailable');
  });
  await screen.findByText(/Revised title/);
  const panel = within(screen.getByRole('region', { name: 'Report comparison' }));
  await select('Left report', '#74 · 2026-10 · Sales');
  expect(panel.getByRole('button', { name: 'Compare' }).disabled).toBe(true);
  await select('Right report', '#12 · 2026-09 · Legacy · no perspective recorded');
  fireEvent.click(panel.getByRole('button', { name: 'Compare' }));
  await select('Right report', '#75 · 2026-10 · Sales');
  fireEvent.click(panel.getByRole('button', { name: 'Compare' }));
  expect(await panel.findByText('Unable to compare reports')).toBeTruthy();
  fail = false;
  fireEvent.click(panel.getByRole('button', { name: 'Retry' }));
  expect(await panel.findByText('+50 CNY/ORDER')).toBeTruthy();
  expect(panel.getAllByText('Change (right − left)').length).toBeGreaterThan(0);
  expect(panel.getByRole('row', { name: /AOV.*100 CNY\/ORDER.*#510.*150 CNY\/ORDER.*#513/ })).toBeTruthy();
  expect(panel.getByRole('row', { name: /REFUND_RATE.*0%.*2.0866%.*\+2.0866 percentage points/ })).toBeTruthy();
  expect(panel.getByRole('row', { name: /COST.*Not included.*Missing metric/ })).toBeTruthy();
  expect(panel.getByRole('row', { name: /REV.*Not comparable/ })).toBeTruthy();
  expect(panel.getByRole('row', { name: /Original title.*Revised title/ })).toBeTruthy();
  expect(panel.getAllByText(/first-release.*Brief v1/).length).toBeGreaterThan(0);
  await act(async () => slow.resolve({ data: { ...comparison, target: legacy, metrics: [] } }));
  expect(panel.getByText('+50 CNY/ORDER')).toBeTruthy();
});

test('the displayed snapshot exports once per confirmation and forgets cancelled and submitted names', async () => {
  const files = [];
  const click = jest.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function () {
    files.push(this.download);
  });
  const create = URL.createObjectURL;
  const revoke = URL.revokeObjectURL;
  URL.createObjectURL = jest.fn(() => 'blob:snapshot');
  URL.revokeObjectURL = jest.fn();
  const names = [];
  try {
    openReports((url, options) => {
      if (url.endsWith('/reports')) return { data: [original] };
      if (url.endsWith('/reports/74')) return { data: original };
      if (url.endsWith('/reports/74/html')) {
        if (options.responseType !== 'blob') return '<p>Original: 100</p>';
        names.push(options.params?.reporter);
        return new Blob(['<p>Original: 100</p>'], { type: 'text/html' });
      }
      throw new Error('Unexpected report');
    });
    fireEvent.click(await screen.findByRole('button', { name: 'View' }));
    const detail = within(await screen.findByRole('dialog'));
    const open = () => fireEvent.click(detail.getByRole('button', { name: 'Export HTML' }));
    const name = () => screen.getByLabelText('Reporter for this export');
    open();
    fireEvent.change(name(), { target: { value: 'Discarded' } });
    fireEvent.click(screen.getByText('Cancel'));
    expect(names).toEqual([]);
    open();
    expect(name().value).toBe('');
    fireEvent.change(name(), { target: { value: '  A & <B>  ' } });
    await act(async () => fireEvent.click(screen.getByText('Download HTML')));
    open();
    expect(name().value).toBe('');
    await act(async () => fireEvent.click(screen.getByText('Download HTML')));
    expect(names).toEqual(['A & <B>', undefined]);
    expect(files).toEqual(['report-2026-10-74.html', 'report-2026-10-74.html']);
    expect(detail.getByTitle('Report content').getAttribute('srcdoc')).toBe('<p>Original: 100</p>');
  } finally {
    click.mockRestore();
    URL.createObjectURL = create;
    URL.revokeObjectURL = revoke;
  }
});

test('legacy downloads retry the selected HTML without recalculation or opening a different report', async () => {
  let unavailable = true;
  const offline = new Blob(['<h1>2026-09</h1><p>REV: 12 CNY</p>'], { type: 'text/html' });
  const saved = [];
  const click = jest.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function () {
    saved.push([this.download, this.href]);
  });
  const create = URL.createObjectURL;
  const revoke = URL.revokeObjectURL;
  URL.createObjectURL = (file) => file === offline ? 'blob:original' : 'blob:wrong';
  URL.revokeObjectURL = jest.fn();
  try {
    openReports((url, options) => {
      if (url.endsWith('/reports')) return { data: snapshots };
      if (url.endsWith('/reports/12/html') && options.responseType === 'blob' && !unavailable) return offline;
      throw new Error('Unavailable');
    });
    const history = within(await screen.findByRole('region', { name: 'Report history' }));
    const row = within(await history.findByRole('row', { name: /#12 / }));
    fireEvent.click(row.getByRole('button', { name: 'Export HTML' }));
    expect(await history.findByText(/Unable to export the report.*#12/)).toBeTruthy();
    expect(saved).toEqual([]);
    unavailable = false;
    await act(async () => fireEvent.click(history.getByRole('button', { name: 'Retry' })));
    expect(saved).toEqual([['report-2026-09-12.html', 'blob:original']]);
    expect(screen.queryByRole('dialog')).toBeNull();
  } finally {
    click.mockRestore();
    URL.createObjectURL = create;
    URL.revokeObjectURL = revoke;
  }
});

test('month and perspective search preserve report numbers and saved titles; a late list cannot replace the selection', async () => {
  const slow = deferred();
  let fail = true;
  openReports((url, { params }) => {
    if (!url.endsWith('/reports')) throw new Error('Unexpected entry');
    if (!params?.period) return { data: snapshots };
    if (params.period === '2026-10' && !params.perspective) return slow.promise;
    if (params.period === '2026-10' && params.perspective === 'SALES') {
      if (fail) throw new Error('Unavailable');
      return { data: [revised, original] };
    }
    return { data: [] };
  });
  const history = within(await screen.findByRole('region', { name: 'Report history' }));
  const first = within(await history.findByRole('row', { name: /#74 / }));
  expect(first.getByText(/Brief v1/)).toBeTruthy();
  expect(first.getByText(/Compiler/)).toBeTruthy();
  expect(first.getByText(/Original title/)).toBeTruthy();
  expect(history.getByRole('row', { name: /#75 .*Revised title/ })).toBeTruthy();
  expect(history.getByRole('row', { name: /#12 .*Legacy/ })).toBeTruthy();
  fireEvent.change(history.getByLabelText('History month'), { target: { value: '2026-10' } });
  await select('History perspective', 'Sales');
  expect(await history.findByText('Unable to load report history')).toBeTruthy();
  fail = false;
  fireEvent.click(history.getByRole('button', { name: 'Retry' }));
  expect(await history.findByRole('row', { name: /#74 / })).toBeTruthy();
  await act(async () => slow.resolve({ data: [legacy] }));
  expect(history.queryByRole('row', { name: /#12 / })).toBeNull();
  expect(history.getByRole('row', { name: /#75 / })).toBeTruthy();
});
