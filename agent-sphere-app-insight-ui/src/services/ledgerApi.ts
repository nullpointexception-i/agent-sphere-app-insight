import { insightApiBase } from '@/shell/runtimeConfig';
import { api } from './apiClient';

export interface LedgerLandedTable {
  objectType: string;
  sheetName: string;
  nature?: string | null;
  period: string | null;
  datasetId: number;
  datasetVersionId: number;
  version: string;
  rowCount: number;
}

export interface LedgerImportResult {
  fileName: string;
  tablesImported: number;
  versionsCreated: number;
  rowsImported: number;
  tables: LedgerLandedTable[];
}

export interface LedgerSource {
  objectType: string;
  nature?: string | null;
  datasetVersionId: number;
  version: string;
  rowCount: number;
}

export interface LedgerRelease {
  datasetVersionId: number;
  version: string;
  period: string;
  baseVersionId: number;
  sources: LedgerSource[];
}

export interface LedgerReview {
  period: string | null;
  periods: string[];
  candidates: LedgerSource[];
  current: LedgerRelease | null;
  history: number[];
}

const ledgerPath = () => `${insightApiBase()}/ledger`;

const validSource = (source: LedgerSource) =>
  source?.datasetVersionId > 0 &&
  Boolean(source.objectType) &&
  Boolean(source.version) &&
  source.rowCount > 0;

function checkRelease(release: LedgerRelease, period: string | null) {
  if (
    !release?.datasetVersionId ||
    !release.version ||
    release.period !== period ||
    !Array.isArray(release.sources) ||
    !release.sources.length ||
    !release.sources.every(validSource)
  )
    throw new Error('Invalid ledger release');
  return release;
}

