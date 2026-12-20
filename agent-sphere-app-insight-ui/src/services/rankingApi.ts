import { insightApiBase } from '@/shell/runtimeConfig';
import { api } from './apiClient';
import {
  COST_DIMENSIONS,
  type CostDetails,
  type CostDimension,
} from './costRanking';
import {
  EXPENSE_DIMENSIONS,
  type ExpenseDetails,
  type ExpenseDimension,
} from './expenseRanking';
import {
  type OrderDetails,
  SALES_DIMENSIONS,
  type SalesDimension,
} from './salesRanking';

export async function getSalesRankingDimensions(
  token: string,
  period: string,
  datasetVersionId: number,
) {
  return getRankingDimensions<SalesDimension>(
    token,
    period,
    datasetVersionId,
    'sales',
    SALES_DIMENSIONS,
  );
}

export async function getCostRankingDimensions(
  token: string,
  period: string,
  datasetVersionId: number,
) {
  return getRankingDimensions<CostDimension>(
    token,
    period,
    datasetVersionId,
    'cost',
    COST_DIMENSIONS,
  );
}

export async function getExpenseRankingDimensions(
  token: string,
  period: string,
  datasetVersionId: number,
) {
  return getRankingDimensions<ExpenseDimension>(
    token,
    period,
    datasetVersionId,
    'expense',
    EXPENSE_DIMENSIONS,
  );
}

async function getRankingDimensions<T extends string>(
  token: string,
  period: string,
  datasetVersionId: number,
  kind: string,
  allowed: readonly T[],
) {
  const fields = await api<T[]>(
    `${insightApiBase()}/reports/rankings/options`,
    {
      method: 'GET',
      headers: { Authorization: `Bearer ${token}` },
      params: { period, datasetVersionId, kind },
      skipErrorHandler: true,
    },
  );
  if (
    !Array.isArray(fields) ||
    fields.some((field) => !allowed.includes(field))
  ) {
    throw new Error(`Unexpected ${kind} ranking dimensions`);
  }
  return fields;
}

export function getRankingOrders(
  token: string,
  reportId: number,
  ranking: number,
  group: number,
) {
  return api<OrderDetails>(
    `${insightApiBase()}/reports/${reportId}/rankings/${ranking}/groups/${group}/orders`,
    {
      method: 'GET',
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export function getCostRankingRows(
  token: string,
  reportId: number,
  ranking: number,
  group: number,
  page = 1,
  size = 20,
) {
  return getRankingRows<CostDetails>(
    token,
    reportId,
    ranking,
    group,
    'cost',
    page,
    size,
  );
}

export function getExpenseRankingRows(
  token: string,
  reportId: number,
  ranking: number,
  group: number,
  page = 1,
  size = 20,
) {
  return getRankingRows<ExpenseDetails>(
    token,
    reportId,
    ranking,
    group,
    'expense',
    page,
    size,
  );
}

function getRankingRows<T>(
  token: string,
  reportId: number,
  ranking: number,
  group: number,
  kind: 'cost' | 'expense',
  page: number,
  size: number,
) {
  return api<T>(
    `${insightApiBase()}/reports/${reportId}/rankings/${ranking}/groups/${group}/rows`,
    {
      method: 'GET',
      params: { kind, page, size },
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}
