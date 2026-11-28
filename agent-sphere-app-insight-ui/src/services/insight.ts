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
  templateId?: number | null;
  templateName?: string | null;
  templateVersion?: number | null;
  sections?: string[] | null;
  jsonBody?: string;
  createdAt?: string;
}

export interface ReportTemplateItem {
  id: number;
  name: string;
  scope: string;
  sections: string[];
  status: string;
  version: number;
  remark?: string | null;
  createdAt?: string;
}

export interface ReportMetricDelta {
  code: string;
  base: number | null;
  target: number | null;
  delta: number | null;
}

export interface ReportCompare {
  base: {
    id: number;
    period: string;
    templateName?: string | null;
    templateVersion?: number | null;
    datasetVersion?: string | null;
  };
  target: {
    id: number;
    period: string;
    templateName?: string | null;
    templateVersion?: number | null;
    datasetVersion?: string | null;
  };
  metrics: ReportMetricDelta[];
  baseFindingCount: number;
  targetFindingCount: number;
}

export interface FieldMapping {
  semanticField: string;
  physicalColumn: string;
  dataType: string;
  unit?: string;
  pii: boolean;
}

export interface MetricResult {
  code: string;
  unit: string;
  value: number | null;
  datasetVersionId: number;
  datasetVersion: string;
  asOf: string;
  rowCount: number;
}

export interface MetricDefinition {
  code: string;
  name: string;
  unit: string;
  aggregation: string;
  source: string;
  version: string;
  definition?: string | null;
  limitations?: string | null;
}

export interface MetricBreakdownItem {
  objectKey: string;
  value: number | null;
}

export interface MetricBreakdown {
  code: string;
  unit: string;
  dimension: string;
  items: MetricBreakdownItem[];
}

export interface MetricSeriesPoint {
  datasetVersion: string;
  asOf: string | null;
  value: number | null;
}

export interface MetricSeries {
  code: string;
  unit: string;
  points: MetricSeriesPoint[];
}

export interface AnalysisItem {
  id: number;
  question: string;
  answer?: string | null;
  sessionId?: number | null;
  runId?: number | null;
  datasetVersionId?: number | null;
  status?: string;
  createdAt?: string;
}

export interface ActionItem {
  id: number;
  findingId?: number | null;
  datasetVersionId?: number | null;
  title: string;
  owner?: string | null;
  dueDate?: string | null;
  measure?: string | null;
  status: string;
  evidenceNote?: string | null;
  verification?: string | null;
  createdAt?: string;
}

export interface AuditItem {
  id: number;
  action: string;
  objectType?: string | null;
  objectId?: string | null;
  detail?: string | null;
  username?: string | null;
  createdAt?: string;
}

