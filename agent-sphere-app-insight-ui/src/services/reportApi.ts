import { insightApiBase } from '@/shell/runtimeConfig';
import { api } from './apiClient';

/** Frozen chapter facts as delivered by the backend snapshot. */
export interface ReportKpi {
  code: string;
  label: string;
  value: number | null;
  unit: string;
  delta: number | null;
  deltaUnit: string | null;
  status: string;
  reason: string | null;
  formulaSnapshot: string | null;
}

export interface ReportRibbonItem {
  key: string;
  value: number | null;
  unit: string;
}

export interface ReportSeries {
  title: string;
  unit: string;
  labels: string[];
  series: { name: string; values: (number | null)[] }[];
  drillSheet: string | null;
  chartType?: string;
}

export interface ReportPageBlock {
  pageKey: string;
  title: string;
  conclusion: string;
  facts: ReportChapterFacts;
}

export interface ReportTable {
  title: string;
  columns: string[];
  rows: string[][];
  note: string;
}

export interface ReportIssue {
  ruleCode: string;
  name: string;
  objectKey: string;
  observed: number | null;
  baseline: number | null;
  amount: number | null;
  unit: string;
  owners: string[];
  overlapGroup: string;
  explanation: string;
  suggestion: string;
}

export interface ReportForecast {
  code: string;
  label: string;
  unit: string;
  current: number | null;
  forecast: number | null;
  lower: number | null;
  upper: number | null;
  method: string;
  targetPeriod: string;
  reliability: string;
}

export interface ReportCashWeek {
  week: number;
  inflow: number;
  outflow: number;
  balance: number;
}

export interface ReportChapterFacts {
  kpis: ReportKpi[];
  ribbon: ReportRibbonItem[];
  series: ReportSeries[];
  tables: ReportTable[];
  issues: ReportIssue[];
  forecasts: ReportForecast[];
  cashWeeks: ReportCashWeek[];
  sources: string[];
  pages?: ReportPageBlock[];
}

export interface ReportChapter {
  code: string;
  componentKey: string;
  title: string;
  shortTitle: string;
  status: string;
  headline: string | null;
  analysis: string | null;
  recommendation: string | null;
  facts: ReportChapterFacts | null;
  error: string | null;
}

export interface ReportSnapshotMetric {
  code: string;
  name: string;
  value: number | null;
  unit: string | null;
  status: string;
  reason: string | null;
  formulaSnapshot: string | null;
  previousValue: number | null;
  targetValue: number | null;
  targetDirection: string | null;
  targetStatus: string | null;
}

export interface ReportSnapshot {
  requestId: string;
  period: string;
  scope: string;
  perspective: string;
  perspectiveName: string;
  datasetVersionId: number;
  datasetVersion: string;
  sections: string[];
  chapters: ReportChapter[];
  metrics?: Record<string, ReportSnapshotMetric>;
}

export interface ReportMeta {
  id: number;
  period: string;
  perspective: string;
  scope: string;
  status: string;
  datasetVersionId: number;
  templateName: string;
  jsonBody: string;
  createdAt: string;
  createdByName: string;
}

const reportsPath = () => `${insightApiBase()}/reports`;

const auth = (token: string) => ({ Authorization: `Bearer ${token}` });

export async function generateReport(
  token: string,
  body: {
    requestId?: string;
    period: string;
    perspective: string;
    sections: string[];
  },
) {
  const report = await api<ReportMeta>(`${reportsPath()}/generate`, {
    method: 'POST',
    data: body,
    headers: auth(token),
    skipErrorHandler: true,
  });
  if (!report?.id || !report.jsonBody) throw new Error('Invalid report');
  return report;
}

export async function getReport(token: string, id: number) {
  const report = await api<ReportMeta>(`${reportsPath()}/${id}`, {
    method: 'GET',
    headers: auth(token),
    skipErrorHandler: true,
  });
  if (!report?.id || !report.jsonBody) throw new Error('Invalid report');
  return report;
}

export async function listReports(
  token: string,
  period?: string,
  perspective?: string,
) {
  const reports = await api<ReportMeta[]>(reportsPath(), {
    method: 'GET',
    params: { period, perspective },
    headers: auth(token),
    skipErrorHandler: true,
  });
  if (!Array.isArray(reports)) throw new Error('Invalid report list');
  return reports;
}

export async function retryReport(
  token: string,
  id: number,
  sections: string[],
) {
  const report = await api<ReportMeta>(`${reportsPath()}/${id}/retry`, {
    method: 'POST',
    data: { sections },
    headers: auth(token),
    skipErrorHandler: true,
  });
  if (!report?.id || !report.jsonBody) throw new Error('Invalid report');
  return report;
}

/** Parse the frozen snapshot body; required fields validated at runtime. */
export function parseSnapshot(jsonBody: string): ReportSnapshot {
  const snapshot = JSON.parse(jsonBody) as ReportSnapshot;
  if (
    !snapshot?.period ||
    !Array.isArray(snapshot.chapters) ||
    !snapshot.chapters.length
  )
    throw new Error('Invalid report snapshot');
  return snapshot;
}

export interface ReportDrill {
  sheet: string;
  period: string;
  columns: string[];
  rows: Record<string, string>[];
}

export async function getReportDrill(
  token: string,
  reportId: number,
  sheet: string,
  period: string,
) {
  const drill = await api<ReportDrill>(`${reportsPath()}/${reportId}/drill`, {
    method: 'GET',
    params: { sheet, month: period },
    headers: auth(token),
    skipErrorHandler: true,
  });
  if (
    !drill?.sheet ||
    !Array.isArray(drill.rows) ||
    !Array.isArray(drill.columns)
  )
    throw new Error('Invalid report drill');
  return drill;
}
