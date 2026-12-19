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

export const CORE_METRIC_CODES = {
  REVENUE: 'SALES_REVENUE',
  OPERATING_PROFIT: 'OPERATING_PROFIT',
  GROSS_MARGIN: 'GROSS_MARGIN',
  EXPENSE_RATE: 'EXPENSE_RATE',
} as const;

const DIRECT_COST_CODE = 'DIRECT_COST';
const VARIABLE_COST_CODE = 'VARIABLE_COST';
const MANAGEMENT_EXPENSE_CODE = 'management_expense';
const REVENUE_ATTAINMENT_CODE = 'SALES_REVENUE_ATTAINMENT';
const PROFIT_ATTAINMENT_CODE = 'OPERATING_PROFIT_ATTAINMENT';
export const BUDGET_REASON_CODES = {
  MISSING: 'BUDGET_MISSING',
  TARGET_MISSING: 'BUDGET_TARGET_MISSING',
  TARGET_CONFLICT: 'BUDGET_TARGET_CONFLICT',
  TARGET_NON_POSITIVE: 'BUDGET_TARGET_NON_POSITIVE',
} as const;
const BUDGET_TARGET_THRESHOLD = 1;
const ZERO_VALUE = 0;
const RECONCILIATION_TOLERANCE = 0.01;

export type PerformanceResultMap = Record<string, PackMetricResult | undefined>;

export type PerformanceMetricStatus =
  'COMPUTED' | 'MISSING_INPUT' | 'NOT_CALCULABLE' | 'NOT_EXECUTED';

export interface PerformanceBreakdownItem {
  code: string;
  value: number | null;
  status: PerformanceMetricStatus;
  reason?: string | null;
  sourceResultId?: number;
}

export interface RevenueBreakdown {
  items: PerformanceBreakdownItem[];
  revenue: PerformanceBreakdownItem;
  directCost: PerformanceBreakdownItem;
  variableCost: PerformanceBreakdownItem;
  managementExpense: PerformanceBreakdownItem;
  operatingProfit: PerformanceBreakdownItem;
  expectedOperatingProfit: number | null;
  reconciled: boolean | null;
}

function isFiniteValue(value: number | null | undefined): value is number {
  return value != null && Number.isFinite(value);
}

function resultStatus(
  result: PackMetricResult | undefined,
  value: number | null,
): PerformanceMetricStatus {
  if (!result) return 'NOT_EXECUTED';
  if (isFiniteValue(value)) return 'COMPUTED';
  if (
    result.status === 'MISSING_INPUT' ||
    result.status === 'NOT_CALCULABLE' ||
    result.status === 'NOT_EXECUTED'
  ) {
    return result.status;
  }
  return 'NOT_CALCULABLE';
}

function metricBreakdownItem(
  code: string,
  result: PackMetricResult | undefined,
): PerformanceBreakdownItem {
  const value = isFiniteValue(result?.value) ? result.value : null;
  return {
    code,
    value,
    status: resultStatus(result, value),
    reason: result?.reason,
    sourceResultId: result?.id,
  };
}

export function buildRevenueBreakdown(
  results: PerformanceResultMap,
): RevenueBreakdown {
  const revenueResult = results[CORE_METRIC_CODES.REVENUE];
  const directCostResult = results[DIRECT_COST_CODE];
  const variableCostResult = results[VARIABLE_COST_CODE];
  const operatingProfitResult = results[CORE_METRIC_CODES.OPERATING_PROFIT];
  const managementExpense =
    operatingProfitResult?.basis?.inputs?.[MANAGEMENT_EXPENSE_CODE];
  const managementItem: PerformanceBreakdownItem = {
    code: MANAGEMENT_EXPENSE_CODE,
    value: isFiniteValue(managementExpense) ? managementExpense : null,
    status: resultStatus(operatingProfitResult, managementExpense ?? null),
    reason: isFiniteValue(managementExpense)
      ? null
      : operatingProfitResult?.reason,
    sourceResultId: operatingProfitResult?.id,
  };
  const items = [
    metricBreakdownItem(CORE_METRIC_CODES.REVENUE, revenueResult),
    metricBreakdownItem(DIRECT_COST_CODE, directCostResult),
    metricBreakdownItem(VARIABLE_COST_CODE, variableCostResult),
    managementItem,
    metricBreakdownItem(
      CORE_METRIC_CODES.OPERATING_PROFIT,
      operatingProfitResult,
    ),
  ];
  const [revenue, directCost, variableCost, management, operatingProfit] =
    items.map((item) => item.value);
  const named = {
    revenue: items[0],
    directCost: items[1],
    variableCost: items[2],
    managementExpense: items[3],
    operatingProfit: items[4],
  };
  const complete = [
    revenue,
    directCost,
    variableCost,
    management,
    operatingProfit,
  ].every(isFiniteValue);
  if (!complete) {
    return {
      items,
      ...named,
      expectedOperatingProfit: null,
      reconciled: null,
    };
  }
  const [
    revenueValue,
    directCostValue,
    variableCostValue,
    managementValue,
    operatingProfitValue,
  ] = [
    revenue,
    directCost,
    variableCost,
    management,
    operatingProfit,
  ] as number[];
  const expectedOperatingProfit =
    revenueValue - directCostValue - variableCostValue - managementValue;
  return {
    items,
    ...named,
    expectedOperatingProfit,
    reconciled:
      Math.abs(expectedOperatingProfit - operatingProfitValue) <=
      RECONCILIATION_TOLERANCE,
  };
}

