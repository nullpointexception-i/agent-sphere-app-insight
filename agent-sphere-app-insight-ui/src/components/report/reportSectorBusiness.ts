import type {
  ReportChapter,
  ReportChapterFacts,
  ReportKpi,
  ReportRibbonItem,
  ReportSeries,
} from '@/services/reportApi';
import { resolveCumulativePeriod } from './reportPeriod';
import type { ProfitTranslator } from './reportProfit';
import { formatProfitNumber } from './reportProfit';

const REVIEW_COMPONENT = 'sector-review';
const SECTOR_PREFIX = 'sector-';
const MONTH_LABEL = /^\d{1,2}月$/;
const DELTA_EPSILON = 0.000001;
const TWO_PERIOD_SUFFIX = '两期对照';
const REVIEW_CODES: Record<string, readonly string[]> = {
  sector_sales: [
    'sector-revenue',
    'sector-contribution',
    'sector-cash',
    'sector-overdue',
  ],
  sector_rd: ['sector-investment', 'sector-trial'],
  sector_production: ['sector-output', 'sector-cost', 'sector-power'],
};

export interface SectorRankingRow {
  label: string;
  value: number;
}

export interface SectorBandItem {
  key: string;
  label: string;
  value: number | null;
  kind: 'amount' | 'change';
}

export interface SectorBandModel {
  heading: string;
  metricLabel: string;
  unit: string;
  items: SectorBandItem[];
}

export interface SectorReviewRow extends ReportKpi {
  previous: number | null;
  current: number | null;
  drillSheet: string | null;
}

/** Sector metric chapters share the prototype business-board layout; cross-month review stays separate. */
export const isSectorBusinessChapter = (componentKey: string) =>
  componentKey.startsWith(SECTOR_PREFIX) && componentKey !== REVIEW_COMPONENT;

export const isSectorReviewChapter = (componentKey: string) =>
  componentKey === REVIEW_COMPONENT;

/** Sector boards freeze their chart facts on the first stacked page; legacy flat facts still work. */
export const sectorPageFacts = (facts: ReportChapterFacts) =>
  facts.pages?.[0]?.facts ?? facts;

/** The current metric leads the deck while comparison metrics retain their declared order. */
export const orderedSectorKpis = (
  kpis: readonly ReportKpi[],
  currentCode: string,
): ReportKpi[] => {
  const current = kpis.find((item) => item.code === currentCode);
  return current
    ? [current, ...kpis.filter((item) => item.code !== currentCode)]
    : [...kpis];
};

const isMonthSeries = (series: ReportSeries) =>
  series.labels.length > 0 &&
  series.labels.every((label) => MONTH_LABEL.test(label.trim()));

/** Locates the monthly trend across new and legacy sector snapshots. */
export const sectorTrendSeries = (facts: ReportChapterFacts) =>
  facts.series.find(
    (series) => series.title.includes('分月变化') || isMonthSeries(series),
  ) ?? facts.series[0];

/** Locates the object ranking or composition series paired with the monthly trend. */
export const sectorRankingSeries = (facts: ReportChapterFacts) => {
  const trend = sectorTrendSeries(facts);
  return facts.series.find((series) => series !== trend);
};

/** Converts a frozen dimension series into a descending ranking without inventing missing values. */
export const sectorRankingRows = (series: ReportSeries | undefined) => {
  const values = series?.series[0]?.values ?? [];
  return (series?.labels ?? [])
    .flatMap((label, index) => {
      const value = values[index];
      return value === null || value === undefined || !Number.isFinite(value)
        ? []
        : [{ label, value }];
    })
    .sort((left, right) => right.value - left.value);
};

const finiteValues = (series: ReportSeries | undefined) =>
  (series?.series[0]?.values ?? []).filter(
    (value): value is number =>
      value !== null && value !== undefined && Number.isFinite(value),
  );

