import type {
  MetricGoal,
  PackMetricDefinition,
  PackMetricResult,
  PackMetricSeriesPoint,
} from '@/services/insight';

export const METRIC_FILTER_MODES = {
  ALL: 'all',
  FAVORITE: 'favorite',
  BELOW_GOAL: 'belowGoal',
} as const;

export type MetricFilterMode =
  (typeof METRIC_FILTER_MODES)[keyof typeof METRIC_FILTER_MODES];

export interface MetricFilterOptions {
  query: string;
  department: string;
  category: string;
  mode: MetricFilterMode;
  favorites: Set<string>;
  results: Record<string, PackMetricResult | undefined>;
  goals: MetricGoal[];
}

const COMPANY_SCOPE = 'ALL';
const APPROVED_GOAL_STATUS = 'APPROVED';
const MIN_TREND_WINDOW = 3;
const DEFAULT_TREND_WINDOW = 6;
const MAX_TREND_WINDOW = 12;
const FIRST_MONTH = 1;
const LAST_MONTH = 12;

export function matchesMetricEvidence(
  result: PackMetricResult,
  packCode: string,
  definition: PackMetricDefinition,
  expected: PackMetricSeriesPoint | PackMetricResult | undefined,
) {
  return Boolean(
    expected?.period &&
      result.period === expected.period &&
      result.asOf?.startsWith(`${expected.period}-`) &&
      (!('asOf' in expected) || result.asOf === expected.asOf) &&
      result.datasetVersionId === expected.datasetVersionId &&
      result.value === expected.value &&
      result.scopeType === COMPANY_SCOPE &&
      result.scopeKey == null &&
      result.packCode === packCode &&
      result.metricCode === definition.code &&
      result.metricVersion === definition.version &&
      result.formulaSnapshot === definition.formula &&
      result.unit === definition.unit,
  );
}

export function getMetricCategories(definitions: PackMetricDefinition[]) {
  const categories = new Set<string>();
  definitions.forEach((definition) => {
    definition.tags?.forEach((tag) => {
      const value = tag.trim();
      if (value) categories.add(value);
    });
  });
  return [...categories].sort((left, right) => left.localeCompare(right));
}

export function getStaleMetricFavorites(
  favorites: string[],
  definitions: PackMetricDefinition[],
) {
  const currentCodes = new Set(
    definitions.map((definition) => definition.code),
  );
  return favorites.filter((code) => !currentCodes.has(code));
}

export function approvedMetricTarget(
  result: PackMetricResult,
  goals: MetricGoal[],
) {
  const targets = new Set(
    goals
      .filter(
        (item) =>
          item.metricCode === result.metricCode &&
          item.period === result.period &&
          item.status === APPROVED_GOAL_STATUS &&
          !item.department &&
          (!item.unit || item.unit === result.unit) &&
          Number.isFinite(item.targetValue),
      )
      .map((item) => item.targetValue),
  );
  return targets.size === 1 ? [...targets][0] : undefined;
}

function isMetricBelowGoal(
  result: PackMetricResult | undefined,
  goals: MetricGoal[],
) {
  if (result?.value == null) return false;
  const target = approvedMetricTarget(result, goals);
  return target != null && result.value < target;
}

export function filterMetricDefinitions(
  definitions: PackMetricDefinition[],
  options: MetricFilterOptions,
) {
  const keyword = options.query.trim().toLocaleLowerCase();
  return definitions.filter((definition) => {
    if (options.department && definition.department !== options.department) {
      return false;
    }
    if (
      options.category &&
      !(definition.tags ?? []).some((tag) => tag === options.category)
    ) {
      return false;
    }
    if (
      options.mode === METRIC_FILTER_MODES.FAVORITE &&
      !options.favorites.has(definition.code)
    ) {
      return false;
    }
    if (
      options.mode === METRIC_FILTER_MODES.BELOW_GOAL &&
      !isMetricBelowGoal(options.results[definition.code], options.goals)
    ) {
      return false;
    }
    if (!keyword) return true;
    return [
      definition.name,
      definition.code,
      definition.definition,
      definition.formula,
    ]
      .filter(Boolean)
      .join(' ')
      .toLocaleLowerCase()
      .includes(keyword);
  });
}

function normalizeTrendWindow(window: number) {
  if (!Number.isFinite(window)) return DEFAULT_TREND_WINDOW;
  return Math.min(
    MAX_TREND_WINDOW,
    Math.max(MIN_TREND_WINDOW, Math.trunc(window)),
  );
}

export function getTrendPeriods(period: string, window: number) {
  const [yearText, monthText] = period.split('-');
  const year = Number(yearText);
  const month = Number(monthText);
  if (
    !Number.isInteger(year) ||
    !Number.isInteger(month) ||
    month < FIRST_MONTH ||
    month > LAST_MONTH
  ) {
    return [];
  }
  const count = normalizeTrendWindow(window);
  return Array.from({ length: count }, (_, index) => {
    const offset = index - count + 1;
    const date = new Date(year, month - 1 + offset, 1);
    return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}`;
  });
}

export function isSupportedTrendWindow(window: number): window is 3 | 6 | 12 {
  return (
    window === MIN_TREND_WINDOW ||
    window === DEFAULT_TREND_WINDOW ||
    window === MAX_TREND_WINDOW
  );
}
