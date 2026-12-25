import { monthSeriesDrill } from '@/components/ledger/ledgerDrill';
import type { LedgerTopicChart } from '@/services/insight';

function chart(overrides: Partial<LedgerTopicChart>): LedgerTopicChart {
  return {
    type: 'monthbar',
    title: 'RD input trend',
    drill: 'rd-4',
    drillPrefix: 'rd',
    groups: [],
    priorGroups: [],
    matrix: [],
    bridge: [],
    contrib: [],
    milestones: [],
    note: null,
    groupDrills: [],
    unit: '元',
    colors: null,
    wide: true,
    ...overrides,
  };
}

describe('monthSeriesDrill', () => {
  it('drills the clicked month with the zero-offset base spec when fewer months are published', () => {
    const c = chart({
      groups: [
        { name: '2026-06', value: 58000 },
        { name: '2026-07', value: 58000 },
      ],
    });
    // Regression: July is bar index 1; the old prefix-index mapping picked
    // rd-1 (offset -3) and queried 2026-04 instead of the clicked month.
    expect(monthSeriesDrill(c, 1)).toEqual({ key: 'rd-4', period: '2026-07' });
    expect(monthSeriesDrill(c, 0)).toEqual({ key: 'rd-4', period: '2026-06' });
  });

  it('keeps the clicked month even when published months have gaps', () => {
    const c = chart({
      groups: [
        { name: '2026-03', value: 1 },
        { name: '2026-07', value: 2 },
      ],
    });
    expect(monthSeriesDrill(c, 0)).toEqual({ key: 'rd-4', period: '2026-03' });
  });

  it('falls back to the base spec without a period when the click hits no bar', () => {
    expect(monthSeriesDrill(chart({}), undefined)).toEqual({
      key: 'rd-4',
      period: undefined,
    });
  });
});
