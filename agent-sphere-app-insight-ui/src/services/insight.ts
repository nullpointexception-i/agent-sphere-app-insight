import { request } from '@umijs/max';
import { insightApiBase } from '@/shell/runtimeConfig';
import { api } from './apiClient';
import type { PublishedVersion } from './monthlyReleaseApi';

// Domain clients live in sibling modules; re-exports keep existing callers unchanged.
export * from './monthlyReleaseApi';
export * from './outlineApi';
export * from './rankingApi';
export * from './reportTemplateApi';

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

export type SalesUnit = 'CNY' | 'FEN' | 'WAN_CNY';

export const BUSINESS_TABLES = [
  'sales',
  'cost',
  'expense',
  'after_sales',
  'budget',
  'inventory',
  'picking',
] as const;
export type BusinessTable = (typeof BUSINESS_TABLES)[number];

export interface SalesMapping {
  tableType?: BusinessTable;
  sheet: string;
  headerRow: number;
  columns: Record<string, number>;
  units: Record<string, SalesUnit>;
  layout: string;
}

export interface SalesSummary {
  period: string;
  rowCount: number;
  grossGmv: number;
  refundAmount: number;
  sourceRows: number[];
}

export interface BusinessDatePeriod {
  period: string;
  rowCount: number;
  sourceRows: number[];
}

export interface BusinessDateReview {
  source: string;
  column?: number | null;
  period?: string | null;
  candidatePeriods: string[];
  periods: BusinessDatePeriod[];
  issues: { code: string; field?: string | null; row?: number | null }[];
}

export interface WorkbookPreview {
  financeSummaries?: (BusinessDatePeriod & { amount: number })[];
  fulfillmentSummaries?: (BusinessDatePeriod & {
    totals: Record<string, number>;
  })[];
  costSummary?: BusinessDatePeriod & {
    materialCost: number;
    laborCost: number;
    manufacturingOverhead: number;
  };
  fileName: string;
  sheets: PreviewSheet[];
  sales: {
    suggested: boolean;
    reused: boolean;
    sheetNames: string[];
    mapping: SalesMapping;
    issues: { code: string; field?: string | null; row?: number | null }[];
    summary?: SalesSummary | null;
    monthlySummaries?: SalesSummary[];
    businessDate?: BusinessDateReview | null;
  };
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
  ownerDepartment?: string | null;
  ownerName?: string | null;
  dueDate?: string | null;
  createdAt?: string | null;
}

export interface EvidenceItem {
  id: number;
  sourceTable: string;
  sourceObject: string;
  queryRef: string;
  objectType?: string | null;
  objectKey?: string | null;
  recalculation?: string | null;
  createdAt?: string | null;
}

export interface ReportComparisonPoint {
  period?: string | null;
  status?: string | null;
  reason?: string | null;
  value?: number | null;
  unit?: string | null;
  resultId?: number | null;
  datasetVersionId?: number | null;
  datasetVersion?: string | null;
  asOf?: string | null;
  metricVersion?: string | null;
  formulaSnapshot?: string | null;
  scopeType?: string | null;
  scopeKey?: string | null;
  sourceVersionIds?: Record<string, number> | null;
  benchmarkId?: number | null;
  benchmarkType?: string | null;
  name?: string | null;
  source?: string | null;
  version?: string | null;
  delta?: number | null;
  relativeChange?: number | null;
  percentagePoints?: number | null;
  changeReason?: string | null;
}

export interface ReportMetricComparison {
  previous?: ReportComparisonPoint | null;
  yearAgo?: ReportComparisonPoint | null;
  benchmark?: ReportComparisonPoint | null;
  benchmarks?: ReportComparisonPoint[];
  target?: ReportComparisonPoint | null;
}

export interface ReportMetricSnapshot {
  code: string;
  unit?: string | null;
  value?: number | null;
  status?: string | null;
  reason?: string | null;
  resultId?: number | null;
  comparison?: ReportMetricComparison | null;
}

export interface ReportItem {
  id: number;
  period: string;
  scope: string;
  status: string;
  perspective?: string;
  datasetVersionId?: number | null;
  createdByName?: string | null;
  sectionTitles?: Record<string, string>;
  datasetVersion?: string;
  templateId?: number | null;
  templateName?: string | null;
  templateVersion?: number | null;
  sections?: string[] | null;
  jsonBody?: string;
  createdAt?: string;
  reviewStatus?: string | null;
  reviewedAt?: string | null;
  publishedAt?: string | null;
}

export interface ReportChapterReview {
  section: string;
  status: string;
  requiredMetricCodes: string[];
  missingMetricCodes: string[];
  reason?: string | null;
  remediation?: string | null;
}

export interface ReportReview {
  reportId: number;
  generationStatus: string;
  reviewStatus: string;
  decision: 'READY' | 'DRAFT_ONLY' | 'PROCESSING' | 'BLOCKED';
  hasValidFacts: boolean;
  canSubmitReview: boolean;
  canPublish: boolean;
  chapters: ReportChapterReview[];
  blockingReasons: string[];
}

