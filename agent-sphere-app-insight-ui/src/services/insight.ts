import { request } from '@umijs/max';

/**
 * Unwraps the insight-api {@code {code,message,data}} envelope so pages keep
 * working with the payload type.
 */
interface ApiOptions {
  method?: string;
  params?: Record<string, unknown>;
  data?: unknown;
  headers?: Record<string, string>;
  responseType?: 'text' | 'blob' | 'json';
  skipErrorHandler?: boolean;
}

async function api<T>(url: string, options?: ApiOptions) {
  const response = await request<{ data: T }>(url, options as never);
  return response?.data as T;
}

export interface OverviewMetric {
  code: string;
  unit: string;
  value: number;
}

export interface OverviewFinding {
  ruleId: string;
  objectKey: string;
  amount: number;
  status: string;
}

export interface OverviewVO {
  period: string;
  dataNature: string;
  metrics: OverviewMetric[];
  findings: OverviewFinding[];
}

export interface PreviewColumn {
  name: string;
  type: string;
  sampleValues: string[];
}

export interface PreviewSheet {
  name: string;
  rowCount: number;
  headers: string[];
  rows: string[][];
  columns: PreviewColumn[];
}

export interface WorkbookPreview {
  fileName: string;
  sheets: PreviewSheet[];
}

export interface ImportResult {
  datasetId: number;
  datasetVersionId: number;
  version: string;
  rowCount: number;
  columns: string[];
}

export interface FindingItem {
  id?: number | null;
  ruleId: string;
  objectKey: string;
  amount: number;
  status: string;
}

export interface EvidenceItem {
  id: number;
  sourceTable: string;
  sourceObject: string;
  queryRef: string;
}

export interface ReportItem {
  id: number;
  period: string;
  scope: string;
  status: string;
  datasetVersion?: string;
  jsonBody?: string;
  createdAt?: string;
}

export interface FieldMapping {
  semanticField: string;
  physicalColumn: string;
  dataType: string;
  unit?: string;
  pii: boolean;
}

export interface JobItem {
  id: number;
  type: string;
  status: string;
  progress?: number;
  message?: string;
  attempts?: number;
  maxAttempts?: number;
  errorMessage?: string;
  createdAt?: string;
  startedAt?: string;
  finishedAt?: string;
}

export interface QualityCheckItem {
  checkType: string;
  status: string;
  detail: string;
}

export interface DatasourceItem {
  id: number;
  name: string;
  sourceType: string;
  status: string;
  createdAt?: string;
}

const BASE = '/industry/insight/api/v1/insight';

export function getOverview(
  token: string,
  datasetVersionId?: number,
  period?: string,
) {
  const params: Record<string, string | number> = {};
  if (datasetVersionId) {
    params.datasetVersionId = datasetVersionId;
  }
  if (period) {
    params.period = period;
  }
  return api<OverviewVO>(`${BASE}/overview`, {
    method: 'GET',
    params: Object.keys(params).length ? params : undefined,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function previewWorkbook(token: string, file: File) {
  const data = new FormData();
  data.append('file', file);
  return api<WorkbookPreview>(`${BASE}/datasets/import/preview`, {
    method: 'POST',
    data,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function importWorkbook(
  token: string,
  file: File,
  options?: { name?: string; sheet?: string; period?: string },
) {
  const data = new FormData();
  data.append('file', file);
  if (options?.name) data.append('name', options.name);
  if (options?.sheet) data.append('sheet', options.sheet);
  if (options?.period) data.append('period', options.period);
  return api<ImportResult>(`${BASE}/datasets/import`, {
    method: 'POST',
    data,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getFindings(token: string, datasetVersionId: number) {
  return api<FindingItem[]>(`${BASE}/findings`, {
    method: 'GET',
    params: { datasetVersionId },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function scanFindings(token: string, datasetVersionId: number) {
  return api<FindingItem[]>(`${BASE}/findings/scan`, {
    method: 'POST',
    params: { datasetVersionId },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getEvidence(token: string, findingId: number) {
  return api<EvidenceItem[]>(`${BASE}/findings/${findingId}/evidence`, {
    method: 'GET',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function updateFindingStatus(
  token: string,
  findingId: number,
  status: string,
) {
  return api<FindingItem>(`${BASE}/findings/${findingId}`, {
    method: 'PATCH',
    data: { status },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getReports(token: string, period?: string) {
  return api<ReportItem[]>(`${BASE}/reports`, {
    method: 'GET',
    params: period ? { period } : undefined,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function createReport(
  token: string,
  body: { period: string; datasetVersionId?: number; scope?: string },
) {
  return api<ReportItem>(`${BASE}/reports`, {
    method: 'POST',
    data: body,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getMappings(token: string, datasetVersionId: number) {
  return api<FieldMapping[]>(`${BASE}/datasets/${datasetVersionId}/mappings`, {
    method: 'GET',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function saveMappings(
  token: string,
  datasetVersionId: number,
  mappings: FieldMapping[],
) {
  return api<FieldMapping[]>(`${BASE}/datasets/${datasetVersionId}/mappings`, {
    method: 'PUT',
    data: mappings,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getReportHtml(token: string, reportId: number) {
  return request<string>(`${BASE}/reports/${reportId}/html`, {
    method: 'GET',
    responseType: 'text',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function downloadReportHtml(token: string, reportId: number) {
  return request<Blob>(`${BASE}/reports/${reportId}/html`, {
    method: 'GET',
    responseType: 'blob',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getJobs(token: string, status?: string) {
  return api<JobItem[]>(`${BASE}/jobs`, {
    method: 'GET',
    params: status ? { status } : undefined,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function cancelJob(token: string, jobId: number) {
  return api<JobItem>(`${BASE}/jobs/${jobId}/cancel`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getQuality(token: string, datasetVersionId: number) {
  return api<QualityCheckItem[]>(
    `${BASE}/datasets/${datasetVersionId}/quality`,
    {
      method: 'GET',
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export function runQuality(token: string, datasetVersionId: number) {
  return api<QualityCheckItem[]>(
    `${BASE}/datasets/${datasetVersionId}/quality`,
    {
      method: 'POST',
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export function getDatasources(token: string) {
  return api<DatasourceItem[]>(`${BASE}/datasources`, {
    method: 'GET',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export interface JdbcRegisterBody {
  name: string;
  url: string;
  username?: string;
  passwordEnv: string;
  table: string;
  columns: string[];
  period?: string;
}

export function registerJdbc(token: string, body: JdbcRegisterBody) {
  return api<{ datasourceId: number; job: JobItem }>(
    `${BASE}/datasources/jdbc`,
    {
      method: 'POST',
      data: body,
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}
