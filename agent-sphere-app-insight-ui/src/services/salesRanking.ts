import {
  type RankingRuleSpec,
  readRankingSnapshot,
  sameRuleList,
  validGroupBase,
  validRuleList,
} from './rankingContract';

export const SALES_DIMENSIONS = ['product_code', 'sales_channel'] as const;
export const SALES_METRICS = ['SALES_REVENUE', 'REFUND_RATE'] as const;
export const MAX_RANK_LIMIT = 20;
export const DEFAULT_RANK_LIMIT = 5;
export type SalesDimension = (typeof SALES_DIMENSIONS)[number];

export interface SalesRanking {
  dimension: SalesDimension;
  metricCode: (typeof SALES_METRICS)[number];
  limit: number;
}

export interface SalesGroup {
  key: string;
  status: 'COMPUTED' | 'NOT_CALCULABLE';
  grossGmv: number;
  refundAmount: number;
  value: number | null;
  rowCount: number;
}

export interface FrozenRanking {
  rule: SalesRanking;
  salesVersionId: number;
  groups: SalesGroup[];
}

export interface OrderLine {
  rowNo: number;
  orderNo: string;
  grossGmv: number;
  refundAmount: number;
}

export interface OrderDetails {
  reportId: number;
  period: string;
  datasetVersionId: number;
  salesVersionId: number;
  rule: SalesRanking;
  key: string;
  orders: OrderLine[];
}

const SALES_SPEC: RankingRuleSpec = {
  dimensions: SALES_DIMENSIONS,
  metrics: SALES_METRICS,
  maxLimit: MAX_RANK_LIMIT,
};

export function validRules(value: unknown): value is SalesRanking[] {
  return validRuleList(value, SALES_SPEC);
}

function validGroup(group: SalesGroup) {
  return (
    validGroupBase(group) &&
    Number.isFinite(group.grossGmv) &&
    Number.isFinite(group.refundAmount) &&
    (group.status !== 'NOT_CALCULABLE' || group.grossGmv === 0)
  );
}

export function readSalesRankings(body: string | undefined, period: string) {
  const read = readRankingSnapshot<FrozenRanking>(body, period, {
    snapshotKey: 'salesRankings',
    versionKey: 'salesVersionId',
    sourceKey: 'sales',
    factCode: null,
    perspective: 'SALES',
    sourceFallbackToRelease: true,
    validRules: (rankings) => validRules(rankings.map((item) => item.rule)),
    validGroup: (group) => validGroup(group as SalesGroup),
  });
  return (
    read && {
      release: read.release,
      sales: read.source,
      rankings: read.rankings,
    }
  );
}

export function sameRules(
  actual: unknown = [],
  requested: SalesRanking[] = [],
) {
  return sameRuleList(actual, requested, SALES_SPEC);
}
