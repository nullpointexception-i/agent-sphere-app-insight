import {
  type RankingRuleSpec,
  readRankingSnapshot,
  sameRuleList,
  validGroupBase,
  validRuleList,
} from './rankingContract';

export const EXPENSE_DIMENSIONS = ['expense_category'] as const;
export const EXPENSE_METRICS = ['VARIABLE_COST'] as const;
export const MAX_EXPENSE_RANK_LIMIT = 20;
export const DEFAULT_EXPENSE_RANK_LIMIT = 6;
export type ExpenseDimension = (typeof EXPENSE_DIMENSIONS)[number];

export interface ExpenseRanking {
  dimension: ExpenseDimension;
  metricCode: (typeof EXPENSE_METRICS)[number];
  limit: number;
}

export interface ExpenseGroup {
  key: string;
  value: number | null;
  rowCount: number;
  status: 'COMPUTED' | 'NOT_CALCULABLE';
}

export interface FrozenExpenseRanking {
  rule: ExpenseRanking;
  expenseVersionId: number;
  groups: ExpenseGroup[];
}

export interface ExpenseRow {
  rowNo: number;
  subject: string;
  type: string;
  amount: number;
  serviceNo?: string | null;
}

export interface ExpenseDetails {
  reportId: number;
  period: string;
  datasetVersionId: number;
  expenseVersionId: number;
  rule: ExpenseRanking;
  key: string;
  page: number;
  size: number;
  total: number;
  source: { fileName: string; sheetName: string };
  rows: ExpenseRow[];
}

const EXPENSE_SPEC: RankingRuleSpec = {
  dimensions: EXPENSE_DIMENSIONS,
  metrics: EXPENSE_METRICS,
  maxLimit: MAX_EXPENSE_RANK_LIMIT,
};

export function validExpenseRules(value: unknown): value is ExpenseRanking[] {
  return validRuleList(value, EXPENSE_SPEC);
}

export function sameExpenseRules(
  actual: unknown = [],
  requested: ExpenseRanking[] = [],
) {
  return sameRuleList(actual, requested, EXPENSE_SPEC);
}

function validGroup(group: ExpenseGroup) {
  return validGroupBase(group);
}

export function readExpenseRankings(body: string | undefined, period: string) {
  return readRankingSnapshot<FrozenExpenseRanking>(body, period, {
    snapshotKey: 'expenseRankings',
    versionKey: 'expenseVersionId',
    sourceKey: 'expense',
    factCode: 'VARIABLE_COST',
    validRules: (rankings) =>
      rankings.every((item) => validExpenseRules([item.rule])),
    validGroup: (group) => validGroup(group as ExpenseGroup),
  });
}
