/** @jest-environment jsdom */

import { fireEvent, render, screen, within } from '@testing-library/react';
import { useEffect } from 'react';
import messages from '@/locales/en-US';

// The host injects its own navigate (host history.push); the slave router
// navigate is separate. They must never be conflated: calling the host one
// unmounts the qiankun slave and drops the in-memory report selection.
const hostNavigate = jest.fn();
const routerNavigate = jest.fn();
const result = {
  id: 72,
  metricCode: 'AOV',
  packCode: 'manufacturing',
  metricVersion: '1.0.0',
  datasetVersionId: 31,
  period: '2026-11',
  asOf: '2026-11-30',
  scopeType: 'ALL',
  value: 6939,
  numerator: 69390,
  denominator: 10,
  unit: 'CNY/ORDER',
  status: 'COMPUTED',
  formulaSnapshot: 'ratio(sumPaid(gross_gmv) - sumPaid(refund_amount), countDistinctPaid(order_no))',
  basis: { rowCount: 11, inputs: { gross_gmv: 71890, refund_amount: 2500, 'countDistinctPaid(order_no)': 10 } },
};
const revisedResult = {
  ...result,
  id: 88,
  datasetVersionId: 39,
  asOf: '2026-11-26',
  value: 60,
  numerator: 300,
  denominator: 5,
};

jest.mock('@ant-design/plots', () => ({ Line: () => null }));
jest.mock('@umijs/max', () => ({
  request: async (url: string) => {
    if (url.endsWith('/datasets/periods')) {
      return {
        data: {
          periods: ['2026-11'],
          latest: '2026-11',
          items: [{ period: '2026-11', datasetVersionId: 31, asOf: '2026-11-30', rowCount: 11,
            versions: [{ id: 31, version: 'v1', asOf: '2026-11-30', rowCount: 11 }] }],
        },
      };
    }
    if (url.endsWith('/pack-metrics/definitions')) {
      return { data: [{ code: 'AOV', unit: 'CNY/ORDER', name: 'Order value', version: '1.0.0', formula: result.formulaSnapshot }] };
    }
    if (url.endsWith('/pack-metrics/performance')) return { data: [result] };
    if (url.endsWith('/pack-metrics/results/72')) return { data: result };
    if (url.endsWith('/series')) return { data: { code: 'AOV', name: 'Order value', unit: 'CNY/ORDER', points: [] } };
    return { data: [] };
  },
  useIntl: () => ({
    locale: 'en-US',
    formatMessage: ({ id }: { id: string }, values?: Record<string, string | number>) => {
      const text = String(messages[id as keyof typeof messages] ?? id);
      return text.replace(/\{(\w+)\}/g, (_, key) => String(values?.[key] ?? `{${key}}`));
    },
  }),
  useModel: () => ({
    getToken: () => 'test-token',
    getUser: () => ({ id: 7, name: 'writer', tenantId: 9 }),
    appConfig: { packCode: 'manufacturing' },
    navigate: hostNavigate,
  }),
  useNavigate: () => routerNavigate,
}));

const { PeriodProvider, useReportSelection } = require('@/context/PeriodContext');
const { default: MetricsPage } = require('@/pages/metrics');

function SelectionProbe() {
  const { selections } = useReportSelection();
  return <output aria-label="selected-results">{selections.map((item) => item.result.id).join(',')}</output>;
}

function ReplacementProbe() {
  const { includeResult, selections } = useReportSelection();
  useEffect(() => {
    includeResult(result, 'SALES');
    includeResult(revisedResult, 'SALES');
  }, [includeResult]);
  const selected = selections[0]?.result;
  return (
    <output aria-label="replacement-result">
      {selected ? `${selected.id}:${selected.value}:#${selected.datasetVersionId}` : ''}
    </output>
  );
}

beforeAll(() => {
  window.matchMedia = () => ({ matches: false, media: '', onchange: null,
    addListener() {}, removeListener() {}, addEventListener() {}, removeEventListener() {}, dispatchEvent: () => true });
  window.ResizeObserver = class { observe() {} unobserve() {} disconnect() {} };
});

test('metric detail exposes a report entry only for a checked result and keeps the exact result selection', async () => {
  render(
    <PeriodProvider>
      <SelectionProbe />
      <MetricsPage />
    </PeriodProvider>,
  );
  fireEvent.click(await screen.findByText('Order value'));
  const drawer = within(await screen.findByRole('dialog'));
  fireEvent.click(await drawer.findByRole('button', { name: 'Add to monthly report' }));
  // F4 regression: the jump must use the slave's own router (memory history
  // under basename), never the host navigate which pushes AS global history
  // and unmounts the slave, losing the in-memory selection.
  expect(routerNavigate).toHaveBeenCalledWith('/reports');
  expect(hostNavigate).not.toHaveBeenCalled();
  expect(screen.getByLabelText('selected-results').textContent).toBe('72');
  // Full-page jsdom render is slow on this Windows baseline; allow headroom.
}, 30000);

test('metric result selection replaces an older value for the same month, perspective, metric, and scope', async () => {
  render(
    <PeriodProvider>
      <ReplacementProbe />
    </PeriodProvider>,
  );
  expect(
    (await screen.findByLabelText('replacement-result')).textContent,
  ).toBe('88:60:#39');
});