export interface ReportMetricReference {
  resultId?: number | null;
  status?: string | null;
  unit?: string | null;
  metricVersion?: string | null;
}

export interface ReportMetricDelta {
  code: string;
  base: number | null;
  target: number | null;
  delta: number | null;
  percentagePoints?: number | null;
  baseMetric?: ReportMetricReference | null;
  targetMetric?: ReportMetricReference | null;
  reason?:
    | 'MISSING_METRIC'
    | 'MISSING_VALUE'
    | 'INCOMPARABLE_DEFINITION'
    | null;
}

export type ReportSummary = Pick<
  ReportItem,
  | 'id'
  | 'period'
  | 'perspective'
  | 'templateName'
  | 'templateVersion'
  | 'datasetVersion'
  | 'datasetVersionId'
  | 'sections'
  | 'sectionTitles'
>;

export interface ReportCompare {
  base: ReportSummary;
  target: ReportSummary;
  metrics: ReportMetricDelta[];
  baseFindingCount: number;
  targetFindingCount: number;
}

export interface FieldMapping {
  semanticField: string;
  physicalColumn: string;
  label?: string;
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
  toolCalls?: string | null;
  citations?: string | null;
}

export interface ActionItem {
  id: number;
  findingId?: number | null;
  planId?: number | null;
  datasetVersionId?: number | null;
  title: string;
  owner?: string | null;
  dueDate?: string | null;
  measure?: string | null;
  status: string;
  evidenceNote?: string | null;
  verification?: string | null;
  createdAt?: string;
  decisionStatus?: string | null;
  executionStatus?: string | null;
  effectStatus?: string | null;
  ownerDepartment?: string | null;
  sourceType?: string | null;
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
  createdByName?: string | null;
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
  tableType?: string | null;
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
  problem?: string | null;
  dataScope?: string | null;
  output?: string | null;
  humanReview?: string | null;
  status: string;
  version: number;
  ownerName?: string | null;
  reviewedBy?: string | null;
  reviewedAt?: string | null;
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
  scenarioType?: string | null;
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

export interface ReadinessCapability {
  code: string;
  have: number;
  need: number;
  gate: string;
}

export interface Readiness {
  datasetVersionId: number;
  datasetVersion: string;
  score: number;
  dimensions: ReadinessDimension[];
  capabilities?: ReadinessCapability[];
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
  return api<OverviewVO>(`${insightApiBase()}/overview`, {
    method: 'GET',
    params: Object.keys(params).length ? params : undefined,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function previewWorkbook(
  token: string,
  file: File,
  mapping?: SalesMapping | { sheet: string; headerRow?: number },
  options?: { period?: string },
) {
  const data = new FormData();
  data.append('file', file);
  if (mapping) data.append('salesMapping', JSON.stringify(mapping));
  if (options?.period) data.append('period', options.period);
  return api<WorkbookPreview>(`${insightApiBase()}/datasets/import/preview`, {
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
  return api<ImportResult>(`${insightApiBase()}/datasets/import`, {
    method: 'POST',
    data,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export interface ImportSheetResult {
  id: number;
  sheetName: string;
  datasetId?: number | null;
  datasetVersionId?: number | null;
  version?: string | null;
  rowCount: number;
  status: string;
  message?: string | null;
}

export interface ImportFileItem {
  id: number;
  fileName: string;
  sizeBytes: number;
  status: string;
  message?: string | null;
  sheetsTotal: number;
  sheetsSucceeded: number;
  sheetsFailed: number;
  jobId?: number | null;
  results: ImportSheetResult[];
  salesSummary?: SalesSummary | null;
  monthlySummaries?: SalesSummary[];
}

export interface ImportBatch {
  id: number;
  status: string;
  totalFiles: number;
  succeededFiles: number;
  failedFiles: number;
  importAllSheets: boolean;
  period?: string | null;
  message?: string | null;
  createdByName?: string | null;
  createdAt?: string | null;
  finishedAt?: string | null;
  files: ImportFileItem[];
}

export function uploadWorkbookBatch(
  token: string,
  files: File[],
  options?: {
    period?: string;
    importAllSheets?: boolean;
    packCode?: string;
    autoBindPack?: boolean;
    salesMappings?: (SalesMapping | null)[];
    onProgress?: (percent: number) => void;
  },
) {
  const data = new FormData();
  files.forEach((file) => {
    data.append('files', file);
  });
  if (options?.period) data.append('period', options.period);
  data.append('importAllSheets', String(options?.importAllSheets ?? true));
  if (options?.packCode) data.append('packCode', options.packCode);
  if (options?.autoBindPack) data.append('autoBindPack', 'true');
  if (options?.salesMappings) {
    data.append('salesMappings', JSON.stringify(options.salesMappings));
  }
  return api<ImportBatch>(`${insightApiBase()}/datasets/import/batch`, {
    method: 'POST',
    data,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
    onUploadProgress: (event) => {
      if (!options?.onProgress) return;
      const total = event.total ?? 0;
      const percent = total > 0 ? Math.round((event.loaded / total) * 100) : 0;
      options.onProgress(Math.min(100, Math.max(0, percent)));
    },
  });
}

export function getImportBatch(token: string, id: number) {
  return api<ImportBatch>(`${insightApiBase()}/datasets/import/batches/${id}`, {
    method: 'GET',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getMetric(
  token: string,
  code: string,
  datasetVersionId: number,
) {
  return api<MetricResult>(`${insightApiBase()}/metrics/${code}`, {
    method: 'GET',
    params: { datasetVersionId },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getMetricDefinitions(token: string) {
  return api<MetricDefinition[]>(`${insightApiBase()}/metrics`, {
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
  return api<MetricSeries>(`${insightApiBase()}/metrics/${code}/series`, {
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
  return api<MetricBreakdown>(`${insightApiBase()}/metrics/${code}/breakdown`, {
    method: 'GET',
    params: { datasetVersionId, dimension },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getAnalyses(token: string) {
  return api<AnalysisItem[]>(`${insightApiBase()}/analyses`, {
    method: 'GET',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getAnalysis(token: string, id: number) {
  return api<AnalysisItem>(`${insightApiBase()}/analyses/${id}`, {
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
    toolCalls?: string;
    citations?: string;
  },
) {
  return api<AnalysisItem>(`${insightApiBase()}/analyses`, {
    method: 'POST',
    data: body,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getActions(token: string, status?: string) {
  return api<ActionItem[]>(`${insightApiBase()}/actions`, {
    method: 'GET',
    params: status ? { status } : undefined,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function createActionsFromNotes(
  token: string,
  body: { notes: string; datasetVersionId?: number },
) {
  return api<ActionItem[]>(`${insightApiBase()}/actions/from-notes`, {
    method: 'POST',
    data: body,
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
    planId?: number;
  },
) {
  return api<ActionItem>(`${insightApiBase()}/actions`, {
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
  return api<ActionItem>(`${insightApiBase()}/actions/${actionId}`, {
    method: 'PATCH',
    data: { status },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getAudit(token: string, limit = 50) {
  return api<AuditItem[]>(`${insightApiBase()}/audit`, {
    method: 'GET',
    params: { limit },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getKnowledge(
  token: string,
  keyword?: string,
  category?: string,
  status?: string,
) {
  const params: Record<string, string> = {};
  if (keyword) params.keyword = keyword;
  if (category) params.category = category;
  if (status) params.status = status;
  return api<KnowledgeItem[]>(`${insightApiBase()}/knowledge`, {
    method: 'GET',
    params,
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
  return api<KnowledgeItem>(`${insightApiBase()}/knowledge`, {
    method: 'POST',
    data: body,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getKnowledgeFavorites(token: string) {
  return api<number[]>(`${insightApiBase()}/knowledge/favorites`, {
    method: 'GET',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function toggleKnowledgeFavorite(token: string, id: number) {
  return api<boolean>(`${insightApiBase()}/knowledge/${id}/favorite`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export interface KnowledgeUsageItem {
  id: number;
  scene: string;
  userName?: string | null;
  createdAt?: string | null;
}

export function getKnowledgeUsage(token: string, id: number) {
  return api<KnowledgeUsageItem[]>(
    `${insightApiBase()}/knowledge/${id}/usage`,
    {
      method: 'GET',
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export function recordKnowledgeUsage(token: string, id: number, scene: string) {
  return api<boolean>(`${insightApiBase()}/knowledge/${id}/usage`, {
    method: 'POST',
    params: { scene },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function publishKnowledge(token: string, id: number) {
  return api<KnowledgeItem>(`${insightApiBase()}/knowledge/${id}/publish`, {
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
  return api<KnowledgeItem>(`${insightApiBase()}/knowledge/${id}`, {
    method: 'PATCH',
    data: { status },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getFindings(
  token: string,
  datasetVersionId: number,
  ruleId?: string,
  status?: string,
) {
  const params: Record<string, string | number> = { datasetVersionId };
  if (ruleId) params.ruleId = ruleId;
  if (status) params.status = status;
  return api<FindingItem[]>(`${insightApiBase()}/findings`, {
    method: 'GET',
    params,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function scanFindings(token: string, datasetVersionId: number) {
  return api<FindingItem[]>(`${insightApiBase()}/findings/scan`, {
    method: 'POST',
    params: { datasetVersionId },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getEvidence(token: string, findingId: number) {
  return api<EvidenceItem[]>(
    `${insightApiBase()}/findings/${findingId}/evidence`,
    {
      method: 'GET',
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export function updateFindingStatus(
  token: string,
  findingId: number,
  status: string,
) {
  return api<FindingItem>(`${insightApiBase()}/findings/${findingId}`, {
    method: 'PATCH',
    data: { status },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function assignFinding(
  token: string,
  findingId: number,
  body: {
    ownerName?: string;
    ownerDepartment?: string;
    dueDate?: string;
  },
) {
  return api<FindingItem>(
    `${insightApiBase()}/findings/${findingId}/assignment`,
    {
      method: 'POST',
      data: body,
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export const REPORT_HISTORY_LIMIT = 50;
export type ReportHistoryQuery = {
  period?: string;
  perspective?: string;
  reviewStatus?: string;
  beforeId?: number;
};

export function getReports(token: string, query: ReportHistoryQuery = {}) {
  return api<ReportItem[]>(`${insightApiBase()}/reports`, {
    method: 'GET',
    params: query,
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
    knowledgeIds?: number[];
    packCode?: string;
    metricResultIds?: number[];
  },
) {
  return api<ReportItem>(`${insightApiBase()}/reports`, {
    method: 'POST',
    data: body,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export const REPORT_PERSPECTIVES = [
  'ENTERPRISE',
  'SALES',
  'MANUFACTURING',
] as const;

export interface ReportPerspective {
  code: (typeof REPORT_PERSPECTIVES)[number];
  sections: string[];
}

export async function getReportPerspectives(token: string) {
  const catalog = await api<ReportPerspective[]>(
    `${insightApiBase()}/reports/perspectives`,
    {
      method: 'GET',
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
  return REPORT_PERSPECTIVES.map((code) => {
    const view = catalog.find((item) => item.code === code);
    if (
      !view ||
      !Array.isArray(view.sections) ||
      !view.sections.length ||
      !view.sections.every((item) => typeof item === 'string' && item.trim()) ||
      new Set(view.sections).size !== view.sections.length
    ) {
      throw new Error('Invalid monthly report catalog');
    }
    return view;
  });
}

export function getReport(token: string, id: number) {
  return api<ReportItem>(`${insightApiBase()}/reports/${id}`, {
    method: 'GET',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getReportReview(token: string, id: number) {
  return api<ReportReview>(`${insightApiBase()}/reports/${id}/review`, {
    method: 'GET',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function compareReport(
  token: string,
  reportId: number,
  againstId: number,
) {
  return api<ReportCompare>(`${insightApiBase()}/reports/${reportId}/compare`, {
    method: 'GET',
    params: { againstId },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export interface PageCapability {
  pageKey: string;
  available: boolean;
  requiredPack?: string | null;
  requiredCapabilities?: string[];
  missing?: string[];
  nextAction?: string | null;
}

export function getPageCapability(
  token: string,
  pageKey: string,
  packCode: string,
) {
  return api<PageCapability>(
    `${insightApiBase()}/pages/${encodeURIComponent(pageKey)}/state`,
    {
      method: 'GET',
      params: { packCode },
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export interface InsightObjectType {
  id: number;
  typeCode: string;
  name: string;
  grain?: string | null;
  status?: string | null;
}

export interface ObjectTrace {
  ref?: Record<string, unknown> | null;
  outgoing?: Array<Record<string, unknown>>;
  incoming?: Array<Record<string, unknown>>;
}

export function getObjectTypes(token: string, packCode: string) {
  return api<InsightObjectType[]>(`${insightApiBase()}/objects/types`, {
    method: 'GET',
    params: { packCode },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getObjectTrace(
  token: string,
  packCode: string,
  type: string,
  key: string,
) {
  return api<ObjectTrace>(`${insightApiBase()}/objects/trace`, {
    method: 'GET',
    params: { packCode, type, key },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getDatasets(token: string) {
  return api<DatasetItem[]>(`${insightApiBase()}/datasets`, {
    method: 'GET',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getDatasetVersions(token: string, datasetId?: number) {
  return api<DatasetVersionItem[]>(`${insightApiBase()}/datasets/versions`, {
    method: 'GET',
    params: datasetId ? { datasetId } : undefined,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getModelSummary(token: string, datasetVersionId?: number) {
  return api<ModelSummary>(`${insightApiBase()}/model/summary`, {
    method: 'GET',
    params: datasetVersionId ? { datasetVersionId } : undefined,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getMethods(token: string, keyword?: string) {
  return api<MethodItem[]>(`${insightApiBase()}/methods`, {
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
    problem?: string;
    dataScope?: string;
    output?: string;
    humanReview?: string;
  },
) {
  return api<MethodItem>(`${insightApiBase()}/methods`, {
    method: 'POST',
    data: body,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export interface MethodVersionItem {
  id: number;
  version: number;
  createdByName?: string | null;
  createdAt?: string | null;
}

export function getMethodVersions(token: string, id: number) {
  return api<MethodVersionItem[]>(
    `${insightApiBase()}/methods/${id}/versions`,
    {
      method: 'GET',
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export function seedMethods(token: string) {
  return api<number>(`${insightApiBase()}/methods/seed`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function publishMethod(token: string, id: number) {
  return api<MethodItem>(`${insightApiBase()}/methods/${id}/publish`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function runMethod(token: string, id: number, datasetVersionId: number) {
  return api<MethodRun>(`${insightApiBase()}/methods/${id}/run`, {
    method: 'POST',
    params: { datasetVersionId },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getScenarios(token: string) {
  return api<ScenarioItem[]>(`${insightApiBase()}/scenarios`, {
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
    scenarioType?: string;
  },
) {
  return api<ScenarioResult>(`${insightApiBase()}/scenarios/preview`, {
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
    scenarioType?: string;
  },
) {
  return api<ScenarioItem>(`${insightApiBase()}/scenarios`, {
    method: 'POST',
    data: body,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getReadiness(token: string, datasetVersionId: number) {
  return api<Readiness>(`${insightApiBase()}/readiness`, {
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
  return api<TraceRow[]>(`${insightApiBase()}/trace`, {
    method: 'GET',
    params: { datasetVersionId, keyword },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getDeliveries(token: string, datasetVersionId: number) {
  return api<DeliveryItem[]>(`${insightApiBase()}/trace/deliveries`, {
    method: 'GET',
    params: { datasetVersionId },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getCashflow(token: string, datasetVersionId: number) {
  return api<CashflowItem[]>(`${insightApiBase()}/trace/cashflow`, {
    method: 'GET',
    params: { datasetVersionId },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getStrategy(token: string, datasetVersionId: number) {
  return api<StrategyResult>(`${insightApiBase()}/strategy`, {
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
  return api<BudgetItem[]>(`${insightApiBase()}/budgets`, {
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
  return api<BudgetItem>(`${insightApiBase()}/budgets`, {
    method: 'POST',
    data: body,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function updateBudgetStatus(token: string, id: number, status: string) {
  return api<BudgetItem>(`${insightApiBase()}/budgets/${id}`, {
    method: 'PATCH',
    data: { status },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getMappings(token: string, datasetVersionId: number) {
  return api<FieldMapping[]>(
    `${insightApiBase()}/datasets/${datasetVersionId}/mappings`,
    {
      method: 'GET',
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export function saveMappings(
  token: string,
  datasetVersionId: number,
  mappings: FieldMapping[],
) {
  return api<FieldMapping[]>(
    `${insightApiBase()}/datasets/${datasetVersionId}/mappings`,
    {
      method: 'PUT',
      data: mappings,
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export function getReportHtml(token: string, reportId: number) {
  return request<string>(`${insightApiBase()}/reports/${reportId}/html`, {
    method: 'GET',
    responseType: 'text',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function downloadReportHtml(
  token: string,
  reportId: number,
  reporter?: string,
) {
  const name = reporter?.trim();
  return request<Blob>(`${insightApiBase()}/reports/${reportId}/html`, {
    method: 'GET',
    params: name ? { reporter: name } : undefined,
    responseType: 'blob',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getJobs(token: string, status?: string) {
  return api<JobItem[]>(`${insightApiBase()}/jobs`, {
    method: 'GET',
    params: status ? { status } : undefined,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function cancelJob(token: string, jobId: number) {
  return api<JobItem>(`${insightApiBase()}/jobs/${jobId}/cancel`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getQuality(token: string, datasetVersionId: number) {
  return api<QualityCheckItem[]>(
    `${insightApiBase()}/datasets/${datasetVersionId}/quality`,
    {
      method: 'GET',
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export function runQuality(token: string, datasetVersionId: number) {
  return api<QualityCheckItem[]>(
    `${insightApiBase()}/datasets/${datasetVersionId}/quality`,
    {
      method: 'POST',
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export function getDatasources(token: string) {
  return api<DatasourceItem[]>(`${insightApiBase()}/datasources`, {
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
    `${insightApiBase()}/datasources/jdbc`,
    {
      method: 'POST',
      data: body,
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export interface PackMetricDefinition {
  id?: number | null;
  code: string;
  name: string;
  unit: string;
  aggregation: string;
  formula: string;
  grain: string;
  timeBasis: string;
  kind: string;
  department?: string | null;
  definition?: string | null;
  limitations?: string | null;
  tags?: string[];
  version: string;
  status?: string | null;
}

export interface PackMetricSeriesPoint {
  resultId?: number | null;
  period: string;
  value: number | null;
  datasetVersionId?: number | null;
}

export interface PackMetricSeries {
  code: string;
  name: string;
  unit: string;
  points: PackMetricSeriesPoint[];
}

export interface PackMetricResult {
  id: number;
  packCode: string;
  formulaSnapshot?: string | null;
  numerator?: number | null;
  denominator?: number | null;
  basis?: {
    rowCount?: number | null;
    inputs?: Record<string, number | null> | null;
    sourceVersionIds?: Record<string, number> | null;
    source?: { fileName: string; sheetName?: string | null } | null;
  } | null;
  reason?: string | null;
  metricCode: string;
  metricVersion: string;
  datasetVersionId: number;
  period?: string | null;
  asOf?: string | null;
  scopeType: string;
  scopeKey?: string | null;
  value: number | null;
  unit?: string | null;
  status: string;
  createdAt?: string | null;
}

export function getPackMetricDefinitions(token: string, packCode: string) {
  return api<PackMetricDefinition[]>(
    `${insightApiBase()}/pack-metrics/definitions`,
    {
      method: 'GET',
      params: { packCode },
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export const COMPANY_SCOPE = 'ALL';
export class MetricResultConflict extends Error {}

function validatePerformance(
  results: PackMetricResult[],
  packCode: string,
  period: string,
  version: PublishedVersion,
) {
  const codes = new Set<string>();
  if (!Array.isArray(results)) throw new MetricResultConflict();
  for (const item of results) {
    if (
      !item?.metricCode ||
      !item.metricVersion ||
      !Number.isSafeInteger(item.id) ||
      item.id <= 0 ||
      item.packCode !== packCode ||
      item.period !== period ||
      item.asOf !== version.asOf ||
      item.datasetVersionId !== version.id ||
      item.scopeType !== COMPANY_SCOPE ||
      item.scopeKey != null ||
      codes.has(item.metricCode)
    ) {
      throw new MetricResultConflict();
    }
    codes.add(item.metricCode);
  }
  return results;
}

export async function getMetricPerformance(
  token: string,
  packCode: string,
  period: string,
  version: PublishedVersion,
) {
  const results = await api<PackMetricResult[]>(
    `${insightApiBase()}/pack-metrics/performance`,
    {
      method: 'GET',
      params: { packCode, period, datasetVersionId: version.id },
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
  return validatePerformance(results, packCode, period, version);
}

export interface CostRow {
  rowNo: number;
  productCode: string;
  materialCost: number;
  laborCost: number;
  manufacturingOverhead: number;
}

export interface LedgerPage<Row> {
  resultId: number;
  period: string;
  asOf: string;
  datasetVersionId: number;
  source: { fileName: string; sheetName: string };
  total: number;
  page: number;
  size: number;
  rows: Row[];
}

export interface CostRows extends LedgerPage<CostRow> {
  costVersionId: number;
}

export interface ExpenseRow {
  rowNo: number;
  subject?: string | null;
  type?: string | null;
  serviceNo?: string | null;
  amount: number;
}

export interface ExpenseRows extends LedgerPage<ExpenseRow> {
  component: string;
  sourceVersionId: number;
}

const LEDGER_PAGE_SIZE = 20;
export const SERVICE_FEE = 'after_sales_fee';

function checkLedgerPage(
  data: LedgerPage<{ rowNo: number }>,
  result: PackMetricResult,
  page: number,
) {
  if (
    data?.resultId !== result.id ||
    !data.period ||
    data.period !== result.period ||
    !data.asOf ||
    data.asOf !== result.asOf ||
    data.datasetVersionId !== result.datasetVersionId ||
    !data.source?.fileName ||
    !data.source.sheetName ||
    data.page !== page ||
    data.size !== LEDGER_PAGE_SIZE ||
    !Number.isSafeInteger(data.total) ||
    data.total < 1 ||
    !Array.isArray(data.rows) ||
    data.rows.length !==
      Math.min(data.size, data.total - (page - 1) * data.size) ||
    data.rows.some((row) => !Number.isSafeInteger(row?.rowNo) || row.rowNo < 1)
  )
    throw new MetricResultConflict();
}

export async function getExpenseRows(
  token: string,
  result: PackMetricResult,
  component: string,
  page: number,
) {
  const service = component === SERVICE_FEE;
  const expected =
    result.basis?.sourceVersionIds?.[service ? 'after_sales' : 'expense'];
  if (!expected || !Number.isFinite(result.basis?.inputs?.[component]))
    throw new MetricResultConflict();
  const data = await api<ExpenseRows>(
    `${insightApiBase()}/pack-metrics/results/${result.id}/expense-rows`,
    {
      method: 'GET',
      params: { component, page, size: LEDGER_PAGE_SIZE },
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
  checkLedgerPage(data, result, page);
  if (
    data.component !== component ||
    data.sourceVersionId !== expected ||
    data.rows.some(
      (row) =>
        !Number.isFinite(row.amount) ||
        (service
          ? row.serviceNo != null && typeof row.serviceNo !== 'string'
          : !row.subject?.trim() || !row.type?.trim()),
    )
  )
    throw new MetricResultConflict();
  return data;
}

export async function getCostRows(
  token: string,
  result: PackMetricResult,
  page: number,
) {
  const data = await api<CostRows>(
    `${insightApiBase()}/pack-metrics/results/${result.id}/cost-rows`,
    {
      method: 'GET',
      params: { page, size: LEDGER_PAGE_SIZE },
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
  checkLedgerPage(data, result, page);
  if (
    data.costVersionId !== result.basis?.sourceVersionIds?.cost ||
    data.rows.some(
      (row) =>
        typeof row.productCode !== 'string' ||
        !row.productCode.trim() ||
        !Number.isFinite(row.materialCost) ||
        !Number.isFinite(row.laborCost) ||
        !Number.isFinite(row.manufacturingOverhead),
    )
  )
    throw new MetricResultConflict();
  return data;
}

export function getMetricResult(token: string, resultId: number) {
  return api<PackMetricResult>(
    `${insightApiBase()}/pack-metrics/results/${resultId}`,
    {
      method: 'GET',
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export async function executePackMetric(
  token: string,
  code: string,
  packCode: string,
  period: string,
  version: PublishedVersion,
) {
  const result = await api<PackMetricResult>(
    `${insightApiBase()}/pack-metrics/${encodeURIComponent(code)}/execute`,
    {
      method: 'POST',
      params: { packCode, period, datasetVersionId: version.id },
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
  validatePerformance([result], packCode, period, version);
  if (result.metricCode !== code) throw new MetricResultConflict();
  return result;
}

export function executePackMetricAuto(
  token: string,
  code: string,
  packCode: string,
  period?: string,
) {
  return api<PackMetricResult>(
    `${insightApiBase()}/pack-metrics/${code}/execute-auto`,
    {
      method: 'POST',
      params: { packCode, period },
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export interface MetricGoal {
  id: number;
  metricCode: string;
  period: string;
  department?: string | null;
  targetValue: number;
  unit?: string | null;
  source?: string | null;
  status: string;
  approvedAt?: string | null;
}

export function getMetricGoals(
  token: string,
  period: string,
  metricCode?: string,
) {
  return api<MetricGoal[]>(`${insightApiBase()}/metric-goals`, {
    method: 'GET',
    params: { period, ...(metricCode ? { metricCode } : {}) },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function createMetricGoal(
  token: string,
  body: {
    metricCode: string;
    period: string;
    department?: string;
    targetValue: number;
    unit?: string;
    source?: string;
  },
) {
  return api<MetricGoal>(`${insightApiBase()}/metric-goals`, {
    method: 'POST',
    data: body,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function approveMetricGoal(token: string, id: number) {
  return api<MetricGoal>(`${insightApiBase()}/metric-goals/${id}/approve`, {
    method: 'PATCH',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export interface MetricBenchmark {
  id: number;
  metricCode: string;
  scopeType: string;
  scopeKey?: string | null;
  benchmarkType: string;
  name: string;
  value?: number | null;
  source?: string | null;
  startPeriod: string;
  endPeriod?: string | null;
  status: string;
}

export function getMetricBenchmarks(token: string, metricCode?: string) {
  return api<MetricBenchmark[]>(`${insightApiBase()}/metric-benchmarks`, {
    method: 'GET',
    params: metricCode ? { metricCode } : undefined,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function createMetricBenchmark(
  token: string,
  body: {
    metricCode: string;
    benchmarkType: string;
    name: string;
    value?: number;
    source?: string;
    startPeriod: string;
    endPeriod?: string;
    scopeType?: string;
    scopeKey?: string;
  },
) {
  return api<MetricBenchmark>(`${insightApiBase()}/metric-benchmarks`, {
    method: 'POST',
    data: body,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function createMetricDefinition(
  token: string,
  packCode: string,
  body: {
    code: string;
    name: string;
    unit?: string;
    aggregation?: string;
    formula: string;
    grain?: string;
    timeBasis?: string;
    department?: string;
    definition?: string;
    limitations?: string;
    tags?: string[];
  },
) {
  return api<number>(`${insightApiBase()}/metric-definitions`, {
    method: 'POST',
    params: { packCode },
    data: body,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function updateMetricDefinition(
  token: string,
  packCode: string,
  id: number,
  body: {
    code: string;
    name: string;
    unit?: string;
    aggregation?: string;
    formula: string;
    grain?: string;
    timeBasis?: string;
    department?: string;
    definition?: string;
    limitations?: string;
    tags?: string[];
  },
) {
  return api<boolean>(`${insightApiBase()}/metric-definitions/${id}`, {
    method: 'PUT',
    params: { packCode },
    data: body,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function publishMetricDefinition(
  token: string,
  packCode: string,
  id: number,
) {
  return api<boolean>(`${insightApiBase()}/metric-definitions/${id}/publish`, {
    method: 'PATCH',
    params: { packCode },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getMetricFavorites(token: string) {
  return api<string[]>(`${insightApiBase()}/metric-favorites`, {
    method: 'GET',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function addMetricFavorite(token: string, code: string) {
  return api<string[]>(
    `${insightApiBase()}/metric-favorites/${encodeURIComponent(code)}`,
    {
      method: 'POST',
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export function removeMetricFavorite(token: string, code: string) {
  return api<string[]>(
    `${insightApiBase()}/metric-favorites/${encodeURIComponent(code)}`,
    {
      method: 'DELETE',
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export function getPackMetricSeries(
  token: string,
  code: string,
  packCode: string,
  periods: string[],
  resultId?: number,
) {
  return api<PackMetricSeries>(
    `${insightApiBase()}/pack-metrics/${code}/series`,
    {
      method: 'POST',
      data: { packCode, periods, resultId },
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export function getPackMetricResults(
  token: string,
  packCode: string,
  metricCode?: string,
  period?: string,
) {
  const params: Record<string, string> = { packCode };
  if (metricCode) params.metricCode = metricCode;
  if (period) params.period = period;
  return api<PackMetricResult[]>(`${insightApiBase()}/pack-metrics/results`, {
    method: 'GET',
    params,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export interface PackManifestMetric {
  code: string;
  name: string;
  unit: string;
  kind: string;
  formula?: string | null;
}

export interface PackManifestObjectType {
  code: string;
  name: string;
  grain: string;
}

export interface PackManifestRule {
  code: string;
  name: string;
  grain: string;
}

export interface PackManifestPage {
  key: string;
  group: string;
  requires: string[];
  enabled?: boolean | null;
}

export interface PackManifestDataset {
  objectType: string;
  sheetName: string;
  grain: string;
}

export interface PackReportChapter {
  code: string;
  title: string;
  description?: string | null;
  renderer?: string | null;
  metricCodes?: string[];
  defaultSelected?: boolean | null;
  sort?: number | null;
}

export interface PackManifestView {
  code: string;
  name: string;
  version: string;
  compatibleCore: string;
  status: string;
  objectTypes: PackManifestObjectType[];
  metrics: PackManifestMetric[];
  rules: PackManifestRule[];
  reportChapters?: PackReportChapter[];
  pages: PackManifestPage[];
  datasets: PackManifestDataset[];
}

export function getPackManifest(token: string, packCode: string) {
  return api<PackManifestView>(`${insightApiBase()}/packs/${packCode}`, {
    method: 'GET',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function reviewReport(token: string, id: number, status: string) {
  return api<ReportItem>(`${insightApiBase()}/reports/${id}/review`, {
    method: 'PATCH',
    data: { status },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function updateActionLifecycle(
  token: string,
  actionId: number,
  body: {
    decisionStatus?: string;
    executionStatus?: string;
    effectStatus?: string;
  },
) {
  return api<ActionItem>(`${insightApiBase()}/actions/${actionId}/lifecycle`, {
    method: 'PATCH',
    data: body,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export interface ProposalItem {
  id: number;
  title: string;
  findingId?: number | null;
  scenarioId?: number | null;
  planId?: number | null;
  owner?: string | null;
  summary?: string | null;
  status: string;
  dueDate?: string | null;
  createdAt?: string;
}

export interface PlanItem {
  id: number;
  title: string;
  findingId?: number | null;
  owner?: string | null;
  period?: string | null;
  status: string;
  target?: string | null;
  measure?: string | null;
  actual?: string | null;
  feedbackNote?: string | null;
  feedbackAt?: string | null;
  createdAt?: string;
}

export function getProposals(token: string) {
  return api<ProposalItem[]>(`${insightApiBase()}/proposals`, {
    method: 'GET',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function createProposal(
  token: string,
  body: {
    title: string;
    owner?: string;
    summary?: string;
    dueDate?: string;
  },
) {
  return api<ProposalItem>(`${insightApiBase()}/proposals`, {
    method: 'POST',
    data: body,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function convertProposalToPlan(token: string, id: number) {
  return api<PlanItem>(`${insightApiBase()}/proposals/${id}/plan`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function createPlan(
  token: string,
  body: {
    title: string;
    findingId?: number;
    owner?: string;
    period?: string;
    target?: string;
    measure?: string;
  },
) {
  return api<PlanItem>(`${insightApiBase()}/plans`, {
    method: 'POST',
    data: body,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export interface PlanVersionItem {
  id: number;
  version: number;
  createdByName?: string | null;
  createdAt?: string | null;
}

export function getPlanVersions(token: string, id: number) {
  return api<PlanVersionItem[]>(`${insightApiBase()}/plans/${id}/versions`, {
    method: 'GET',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function submitPlanFeedback(
  token: string,
  id: number,
  body: { actual: string; note?: string },
) {
  return api<PlanItem>(`${insightApiBase()}/plans/${id}/feedback`, {
    method: 'POST',
    data: body,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export function getPlans(token: string, findingId?: number) {
  return api<PlanItem[]>(`${insightApiBase()}/plans`, {
    method: 'GET',
    params: findingId ? { findingId } : undefined,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export interface DataContractItem {
  id: number;
  code: string;
  name: string;
  scope?: string | null;
  version: string;
  status: string;
  updatedAt?: string | null;
}

export function getDataContracts(token: string, packCode: string) {
  return api<DataContractItem[]>(`${insightApiBase()}/data-contracts`, {
    method: 'GET',
    params: { packCode },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}
