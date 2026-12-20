import { insightApiBase } from '@/shell/runtimeConfig';
import { api } from './apiClient';
import type { CostDimension } from './costRanking';
import { type CostRanking, sameCostRules } from './costRanking';
import type { ExpenseDimension } from './expenseRanking';
import { type ExpenseRanking, sameExpenseRules } from './expenseRanking';
import type { ReportItem, ReportPerspective } from './insight';
import {
  type OutlinePreview,
  type SuggestionRequest,
  validatePreview,
} from './outlineSuggestion';
import type { SalesDimension } from './salesRanking';
import { type SalesRanking, sameRules } from './salesRanking';

export interface ReportOutlineRequest {
  period: string;
  datasetVersionId: number;
  perspective: ReportPerspective['code'];
  sections: string[];
  salesRankings?: SalesRanking[];
  costRankings?: CostRanking[];
  expenseRankings?: ExpenseRanking[];
  metricResultIds?: number[];
}

function sameResultIds(left?: number[], right?: number[]) {
  const a = left ?? [];
  const b = right ?? [];
  return a.length === b.length && a.every((value, index) => value === b[index]);
}

export async function suggestReportOutline(
  token: string,
  body: SuggestionRequest,
  view: ReportPerspective,
  fields?: (SalesDimension | CostDimension | ExpenseDimension)[] | null,
) {
  const preview = await api<OutlinePreview>(
    `${insightApiBase()}/reports/outline/suggest`,
    {
      method: 'POST',
      data: body,
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
  return validatePreview(preview, body, view, fields);
}

export async function confirmReportOutline(
  token: string,
  body: ReportOutlineRequest,
) {
  const confirmed = await api<ReportOutlineRequest & { scope: string }>(
    `${insightApiBase()}/reports/outline/confirm`,
    {
      method: 'POST',
      data: body,
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
  if (
    confirmed?.scope !== 'ALL' ||
    confirmed.period !== body.period ||
    confirmed.datasetVersionId !== body.datasetVersionId ||
    confirmed.perspective !== body.perspective ||
    !sameRules(confirmed.salesRankings, body.salesRankings) ||
    !sameCostRules(confirmed.costRankings, body.costRankings) ||
    !sameExpenseRules(confirmed.expenseRankings, body.expenseRankings) ||
    !sameResultIds(confirmed.metricResultIds, body.metricResultIds) ||
    !Array.isArray(confirmed.sections) ||
    confirmed.sections.length !== body.sections.length ||
    confirmed.sections.some((code, i) => code !== body.sections[i])
  ) {
    throw new Error('Unexpected monthly report outline');
  }
  return confirmed;
}

export interface MonthlyReportRequest extends ReportOutlineRequest {
  requestId: string;
  packCode: string;
  scope: 'ALL';
  metricResultIds: number[];
  sectionTitles: Record<string, string>;
  templateId?: number;
  templateVersion?: number;
}

export function generateMonthlyReport(
  token: string,
  body: MonthlyReportRequest,
) {
  return api<ReportItem>(`${insightApiBase()}/reports/generate`, {
    method: 'POST',
    data: body,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function retryMonthlyReport(
  token: string,
  reportId: number,
  sections: string[],
) {
  return api<ReportItem>(`${insightApiBase()}/reports/${reportId}/retry`, {
    method: 'POST',
    data: { sections },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}