export type BudgetOutcomeKind =
  | 'TARGET_DEVIATION'
  | 'TARGET_MET'
  | 'REAL_ZERO'
  | 'MISSING'
  | 'TARGET_CONFLICT'
  | 'TARGET_NON_POSITIVE'
  | 'NOT_CALCULABLE'
  | 'NOT_EXECUTED';

export interface BudgetOutcome {
  kind: BudgetOutcomeKind;
  actual: number | null;
  target: number | null;
  attainment: number | null;
  reason?: string | null;
}

export interface PerformanceAttention {
  metricCode: string;
  metric?: PackMetricResult;
  attainment?: PackMetricResult;
  outcome: BudgetOutcome;
  delta: number | null;
}

const BUDGET_PAIRS = [
  {
    metricCode: CORE_METRIC_CODES.REVENUE,
    attainmentCode: REVENUE_ATTAINMENT_CODE,
  },
  {
    metricCode: CORE_METRIC_CODES.OPERATING_PROFIT,
    attainmentCode: PROFIT_ATTAINMENT_CODE,
  },
] as const;

function budgetOutcome(
  attainment: PackMetricResult | undefined,
  metric: PackMetricResult | undefined,
): BudgetOutcome {
  if (!attainment) {
    return {
      kind: 'NOT_EXECUTED',
      actual: metric?.value ?? null,
      target: null,
      attainment: null,
    };
  }
  const value = isFiniteValue(attainment.value) ? attainment.value : null;
  const target = isFiniteValue(attainment.denominator)
    ? attainment.denominator
    : null;
  const actual = isFiniteValue(attainment.numerator)
    ? attainment.numerator
    : (metric?.value ?? null);
  if (value == null) {
    const missing =
      attainment.reason === BUDGET_REASON_CODES.MISSING ||
      attainment.reason === BUDGET_REASON_CODES.TARGET_MISSING;
    const kind = missing
      ? 'MISSING'
      : attainment.reason === BUDGET_REASON_CODES.TARGET_CONFLICT
        ? 'TARGET_CONFLICT'
        : attainment.reason === BUDGET_REASON_CODES.TARGET_NON_POSITIVE
          ? 'TARGET_NON_POSITIVE'
          : 'NOT_CALCULABLE';
    return {
      kind,
      actual,
      target,
      attainment: null,
      reason: attainment.reason,
    };
  }
  if (value === ZERO_VALUE && target != null && target > ZERO_VALUE) {
    return {
      kind: 'REAL_ZERO',
      actual,
      target,
      attainment: value,
      reason: attainment.reason,
    };
  }
  return {
    kind: value < BUDGET_TARGET_THRESHOLD ? 'TARGET_DEVIATION' : 'TARGET_MET',
    actual,
    target,
    attainment: value,
    reason: attainment.reason,
  };
}

export function buildPerformanceAttention(
  current: PerformanceResultMap,
  previous: PerformanceResultMap,
): PerformanceAttention[] {
  return BUDGET_PAIRS.flatMap(({ metricCode, attainmentCode }) => {
    const metric = current[metricCode];
    const attainment = current[attainmentCode];
    if (!metric && !attainment) return [];
    const currentValue = metric?.value;
    const previousValue = previous[metricCode]?.value;
    const delta =
      isFiniteValue(currentValue) && isFiniteValue(previousValue)
        ? currentValue - previousValue
        : null;
    return [
      {
        metricCode,
        metric,
        attainment,
        outcome: budgetOutcome(attainment, metric),
        delta,
      },
    ];
  });
}