const ribbonValue = (ribbon: readonly ReportRibbonItem[], key: string) =>
  ribbon.find((item) => item.key === key)?.value ?? null;

const sameYear = (start: string, end: string) =>
  start.slice(0, 4) === end.slice(0, 4);

const monthNumber = (period: string) => Number(period.slice(5, 7));

const rangeHeading = (
  period: string | undefined,
  labels: readonly string[],
  t: ProfitTranslator,
) => {
  const resolved = resolveCumulativePeriod(labels, period);
  if (!resolved) return t('sector.compareRangeFallback');
  return sameYear(resolved.start, resolved.end)
    ? t('sector.compareMonths', {
        start: monthNumber(resolved.start),
        end: monthNumber(resolved.end),
      })
    : t('sector.comparePeriods', {
        range: t('ribbon.range', {
          start: resolved.start,
          end: resolved.end,
        }),
      });
};

/** Builds the prototype comparison band from raw-computed ribbon facts, with legacy fallbacks. */
export const buildSectorBand = (
  facts: ReportChapterFacts,
  componentKey: string,
  period: string | undefined,
  t: ProfitTranslator,
): SectorBandModel | null => {
  const trend = sectorTrendSeries(facts);
  const values = finiteValues(trend);
  if (!trend || values.length === 0) return null;

  const kpi = facts.kpis.find((item) => item.code === componentKey);
  const unit = trend.unit || kpi?.unit || '';
  const resolved = resolveCumulativePeriod(trend.labels, period);
  const range = resolved
    ? t('ribbon.range', { start: resolved.start, end: resolved.end })
    : '';
  const closingBalance =
    componentKey === 'sector-overdue' ||
    facts.ribbon.some((item) => item.key === 'closingBalance');
  const aggregateKey = closingBalance ? 'closingBalance' : 'cumulative';
  const aggregate =
    ribbonValue(facts.ribbon, aggregateKey) ??
    (closingBalance
      ? values[values.length - 1]
      : values.reduce((sum, value) => sum + value, 0));
  const maximum = ribbonValue(facts.ribbon, 'max') ?? Math.max(...values);
  const minimum = ribbonValue(facts.ribbon, 'min') ?? Math.min(...values);
  const vsFirst =
    ribbonValue(facts.ribbon, 'vsFirst') ??
    (values.length > 1 ? values[values.length - 1] - values[0] : null);

  const aggregateLabel = closingBalance
    ? resolved
      ? t('sector.closingBalancePeriod', { period: resolved.end })
      : t('ribbon.closingBalance')
    : resolved && sameYear(resolved.start, resolved.end)
      ? t('sector.cumulativeMonths', {
          year: resolved.start.slice(0, 4),
          start: monthNumber(resolved.start),
          end: monthNumber(resolved.end),
        })
      : range
        ? t('ribbon.cumulativeRange', { range })
        : t('ribbon.cumulative');
  const firstMonth = trend.labels[0]?.trim();

  return {
    heading: rangeHeading(period, trend.labels, t),
    metricLabel: kpi?.label ?? trend.series[0]?.name ?? trend.title,
    unit,
    items: [
      {
        key: aggregateKey,
        label: aggregateLabel,
        value: aggregate,
        kind: 'amount',
      },
      {
        key: 'max',
        label: t('ribbon.max'),
        value: maximum,
        kind: 'amount',
      },
      {
        key: 'min',
        label: t('ribbon.min'),
        value: minimum,
        kind: 'amount',
      },
      {
        key: 'vsFirst',
        label: firstMonth
          ? t('sector.vsFirstMonth', { month: firstMonth })
          : t('ribbon.vsFirst'),
        value: vsFirst,
        kind: 'change',
      },
    ],
  };
};

