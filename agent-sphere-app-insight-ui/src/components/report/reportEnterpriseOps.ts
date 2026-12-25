import type {
  ReportChapter,
  ReportForecast,
  ReportIssue,
  ReportKpi,
  ReportSeries,
} from '@/services/reportApi';
import type { ProfitTranslator } from './reportProfit';

const EVIDENCE_KPI_CODES = ['pending', 'categories', 'objects', 'OP'];
const FOLLOWUP_KPI_CODES = ['items', 'completed', 'reviews', 'tracking'];
const ISSUE_ORDER = ['D01', 'D08', 'D03', 'D04', 'D05', 'D06', 'D07', 'D02'];
const ISSUE_DISTRIBUTION_ORDER = [
  'D02',
  'D08',
  'D01',
  'D03',
  'D04',
  'D05',
  'D06',
  'D07',
];
const SINGLE_CLUE_RULES = new Set(['D05', 'D07']);
const ZERO_TOLERANCE = 0.000001;

const finite = (value: number | null | undefined) =>
  value === null || value === undefined || !Number.isFinite(value)
    ? null
    : value;

const round2 = (value: number) => Math.round(value * 100) / 100;

const issuePriority = (code: string) => {
  const index = ISSUE_ORDER.indexOf(code);
  return index < 0 ? Number.MAX_SAFE_INTEGER : index;
};

const distributionPriority = (code: string) => {
  const index = ISSUE_DISTRIBUTION_ORDER.indexOf(code);
  return index < 0 ? Number.MAX_SAFE_INTEGER : index;
};

const mergeIssue = (left: ReportIssue, right: ReportIssue): ReportIssue => {
  const observed =
    finite(left.observed) !== null && finite(right.observed) !== null
      ? (left.observed as number) + (right.observed as number)
      : left.observed;
  const amount =
    finite(left.amount) !== null && finite(right.amount) !== null
      ? (left.amount as number) + (right.amount as number)
      : left.amount;
  return { ...left, observed, amount };
};

/** Groups row-level legacy hits at clue grain without inventing cross-sheet links. */
export function groupEvidenceIssues(issues: ReportIssue[]): ReportIssue[] {
  const grouped: ReportIssue[] = [];
  const positions = new Map<string, number>();
  for (const issue of issues) {
    const code = issue.ruleCode;
    const key = SINGLE_CLUE_RULES.has(code)
      ? code
      : `${code}:${issue.objectKey}`;
    const position = positions.get(key);
    if (position === undefined) {
      positions.set(key, grouped.length);
      grouped.push({ ...issue, owners: [...issue.owners] });
      continue;
    }
    if (code === 'D07') {
      if ((issue.observed ?? 0) > (grouped[position].observed ?? 0)) {
        grouped[position] = { ...issue, owners: [...issue.owners] };
      }
      continue;
    }
    grouped[position] = mergeIssue(grouped[position], issue);
  }
  return grouped.sort(
    (left, right) =>
      issuePriority(left.ruleCode) - issuePriority(right.ruleCode),
  );
}

const buildDistribution = (issues: ReportIssue[]): ReportSeries => {
  const byCode = new Map<
    string,
    { name: string; code: string; count: number }
  >();
  for (const issue of issues) {
    const current = byCode.get(issue.ruleCode);
    if (current) current.count += 1;
    else
      byCode.set(issue.ruleCode, {
        name: issue.name,
        code: issue.ruleCode,
        count: 1,
      });
  }
  const ordered = [...byCode.values()].sort((left, right) => {
    const count = right.count - left.count;
    return (
      count ||
      distributionPriority(left.code) - distributionPriority(right.code)
    );
  });
  return {
    title: '线索分布',
    unit: '条',
    labels: ordered.map((item) => item.name),
    series: [{ name: '命中', values: ordered.map((item) => item.count) }],
    drillSheet: null,
  };
};

const evidenceKpi = (
  code: string,
  label: string,
  value: number,
  unit: string,
  existing: ReportKpi | undefined,
): ReportKpi => ({
  code,
  label,
  value,
  unit,
  delta: finite(existing?.delta),
  deltaUnit: existing?.deltaUnit ?? unit,
  status: 'COMPUTED',
  reason: null,
  formulaSnapshot: existing?.formulaSnapshot ?? null,
});

