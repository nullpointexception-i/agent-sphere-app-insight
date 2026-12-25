import type {
  ReportChapter,
  ReportChapterFacts,
  ReportKpi,
  ReportSnapshotMetric,
  ReportTable,
} from '@/services/reportApi';
import type { ProfitTranslator } from './reportProfit';
import { formatProfitNumber } from './reportProfit';

const CANONICAL_CODES = ['OP', 'OP_RATE', 'targets', 'reviewed'];
const METRIC_CODES: Record<string, string> = {
  净收入: 'REV',
  毛利: 'GM',
  经营利润: 'OP',
  经营利润率: 'OP_RATE',
  销售成本: 'COGS',
  管理费用: 'ADMIN',
  研发费用: 'RD',
  期末现金: 'CASH',
};

const round2 = (value: number) => Math.round(value * 100) / 100;

const finite = (value: number | null | undefined) =>
  value === null || value === undefined || !Number.isFinite(value)
    ? null
    : value;

const isCanonicalTargets = (chapter: ReportChapter) => {
  const facts = chapter.facts;
  if (!facts) return false;
  const codes = new Set(facts.kpis.map((item) => item.code));
  return (
    CANONICAL_CODES.every((code) => codes.has(code)) &&
    facts.tables.some((table) => table.title === '已登记指标 · 两期实绩') &&
    facts.tables.some((table) => table.title === '目标与复核') &&
    Boolean(chapter.headline?.trim()) &&
    !chapter.headline?.startsWith('目标对照：')
  );
};

const isReviewedStatus = (status: string | null | undefined) =>
  status === 'APPROVED' || status === '已复核';

const displayStatus = (
  status: string | null | undefined,
  t: ProfitTranslator,
) => {
  if (isReviewedStatus(status)) return t('target.status.approved');
  if (status === 'DRAFT' || status === 'SUBMITTED' || status === '待复核') {
    return t('target.status.pending');
  }
  if (!status || status === '未设') return t('target.status.unset');
  return status;
};

const scaleValue = (
  metric: ReportSnapshotMetric | undefined,
  ratio: boolean,
) => {
  const value = finite(metric?.value);
  if (value === null) return null;
  if (metric?.unit === '元') return round2(value / 10000);
  if (metric?.unit === '比例' || ratio) return round2(value * 100);
  return value;
};

const scalePrevious = (
  metric: ReportSnapshotMetric | undefined,
  ratio: boolean,
) => {
  const value = finite(metric?.previousValue);
  if (value === null) return null;
  if (metric?.unit === '元') return round2(value / 10000);
  if (metric?.unit === '比例' || ratio) return round2(value * 100);
  return value;
};

const scaleDelta = (
  metric: ReportSnapshotMetric | undefined,
  ratio: boolean,
) => {
  const current = finite(metric?.value);
  const previous = finite(metric?.previousValue);
  if (current === null || previous === null) return null;
  const delta = current - previous;
  if (metric?.unit === '元') return round2(delta / 10000);
  if (metric?.unit === '比例' || ratio) return round2(delta * 100);
  return round2(delta);
};

const targetValueText = (
  metric: ReportSnapshotMetric | undefined,
  t: ProfitTranslator,
) => {
  const target = finite(metric?.targetValue);
  if (target === null) return t('target.valueUnset');
  if (metric?.unit === '元') {
    return `${formatProfitNumber(round2(target / 10000))} ${t('profitRevenue.unitWan')}`;
  }
  if (metric?.unit === '比例') {
    return `${formatProfitNumber(round2(target * 100))}%`;
  }
  return `${formatProfitNumber(target)}${metric?.unit ? ` ${metric.unit}` : ''}`;
};