export const formatSectorChange = (
  value: number | null,
  unit: string,
  t: ProfitTranslator,
) => {
  if (value === null || !Number.isFinite(value)) {
    return t('sector.changeMissing');
  }
  if (Math.abs(value) < DELTA_EPSILON) return t('sector.changeFlat');
  return t(value > 0 ? 'sector.changeIncrease' : 'sector.changeDecrease', {
    value: formatProfitNumber(Math.abs(value)),
    unit,
  });
};

export const formatSectorMom = (kpi: ReportKpi, t: ProfitTranslator) => {
  if (kpi.delta === null) return t('ops.momMissing');
  if (Math.abs(kpi.delta) < DELTA_EPSILON) return t('ops.momFlat');
  return t(kpi.delta > 0 ? 'ops.momIncrease' : 'ops.momDecrease', {
    value: formatProfitNumber(Math.abs(kpi.delta)),
    unit: kpi.deltaUnit ?? kpi.unit,
  });
};

const metricSuffix = (componentKey: string) =>
  componentKey.slice(SECTOR_PREFIX.length);

/** Deterministic problem analysis in the prototype's concentration + caliber format. */
export const sectorBusinessAnalysis = (
  componentKey: string,
  facts: ReportChapterFacts | null,
  t: ProfitTranslator,
) => {
  if (!facts || !isSectorBusinessChapter(componentKey)) return '';
  const pageFacts = sectorPageFacts(facts);
  const suffix = metricSuffix(componentKey);
  const basis = t(`sector.basis.${suffix}`);
  const kpi = pageFacts.kpis.find((item) => item.code === componentKey);
  if (!kpi || kpi.value === null) {
    return `${t('sector.analysis.noData')}${basis}`;
  }
  if (Math.abs(kpi.value) < DELTA_EPSILON) {
    return `${t('sector.analysis.zero')}${basis}`;
  }
  const top = sectorRankingRows(sectorRankingSeries(pageFacts))[0];
  if (!top || kpi.value <= 0) {
    return `${t('sector.analysis.summary', {
      value: formatProfitNumber(kpi.value),
      unit: kpi.unit,
    })}${basis}`;
  }
  const share = Math.round((top.value / kpi.value) * 10000) / 100;
  return `${t('sector.analysis.top', {
    object: top.label,
    value: formatProfitNumber(top.value),
    unit: kpi.unit,
    share: formatProfitNumber(share),
  })}${basis}`;
};

/** Normalizes old and new snapshots to the same prototype narrative while keeping facts frozen. */
export const normalizeSectorBusinessChapter = (
  chapter: ReportChapter,
  t: ProfitTranslator,
): ReportChapter => {
  if (!isSectorBusinessChapter(chapter.componentKey) || !chapter.facts) {
    return chapter;
  }
  return {
    ...chapter,
    analysis: sectorBusinessAnalysis(chapter.componentKey, chapter.facts, t),
    recommendation: t(`sector.action.${metricSuffix(chapter.componentKey)}`),
  };
};

const twoPeriodSeries = (facts: ReportChapterFacts) =>
  facts.series.filter((series) => series.title.includes(TWO_PERIOD_SUFFIX));

const finite = (value: number | null | undefined) =>
  value !== null && value !== undefined && Number.isFinite(value)
    ? value
    : null;

const roundTwo = (value: number) => Math.round(value * 100) / 100;

const synthesizeReviewKpis = (
  facts: ReportChapterFacts,
  perspective: string,
): ReportKpi[] => {
  const pairs = twoPeriodSeries(facts);
  return (REVIEW_CODES[perspective] ?? []).map((code, index) => {
    const series = pairs[index];
    const values = series?.series[0]?.values ?? [];
    const current = finite(values[1]);
    const previous = finite(values[0]);
    const delta =
      current !== null && previous !== null
        ? roundTwo(current - previous)
        : null;
    return {
      code,
      label:
        series?.title.replace(TWO_PERIOD_SUFFIX, '').trim() ||
        facts.kpis.find((item) => item.code === code)?.label ||
        code,
      value: current,
      unit: series?.unit ?? '',
      delta,
      deltaUnit: series?.unit ?? '',
      status: current === null ? 'MISSING_INPUT' : 'COMPUTED',
      reason: null,
      formulaSnapshot: null,
    };
  });
};