/** Canonicalizes enterprise evidence snapshots into the prototype clue layout. */
export function normalizeEnterpriseEvidenceChapter(
  chapter: ReportChapter,
  overview: ReportChapter | undefined,
  t: ProfitTranslator,
): ReportChapter {
  if (!chapter.facts) return chapter;
  const facts = chapter.facts;
  const existing = new Map(facts.kpis.map((item) => [item.code, item]));
  const issues = groupEvidenceIssues(facts.issues);
  const categories = new Set(issues.map((issue) => issue.ruleCode)).size;
  const objects = new Set(issues.map((issue) => issue.objectKey)).size;
  const operatingProfit =
    existing.get('OP') ??
    overview?.facts?.kpis.find((item) => item.code === 'OP');
  const kpis = [
    evidenceKpi(
      'pending',
      t('evidence.pending'),
      issues.length,
      t('evidence.unitClue'),
      existing.get('pending'),
    ),
    evidenceKpi(
      'categories',
      t('evidence.categories'),
      categories,
      t('evidence.unitCategory'),
      existing.get('categories'),
    ),
    evidenceKpi(
      'objects',
      t('evidence.objects'),
      objects,
      t('evidence.unitObject'),
      existing.get('objects'),
    ),
  ];
  if (operatingProfit) kpis.push(operatingProfit);
  const first = issues[0];
  return {
    ...chapter,
    headline: issues.length
      ? t('evidence.headline', { count: issues.length, categories })
      : t('evidence.headlineEmpty'),
    analysis: first
      ? t('evidence.analysisLead', {
          object: first.objectKey,
          issue: first.name,
        })
      : t('evidence.analysisEmpty'),
    recommendation: first?.suggestion || t('evidence.recommendationFallback'),
    facts: {
      ...facts,
      kpis,
      series: [buildDistribution(issues)],
      tables: [],
      issues,
    },
  };
}

export interface ForecastDisplay {
  code: string;
  label: string;
  unit: string;
  current: number | null;
  forecast: number | null;
  delta: number | null;
  raw: ReportForecast;
}

const displayUnit = (unit: string) => (unit === '元' ? '万元' : unit);

/** Converts monetary forecasts to 10k yuan while keeping rate forecasts in percent. */
export function forecastDisplay(forecast: ReportForecast): ForecastDisplay {
  const scale = (value: number | null) => {
    const normalized = finite(value);
    if (normalized === null) return null;
    return forecast.unit === '元'
      ? round2(normalized / 10000)
      : round2(normalized);
  };
  const current = scale(forecast.current);
  const projected = scale(forecast.forecast);
  return {
    code: forecast.code,
    label: forecast.label,
    unit: displayUnit(forecast.unit),
    current,
    forecast: projected,
    delta:
      forecast.current === null || forecast.forecast === null
        ? null
        : forecast.forecast - forecast.current,
    raw: forecast,
  };
}

/** Adds the enterprise forecast cards and cash narrative to a legacy snapshot. */
export function normalizeEnterpriseMeasuresChapter(
  chapter: ReportChapter,
  t: ProfitTranslator,
): ReportChapter {
  if (!chapter.facts) return chapter;
  const facts = chapter.facts;
  const forecasts = facts.forecasts.map(forecastDisplay);
  const kpis: ReportKpi[] = [];
  for (const item of forecasts) {
    kpis.push({
      code: item.code,
      label: item.label,
      value: item.current,
      unit: item.unit,
      delta: null,
      deltaUnit: item.unit,
      status: item.current === null ? 'MISSING_INPUT' : 'COMPUTED',
      reason: null,
      formulaSnapshot: '模型核验表',
    });
    kpis.push({
      code: `${item.code}_FORECAST`,
      label: t('cash.forecast'),
      value: item.forecast,
      unit: item.unit,
      delta:
        item.forecast !== null && item.current !== null
          ? round2(item.forecast - item.current)
          : null,
      deltaUnit: item.unit,
      status: item.forecast === null ? 'MISSING_INPUT' : 'COMPUTED',
      reason: null,
      formulaSnapshot: '模型核验表',
    });
  }
  const first = forecasts[0];
  const prefix = first?.raw.targetPeriod
    ? t('cash.headlinePeriod', { period: first.raw.targetPeriod })
    : t('cash.forecast');
  const headline = first
    ? `${prefix} · ${first.label} ${formatForecastNumber(first.forecast)} ${first.unit}`
    : t('cash.headlineEmpty');
  return {
    ...chapter,
    headline,
    analysis: facts.cashWeeks.length
      ? t('cash.analysis')
      : t('cash.shortHistory'),
    recommendation: t('cash.recommendation'),
    facts: { ...facts, kpis },
  };
}

