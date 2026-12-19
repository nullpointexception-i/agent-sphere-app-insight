import {
  type RankingRuleSpec,
  readRankingSnapshot,
  sameRuleList,
  validGroupBase,
  validRuleList,
} from './rankingContract';

export const COST_DIMENSIONS = ['product_code'] as const;
export const COST_METRICS = ['DIRECT_COST'] as const;
export const MAX_COST_RANK_LIMIT = 20;
export const DEFAULT_COST_RANK_LIMIT = 5;
export type CostDimension = (typeof COST_DIMENSIONS)[number];

export interface CostRanking {
  dimension: CostDimension;
  metricCode: (typeof COST_METRICS)[number];
  limit: number;
}

export interface CostGroup {
  key: string;
  materialCost: number;
  laborCost: number;
  manufacturingOverhead: number;
  value: number | null;
  rowCount: number;
  status: 'COMPUTED' | 'NOT_CALCULABLE';
}

export interface FrozenCostRanking {
  rule: CostRanking;
  costVersionId: number;
  groups: CostGroup[];
}

export interface CostRow {
  rowNo: number;
  productCode: string;
  materialCost: number;
  laborCost: number;
  manufacturingOverhead: number;
}

export interface CostDetails {
  reportId: number;
  period: string;
  datasetVersionId: number;
  costVersionId: number;
  rule: CostRanking;
  key: string;
  page: number;
  size: number;
  total: number;
  source: { fileName: string; sheetName: string };
  rows: CostRow[];
}

const COST_SPEC: RankingRuleSpec = {
  dimensions: COST_DIMENSIONS,
  metrics: COST_METRICS,
  maxLimit: MAX_COST_RANK_LIMIT,
};

export function validCostRules(value: unknown): value is CostRanking[] {
  return validRuleList(value, COST_SPEC);
}

export function sameCostRules(
  actual: unknown = [],
  requested: CostRanking[] = [],
) {
  return sameRuleList(actual, requested, COST_SPEC);
}

function validGroup(group: CostGroup) {
  return (
    validGroupBase(group) &&
    Number.isFinite(group.materialCost) &&
    Number.isFinite(group.laborCost) &&
    Number.isFinite(group.manufacturingOverhead)
  );
}

export function readCostRankings(body: string | undefined, period: string) {
  return readRankingSnapshot<FrozenCostRanking>(body, period, {
    snapshotKey: 'costRankings',
    versionKey: 'costVersionId',
    sourceKey: 'cost',
    factCode: 'DIRECT_COST',
    validRules: (rankings) =>
      rankings.every((item) => validCostRules([item.rule])),
    validGroup: (group) => validGroup(group as CostGroup),
  });
}