export interface KnowledgeItem {
  id: number;
  title: string;
  category?: string | null;
  department?: string | null;
  summary?: string | null;
  content?: string | null;
  applicableConditions?: string | null;
  status: string;
  version?: number;
  ownerName?: string | null;
  publishedAt?: string | null;
  createdAt?: string;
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

export interface DatasetItem {
  id: number;
  name: string;
  entity?: string | null;
  status: string;
  versionCount: number;
  latestVersion?: string | null;
  latestStatus?: string | null;
  latestAsOf?: string | null;
  rowCount?: number | null;
  updatedAt?: string | null;
}

export interface DatasetVersionItem {
  id: number;
  datasetId: number;
  datasetName?: string | null;
  version: string;
  status: string;
  asOf?: string | null;
  rowCount?: number | null;
  createdByName?: string | null;
  createdAt?: string | null;
}

export interface ModelEntity {
  name: string;
  keyField: string;
  fields: string[];
}

export interface ModelRelation {
  from: string;
  to: string;
  key: string;
  description: string;
}

export interface ModelSummary {
  datasetVersionId?: number | null;
  datasetVersion?: string | null;
  entities: ModelEntity[];
  fields: FieldMapping[];
  metrics: MetricDefinition[];
  relations: ModelRelation[];
}

export interface MethodItem {
  id: number;
  name: string;
  category?: string | null;
  description?: string | null;
  steps: string[];
  applicableScope?: string | null;
  evidenceRequirements?: string | null;
  status: string;
  version: number;
  ownerName?: string | null;
  createdAt?: string;
}

export interface MethodStepResult {
  index: number;
  title: string;
  status: string;
  note?: string | null;
}

export interface MethodRun {
  methodId: number;
  methodName: string;
  methodVersion: number;
  datasetVersionId: number;
  steps: MethodStepResult[];
  gaps: string[];
}

export interface ScenarioAssumptions {
  priceChangePct?: number | null;
  volumeChangePct?: number | null;
  costChangePct?: number | null;
}

export interface ScenarioResult {
  datasetVersionId: number;
  baseRevenue: number;
  scenarioRevenue: number;
  revenueDelta: number;
  baseGrossProfit: number;
  scenarioGrossProfit: number;
  grossProfitDelta: number;
  scenarioMargin: number | null;
  notes: string[];
}

export interface ScenarioItem {
  id: number;
  name: string;
  datasetVersionId: number;
  assumptions: ScenarioAssumptions;
  result: ScenarioResult;
  status: string;
  createdByName?: string | null;
  createdAt?: string;
}

export interface ReadinessDimension {
  code: string;
  status: string;
  detail: string;
}

export interface Readiness {
  datasetVersionId: number;
  datasetVersion: string;
  score: number;
  dimensions: ReadinessDimension[];
  gaps: string[];
}

export interface TraceRow {
  rowNo: number;
  data: string;
}

export interface DeliveryItem {
  objectKey: string;
  lineCount: number;
  delivered: number;
  onTime: number;
  onTimeRate: number | null;
}

export interface CashflowItem {
  objectKey: string;
  receivable: number;
  current: number;
  days1To30: number;
  days31To60: number;
  daysOver60: number;
}

export interface StrategySignal {
  code: string;
  severity: string;
  objectKey?: string | null;
  amount?: number | null;
}

export interface StrategyResult {
  datasetVersionId: number;
  signals: StrategySignal[];
}

export interface BudgetItem {
  id: number;
  budgetYear: number;
  department: string;
  metricCode: string;
  targetValue: number | null;
  actualValue: number | null;
  variance: number | null;
  version: number;
  status: string;
  remark?: string | null;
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

export function getMetric(
  token: string,
  code: string,
  datasetVersionId: number,
) {
  return api<MetricResult>(`${BASE}/metrics/${code}`, {
    method: 'GET',
    params: { datasetVersionId },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getMetricDefinitions(token: string) {
  return api<MetricDefinition[]>(`${BASE}/metrics`, {
    method: 'GET',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getMetricSeries(
  token: string,
  code: string,
  datasetVersionId: number,
) {
  return api<MetricSeries>(`${BASE}/metrics/${code}/series`, {
    method: 'GET',
    params: { datasetVersionId },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getMetricBreakdown(
  token: string,
  code: string,
  datasetVersionId: number,
  dimension = 'order_line',
) {
  return api<MetricBreakdown>(`${BASE}/metrics/${code}/breakdown`, {
    method: 'GET',
    params: { datasetVersionId, dimension },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getAnalyses(token: string) {
  return api<AnalysisItem[]>(`${BASE}/analyses`, {
    method: 'GET',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getAnalysis(token: string, id: number) {
  return api<AnalysisItem>(`${BASE}/analyses/${id}`, {
    method: 'GET',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function createAnalysis(
  token: string,
  body: {
    question: string;
    answer: string;
    sessionId?: number;
    runId?: number;
    datasetVersionId?: number;
  },
) {
  return api<AnalysisItem>(`${BASE}/analyses`, {
    method: 'POST',
    data: body,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getActions(token: string, status?: string) {
  return api<ActionItem[]>(`${BASE}/actions`, {
    method: 'GET',
    params: status ? { status } : undefined,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function createAction(
  token: string,
  body: {
    title: string;
    findingId?: number;
    datasetVersionId?: number;
    owner?: string;
    dueDate?: string;
    measure?: string;
    evidenceNote?: string;
    verification?: string;
  },
) {
  return api<ActionItem>(`${BASE}/actions`, {
    method: 'POST',
    data: body,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function updateActionStatus(
  token: string,
  actionId: number,
  status: string,
) {
  return api<ActionItem>(`${BASE}/actions/${actionId}`, {
    method: 'PATCH',
    data: { status },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getAudit(token: string, limit = 50) {
  return api<AuditItem[]>(`${BASE}/audit`, {
    method: 'GET',
    params: { limit },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getKnowledge(token: string, keyword?: string) {
  return api<KnowledgeItem[]>(`${BASE}/knowledge`, {
    method: 'GET',
    params: keyword ? { keyword } : undefined,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function createKnowledge(
  token: string,
  body: {
    title: string;
    category?: string;
    department?: string;
    summary?: string;
    content?: string;
    applicableConditions?: string;
  },
) {
  return api<KnowledgeItem>(`${BASE}/knowledge`, {
    method: 'POST',
    data: body,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function publishKnowledge(token: string, id: number) {
  return api<KnowledgeItem>(`${BASE}/knowledge/${id}/publish`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function updateKnowledgeStatus(
  token: string,
  id: number,
  status: string,
) {
  return api<KnowledgeItem>(`${BASE}/knowledge/${id}`, {
    method: 'PATCH',
    data: { status },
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
  body: {
    period: string;
    datasetVersionId?: number;
    scope?: string;
    templateId?: number;
    sections?: string[];
  },
) {
  return api<ReportItem>(`${BASE}/reports`, {
    method: 'POST',
    data: body,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getReportTemplates(token: string) {
  return api<ReportTemplateItem[]>(`${BASE}/report-templates`, {
    method: 'GET',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function createReportTemplate(
  token: string,
  body: {
    name: string;
    scope?: string;
    sections: string[];
    remark?: string;
  },
) {
  return api<ReportTemplateItem>(`${BASE}/report-templates`, {
    method: 'POST',
    data: body,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function publishReportTemplate(token: string, id: number) {
  return api<ReportTemplateItem>(`${BASE}/report-templates/${id}/publish`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function compareReport(
  token: string,
  reportId: number,
  againstId: number,
) {
  return api<ReportCompare>(`${BASE}/reports/${reportId}/compare`, {
    method: 'GET',
    params: { againstId },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getDatasets(token: string) {
  return api<DatasetItem[]>(`${BASE}/datasets`, {
    method: 'GET',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getDatasetVersions(token: string, datasetId?: number) {
  return api<DatasetVersionItem[]>(`${BASE}/datasets/versions`, {
    method: 'GET',
    params: datasetId ? { datasetId } : undefined,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function publishDatasetVersion(token: string, id: number) {
  return api<DatasetVersionItem>(`${BASE}/datasets/versions/${id}/publish`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getModelSummary(token: string, datasetVersionId?: number) {
  return api<ModelSummary>(`${BASE}/model/summary`, {
    method: 'GET',
    params: datasetVersionId ? { datasetVersionId } : undefined,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getMethods(token: string, keyword?: string) {
  return api<MethodItem[]>(`${BASE}/methods`, {
    method: 'GET',
    params: keyword ? { keyword } : undefined,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function createMethod(
  token: string,
  body: {
    name: string;
    category?: string;
    description?: string;
    steps: string[];
    applicableScope?: string;
    evidenceRequirements?: string;
  },
) {
  return api<MethodItem>(`${BASE}/methods`, {
    method: 'POST',
    data: body,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function publishMethod(token: string, id: number) {
  return api<MethodItem>(`${BASE}/methods/${id}/publish`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function runMethod(token: string, id: number, datasetVersionId: number) {
  return api<MethodRun>(`${BASE}/methods/${id}/run`, {
    method: 'POST',
    params: { datasetVersionId },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getScenarios(token: string) {
  return api<ScenarioItem[]>(`${BASE}/scenarios`, {
    method: 'GET',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function previewScenario(
  token: string,
  body: {
    name: string;
    datasetVersionId: number;
    priceChangePct?: number;
    volumeChangePct?: number;
    costChangePct?: number;
  },
) {
  return api<ScenarioResult>(`${BASE}/scenarios/preview`, {
    method: 'POST',
    data: body,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function saveScenario(
  token: string,
  body: {
    name: string;
    datasetVersionId: number;
    priceChangePct?: number;
    volumeChangePct?: number;
    costChangePct?: number;
  },
) {
  return api<ScenarioItem>(`${BASE}/scenarios`, {
    method: 'POST',
    data: body,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getReadiness(token: string, datasetVersionId: number) {
  return api<Readiness>(`${BASE}/readiness`, {
    method: 'GET',
    params: { datasetVersionId },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function searchTrace(
  token: string,
  datasetVersionId: number,
  keyword?: string,
) {
  return api<TraceRow[]>(`${BASE}/trace`, {
    method: 'GET',
    params: { datasetVersionId, keyword },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getDeliveries(token: string, datasetVersionId: number) {
  return api<DeliveryItem[]>(`${BASE}/trace/deliveries`, {
    method: 'GET',
    params: { datasetVersionId },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getCashflow(token: string, datasetVersionId: number) {
  return api<CashflowItem[]>(`${BASE}/trace/cashflow`, {
    method: 'GET',
    params: { datasetVersionId },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getStrategy(token: string, datasetVersionId: number) {
  return api<StrategyResult>(`${BASE}/strategy`, {
    method: 'GET',
    params: { datasetVersionId },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getBudgets(
  token: string,
  year?: number,
  datasetVersionId?: number,
) {
  return api<BudgetItem[]>(`${BASE}/budgets`, {
    method: 'GET',
    params: { year, datasetVersionId },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function createBudget(
  token: string,
  body: {
    budgetYear: number;
    department?: string;
    metricCode: string;
    targetValue: number;
    remark?: string;
  },
) {
  return api<BudgetItem>(`${BASE}/budgets`, {
    method: 'POST',
    data: body,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function updateBudgetStatus(token: string, id: number, status: string) {
  return api<BudgetItem>(`${BASE}/budgets/${id}`, {
    method: 'PATCH',
    data: { status },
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