/** Canonicalizes former dept-3 snapshots into the enterprise target-prototype facts. */
export function normalizeEnterpriseTargetChapter(
  chapter: ReportChapter,
  overviewChapter: ReportChapter | undefined,
  snapshotMetrics: Record<string, ReportSnapshotMetric> | undefined,
  t: ProfitTranslator,
): ReportChapter {
  if (isCanonicalTargets(chapter)) return chapter;
  const facts = chapter.facts;
  if (!facts) return chapter;

  const overviewKpis = overviewChapter?.facts?.kpis ?? [];
  const overviewKpi = (code: string) =>
    overviewKpis.find((item) => item.code === code);
  const unitWan = t('profitRevenue.unitWan');
  const unitPoint = t('profitRevenue.unitPercentagePoint');

  const metricKpi = (
    code: string,
    label: string,
    unit: string,
    deltaUnit: string,
    ratio: boolean,
  ): ReportKpi => {
    const raw = snapshotMetrics?.[code];
    const fallback = overviewKpi(code);
    const value = scaleValue(raw, ratio) ?? finite(fallback?.value);
    const delta = scaleDelta(raw, ratio) ?? finite(fallback?.delta);
    return {
      code,
      label,
      value,
      unit,
      delta,
      deltaUnit,
      status: value === null ? 'MISSING_INPUT' : 'COMPUTED',
      reason: null,
      formulaSnapshot:
        raw?.formulaSnapshot ?? fallback?.formulaSnapshot ?? null,
    };
  };

  const operatingProfit = metricKpi(
    'OP',
    t('profitRevenue.metric.operatingProfit'),
    unitWan,
    unitWan,
    false,
  );
  const operatingMargin = metricKpi(
    'OP_RATE',
    t('profitRevenue.metric.operatingMargin'),
    '%',
    unitPoint,
    true,
  );

  const previous = (kpi: ReportKpi, code: string, ratio: boolean) =>
    scalePrevious(snapshotMetrics?.[code], ratio) ??
    (kpi.value !== null && kpi.delta !== null
      ? round2(kpi.value - kpi.delta)
      : null);
  const opPrevious = previous(operatingProfit, 'OP', false);
  const marginPrevious = previous(operatingMargin, 'OP_RATE', true);
  const actualRows = [
    [
      `${operatingProfit.label}（${unitWan}）`,
      formatProfitNumber(operatingProfit.value),
      formatProfitNumber(opPrevious),
      formatProfitNumber(operatingProfit.delta),
    ],
    [
      `${operatingMargin.label}（%）`,
      formatProfitNumber(operatingMargin.value),
      formatProfitNumber(marginPrevious),
      operatingMargin.delta === null
        ? '—'
        : `${formatProfitNumber(operatingMargin.delta)} ${unitPoint}`,
    ],
  ];

  const formalTable =
    facts.tables.find((table) => table.title === '本月正式目标对照') ??
    facts.tables.find(
      (table) =>
        table.columns.includes('目标') && table.columns.includes('状态'),
    );
  const statusIndex = formalTable?.columns.indexOf('状态') ?? -1;
  const targetRows: string[][] = [];
  let reviewed = 0;
  for (const row of formalTable?.rows ?? []) {
    const name = row[0]?.trim() ?? '';
    const raw = snapshotMetrics?.[METRIC_CODES[name] ?? ''];
    const rawStatus = raw?.targetStatus ?? row[statusIndex];
    if (isReviewedStatus(rawStatus)) reviewed += 1;
    targetRows.push([
      name,
      targetValueText(raw, t),
      displayStatus(rawStatus, t),
    ]);
  }

  const targetsKpi: ReportKpi = {
    code: 'targets',
    label: t('target.registered'),
    value: targetRows.length,
    unit: t('target.unitItems'),
    delta: null,
    deltaUnit: null,
    status: 'COMPUTED',
    reason: null,
    formulaSnapshot: null,
  };
  const reviewedKpi: ReportKpi = {
    code: 'reviewed',
    label: t('target.reviewed'),
    value: reviewed,
    unit: t('target.unitItems'),
    delta: null,
    deltaUnit: null,
    status: 'COMPUTED',
    reason: null,
    formulaSnapshot: null,
  };

  const actualTable: ReportTable = {
    title: t('target.actualTitle'),
    columns: [
      t('target.column.indicator'),
      t('target.column.current'),
      t('target.column.previous'),
      t('target.column.diff'),
    ],
    rows: actualRows,
    note: '',
  };
  const reviewTable: ReportTable = {
    title: t('target.reviewTitle'),
    columns: [
      t('target.column.indicator'),
      t('target.column.targetValue'),
      t('target.column.status'),
    ],
    rows: targetRows,
    note: '',
  };
  const normalizedFacts: ReportChapterFacts = {
    ...facts,
    kpis: [operatingProfit, operatingMargin, targetsKpi, reviewedKpi],
    ribbon: [],
    series: [],
    tables: [actualTable, reviewTable],
    issues: [],
  };
  const hasTargets = targetRows.length > 0;
  const aim = chapter.recommendation?.trim() || t('target.defaultAim');
  return {
    ...chapter,
    headline: hasTargets
      ? t('target.headlineCount', { count: targetRows.length })
      : t('target.headlineEmpty'),
    analysis: hasTargets
      ? t('target.analysisCount')
      : t('target.analysisEmpty'),
    recommendation: `${t('target.recommendationPrefix')}${aim}`,
    facts: normalizedFacts,
  };
}