const formatForecastNumber = (value: number | null) =>
  value === null
    ? '—'
    : new Intl.NumberFormat('zh-CN', { maximumFractionDigits: 2 }).format(
        value,
      );

const countValue = (value: number | null | undefined): number | null =>
  value === null || value === undefined ? null : Math.trunc(value);

/** Adds prior-period comparisons and the tracking count to a legacy follow-up snapshot. */
export function normalizeEnterpriseFollowupChapter(
  chapter: ReportChapter,
  t: ProfitTranslator,
): ReportChapter {
  if (!chapter.facts) return chapter;
  const facts = chapter.facts;
  const existing = new Map(facts.kpis.map((item) => [item.code, item]));
  const actionTable = facts.tables.find((table) =>
    table.columns.includes('完成状态'),
  );
  const currentTable =
    facts.tables.find((table) => table.title === '本月新增及持续事项索引') ??
    facts.tables.at(-1);
  const priorRows = actionTable?.rows ?? [];
  const currentRows = currentTable?.rows ?? [];
  const completed = priorRows.filter((row) =>
    (row[4] ?? '').includes('已实施'),
  ).length;
  const existingReviews = existing.get('reviews')?.value;
  const count = (
    code: string,
    label: string,
    value: number | null,
  ): ReportKpi => {
    const source = existing.get(code);
    return {
      code,
      label,
      value,
      unit: t('followup.unitItem'),
      delta: finite(source?.delta),
      deltaUnit: source?.deltaUnit ?? t('followup.unitItem'),
      status: value === null ? 'MISSING_INPUT' : 'COMPUTED',
      reason: value === null ? t('deltaMissing') : null,
      formulaSnapshot: source?.formulaSnapshot ?? null,
    };
  };
  const fromRowsOr = (
    rowsAvailable: boolean,
    rows: string[][],
    code: string,
  ) => {
    const frozen = countValue(existing.get(code)?.value);
    if (frozen !== null) return frozen;
    return rowsAvailable ? rows.length : null;
  };
  const kpis = [
    count(
      'items',
      t('followup.items'),
      fromRowsOr(Boolean(actionTable), priorRows, 'items'),
    ),
    count(
      'completed',
      t('followup.completed'),
      countValue(existing.get('completed')?.value) ??
        (actionTable ? completed : null),
    ),
    count('reviews', t('followup.reviews'), countValue(existingReviews)),
    count(
      'tracking',
      t('followup.tracking'),
      fromRowsOr(Boolean(currentTable), currentRows, 'tracking'),
    ),
  ];
  const items = kpis[0].value;
  return {
    ...chapter,
    headline:
      items === null
        ? t('followup.headlineEmpty')
        : items
          ? t('followup.headline', { count: items })
          : t('followup.headlineEmpty'),
    analysis:
      items === null
        ? t('followup.analysisEmpty')
        : items
          ? t('followup.analysis', {
              completed: kpis[1].value ?? '—',
              reviews: kpis[2].value ?? '—',
            })
          : t('followup.analysisEmpty'),
    recommendation: t('followup.recommendation'),
    facts: { ...facts, kpis },
  };
}

export { EVIDENCE_KPI_CODES, FOLLOWUP_KPI_CODES, formatForecastNumber };