export async function importLedgerWorkbook(token: string, file: File) {
  const data = new FormData();
  data.append('file', file);
  const result = await api<LedgerImportResult>(`${ledgerPath()}/import`, {
    method: 'POST',
    data,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
  if (
    !result?.fileName ||
    !Number.isFinite(result.tablesImported) ||
    !Number.isFinite(result.versionsCreated) ||
    !Array.isArray(result.tables)
  )
    throw new Error('Invalid ledger import result');
  return result;
}

export async function getLedgerReview(token: string, period?: string) {
  const review = await api<LedgerReview>(`${ledgerPath()}/releases/review`, {
    method: 'GET',
    params: period ? { period } : undefined,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
  if (
    !Array.isArray(review?.periods) ||
    !Array.isArray(review.candidates) ||
    !review.candidates.every(validSource) ||
    !Array.isArray(review.history) ||
    (review.periods.length && !review.period)
  )
    throw new Error('Invalid ledger review');
  if (review.current !== null) checkRelease(review.current, review.period);
  return review;
}

export async function publishLedgerRelease(token: string, period: string) {
  const release = await api<LedgerRelease>(`${ledgerPath()}/releases`, {
    method: 'POST',
    params: { period },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
  return checkRelease(release, period);
}

export async function getLedgerRelease(token: string, id: number) {
  const release = await api<LedgerRelease>(`${ledgerPath()}/releases/${id}`, {
    method: 'GET',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
  if (release?.datasetVersionId !== id)
    throw new Error('Unexpected ledger release');
  return release;
}

export interface LedgerCard {
  code: string;
  name: string;
  category: string;
  value: number | null;
  unit: string | null;
  status: string;
  priorValue: number | null;
  target: number | null;
  direction: string;
  attainment: number | null;
  highRisk: boolean;
  reason: string | null;
  /** Frozen ratio operands and trailing values; absent on synthesized cards. */
  numerator?: number | null;
  denominator?: number | null;
  priorNumerator?: number | null;
  recent?: (number | null)[] | null;
}

export interface LedgerOverview {
  period: string;
  core: LedgerCard[];
  ratios: LedgerCard[];
}

export interface LedgerSeriesPoint {
  period: string;
  value: number | null;
  status: string;
  resultId: number | null;
}

export interface LedgerSeries {
  code: string;
  unit: string | null;
  points: LedgerSeriesPoint[];
}

export async function getLedgerOverview(token: string, period: string) {
  const overview = await api<LedgerOverview>(`${ledgerPath()}/overview`, {
    method: 'GET',
    params: { period },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
  if (
    !overview?.period ||
    !Array.isArray(overview.core) ||
    !Array.isArray(overview.ratios)
  )
    throw new Error('Invalid ledger overview');
  return overview;
}

export async function getLedgerSeries(token: string, code: string) {
  const series = await api<LedgerSeries>(`${ledgerPath()}/series`, {
    method: 'GET',
    params: { code },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
  if (!series?.code || !Array.isArray(series.points))
    throw new Error('Invalid ledger series');
  return series;
}

export interface LedgerKpi {
  code: string;
  name: string;
  value: number | null;
  unit: string | null;
  status: string;
  priorValue: number | null;
  direction: string;
  drill: string | null;
  basisKind: string | null;
  basisA: number | null;
  basisB: number | null;
  basisName: string | null;
  basisC: number | null;
}

export interface LedgerGroup {
  name: string;
  value: number;
}

export interface LedgerHeatCell {
  rowKey: string;
  colKey: string;
  value: number | null;
  rowName: string | null;
  colName: string | null;
}

export interface LedgerBridgeStep {
  label: string;
  value: number;
  kind: string;
}

export interface LedgerContribRow {
  customer: string;
  name: string | null;
  margin: number;
  fee: number;
  contribution: number;
}

export interface LedgerMilestoneRow {
  drill: string | null;
  name: string;
  detailA: number | null;
  detailB: number | null;
  detailC: number | null;
  value: number | null;
}

export interface LedgerTopicChart {
  type: string;
  title: string;
  drill: string | null;
  drillPrefix: string | null;
  groups: LedgerGroup[];
  priorGroups: LedgerGroup[];
  matrix: LedgerHeatCell[];
  bridge: LedgerBridgeStep[];
  contrib: LedgerContribRow[];
  milestones: LedgerMilestoneRow[];
  note: string | null;
  /** Per-group drill keys aligned with groups (donut legends); null falls back to drill. */
  groupDrills: (string | null)[];
  /** Optional counting unit for donut center/legend (e.g. 件); large 元 renders as 万元. */
  unit: string | null;
  /** Optional per-group colors aligned with groups (donut slices/legend). */
  colors: string[] | null;
  /** Full-row chart (e.g. month-end cash balance trend). */
  wide: boolean;
}

export interface LedgerTopic {
  key: string;
  name: string;
  kpis: LedgerKpi[];
  minis: LedgerKpi[];
  charts: LedgerTopicChart[];
}

export interface LedgerDrill {
  key: string;
  title: string;
  formula: string;
  columns: string[];
  rows: Record<string, string>[];
  rowCount: number;
}

export async function getLedgerTopics(token: string, period: string) {
  const topics = await api<LedgerTopic[]>(`${ledgerPath()}/topics`, {
    method: 'GET',
    params: { period },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
  if (!Array.isArray(topics)) throw new Error('Invalid ledger topics');
  return topics;
}

export async function getLedgerDrill(
  token: string,
  key: string,
  period: string,
) {
  const drill = await api<LedgerDrill>(`${ledgerPath()}/drill/${key}`, {
    method: 'GET',
    params: { period },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
  if (
    !drill?.key ||
    !Array.isArray(drill.columns) ||
    !Array.isArray(drill.rows)
  )
    throw new Error('Invalid ledger drill');
  return drill;
}

export interface LedgerLibraryItem {
  code: string;
  name: string;
  category: string;
  department: string;
  definition: string | null;
  value: number | null;
  unit: string | null;
  status: string;
  priorValue: number | null;
  direction: string;
  target: number | null;
  targetStatus: string;
  attainment: number | null;
  favorite: boolean;
}

export async function getLedgerLibrary(
  token: string,
  period: string,
  filters: {
    query?: string;
    department?: string;
    category?: string;
    favorite?: string;
  },
) {
  const params: Record<string, string> = { period };
  if (filters.query) params.query = filters.query;
  if (filters.department) params.department = filters.department;
  if (filters.category) params.category = filters.category;
  if (filters.favorite) params.favorite = filters.favorite;
  const items = await api<LedgerLibraryItem[]>(`${ledgerPath()}/library`, {
    method: 'GET',
    params,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
  if (!Array.isArray(items)) throw new Error('Invalid ledger library');
  return items;
}
