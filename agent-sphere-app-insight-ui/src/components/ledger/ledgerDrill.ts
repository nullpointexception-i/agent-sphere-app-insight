import type { LedgerTopicChart } from '@/services/insight';

/**
 * Drill selection for month-series charts (monthbar / line / stockbar / cashbar).
 * Bars are published months and may be fewer than the trailing window or have
 * gaps, so a bar index must never map to a fixed-offset drill key. Drill the
 * zero-offset base spec at the clicked month instead.
 */
export function monthSeriesDrill(
  chart: LedgerTopicChart,
  dataIndex?: number,
): { key: string | null; period?: string } {
  const month =
    dataIndex == null ? undefined : (chart.groups ?? [])[dataIndex]?.name;
  return { key: chart.drill, period: month };
}