/** Pairs normalized KPIs with their frozen two-period values and drill sources. */
export const sectorReviewRows = (
  facts: ReportChapterFacts,
): SectorReviewRow[] => {
  const pairs = twoPeriodSeries(facts);
  return facts.kpis.map((kpi, index) => {
    const series =
      pairs.find((item) => item.title === `${kpi.label}${TWO_PERIOD_SUFFIX}`) ??
      pairs[index];
    const values = series?.series[0]?.values ?? [];
    const displayedCurrent = finite(values[1]);
    const current = displayedCurrent ?? finite(kpi.value);
    const displayedPrevious = finite(values[0]);
    const previous =
      displayedPrevious ??
      (current !== null && kpi.delta !== null
        ? roundTwo(current - kpi.delta)
        : null);
    return {
      ...kpi,
      value: current,
      current,
      previous,
      drillSheet: series?.drillSheet ?? null,
    };
  });
};

const sumTableColumn = (
  facts: ReportChapterFacts,
  tableTitle: string,
  column: string,
) => {
  const table = facts.tables.find((item) => item.title === tableTitle);
  const index = table?.columns.indexOf(column) ?? -1;
  if (!table || index < 0) return null;
  return table.rows.reduce((sum, row) => {
    const value = Number((row[index] ?? '').replace(/,/g, ''));
    return Number.isFinite(value) ? sum + value : sum;
  }, 0);
};

/** Sales review analysis compares prior overdue balances with matched old-debt recoveries. */
export const sectorReviewAnalysis = (
  facts: ReportChapterFacts,
  perspective: string,
  period: string | undefined,
  t: ProfitTranslator,
) => {
  if (perspective === 'sector_sales') {
    const overdue = sumTableColumn(
      facts,
      '上月末账龄与本月到账逐笔匹配',
      '上月末逾期_元',
    );
    const matched = sumTableColumn(
      facts,
      '上月末账龄与本月到账逐笔匹配',
      '计入旧欠回收_元',
    );
    if (overdue !== null && matched !== null) {
      return t('sector.review.analysisMatch', {
        overdue: formatProfitNumber(overdue),
        matched: formatProfitNumber(matched),
        period: period ?? '',
      });
    }
  }
  return t('sector.review.analysisGeneric', { count: facts.kpis.length });
};

/** Normalizes old review snapshots into the same metric comparison facts as new reports. */
export const normalizeSectorReviewChapter = (
  chapter: ReportChapter,
  perspective: string,
  period: string | undefined,
  t: ProfitTranslator,
): ReportChapter => {
  if (!isSectorReviewChapter(chapter.componentKey) || !chapter.facts) {
    return chapter;
  }
  const outerFacts = chapter.facts;
  const pageFacts = sectorPageFacts(outerFacts);
  const kpis = pageFacts.kpis.length
    ? pageFacts.kpis
    : synthesizeReviewKpis(pageFacts, perspective);
  const normalizedPage = { ...pageFacts, kpis };
  const normalizedFacts = outerFacts.pages?.length
    ? {
        ...outerFacts,
        kpis,
        pages: [
          { ...outerFacts.pages[0], facts: normalizedPage },
          ...outerFacts.pages.slice(1),
        ],
      }
    : normalizedPage;
  const firstCode = kpis[0]?.code;
  return {
    ...chapter,
    headline: t('sector.review.headline', { count: kpis.length }),
    analysis: sectorReviewAnalysis(normalizedPage, perspective, period, t),
    recommendation: firstCode
      ? t(`sector.action.${metricSuffix(firstCode)}`)
      : chapter.recommendation,
    facts: normalizedFacts,
  };
};
