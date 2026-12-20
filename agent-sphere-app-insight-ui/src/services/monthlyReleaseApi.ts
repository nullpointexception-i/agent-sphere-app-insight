import { insightApiBase } from '@/shell/runtimeConfig';
import { api } from './apiClient';
import type { BusinessTable, DatasetVersionItem } from './insight';

export interface PublishedVersion {
  id: number;
  version: string;
  asOf: string;
  rowCount?: number | null;
}

export interface DatasetPeriodItem {
  versions?: PublishedVersion[];
  period: string;
  asOf?: string | null;
  datasetVersionId?: number | null;
  version?: string | null;
  rowCount?: number | null;
  datasetCount?: number;
}

export interface DatasetPeriods {
  periods: string[];
  latest?: string | null;
  items: DatasetPeriodItem[];
}

export interface ReleaseCheck {
  releaseId: number;
  period?: string | null;
  status: string;
  passed: boolean;
  checks: Array<{ check: string; passed: boolean; reason: string }>;
  impacts: Array<{
    period?: string | null;
    metric: string;
    before?: number | null;
    after?: number | null;
  }>;
}

export function getReleaseCheck(token: string, versionId: number) {
  return api<ReleaseCheck>(`${insightApiBase()}/releases/check`, {
    method: 'GET',
    params: { versionId },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}

export interface MonthlySource {
  id: number;
  version: string;
  tableType: BusinessTable;
  rowCount: number;
  amount: number;
  batchId: number;
  fileId: number;
  fileName: string;
  sheetName: string;
  rowDelta: number | null;
  amountDelta: number | null;
  carried: boolean;
}

export interface MonthlyRelease {
  period: string;
  datasetVersionId: number;
  version: string;
  baseVersionId: number;
  sources: MonthlySource[];
  missing: BusinessTable[];
}

export interface MonthlyReview {
  period: string | null;
  periods: string[];
  current: MonthlyRelease | null;
  candidates: MonthlySource[];
  history: number[];
  tableTypes: BusinessTable[];
}

const monthlyPath = () => `${insightApiBase()}/datasets/monthly-releases`;
const validSource = (source: MonthlySource) =>
  source?.id > 0 &&
  source.version &&
  source.tableType &&
  source.batchId > 0 &&
  source.fileId > 0 &&
  source.fileName &&
  source.sheetName &&
  source.rowCount > 0 &&
  Number.isFinite(source.amount) &&
  typeof source.carried === 'boolean';

function checkRelease(release: MonthlyRelease, period: string | null) {
  if (
    !release?.datasetVersionId ||
    !release.version ||
    release.period !== period ||
    !Array.isArray(release.sources) ||
    !release.sources.length ||
    !release.sources.every(validSource) ||
    !Array.isArray(release.missing)
  )
    throw new Error('Invalid monthly release');
  return release;
}

export async function getMonthlyReview(token: string, period?: string) {
  const review = await api<MonthlyReview>(monthlyPath(), {
    method: 'GET',
    params: period ? { period } : undefined,
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
  if (
    !Array.isArray(review?.periods) ||
    (period && period !== review.period) ||
    !Array.isArray(review.tableTypes) ||
    !Array.isArray(review.history) ||
    !Array.isArray(review.candidates) ||
    !review.candidates.every(validSource) ||
    (review.periods.length && !review.period)
  )
    throw new Error('Invalid monthly review');
  if (review.current !== null) checkRelease(review.current, review.period);
  return review;
}

export async function getMonthlyRelease(
  token: string,
  period: string,
  id: number,
) {
  const release = await api<MonthlyRelease>(`${monthlyPath()}/${id}`, {
    method: 'GET',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
  if (release?.datasetVersionId !== id)
    throw new Error('Unexpected monthly release');
  return checkRelease(release, period);
}

export async function confirmMonthlyRelease(
  token: string,
  period: string,
  baseVersionId: number,
  selected: MonthlySource[],
) {
  const release = await api<MonthlyRelease>(monthlyPath(), {
    method: 'POST',
    data: {
      period,
      baseVersionId,
      ids: selected.filter((item) => !item.carried).map((item) => item.id),
      carryIds: selected.filter((item) => item.carried).map((item) => item.id),
    },
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
  checkRelease(release, period);
  if (
    release.sources.length !== selected.length ||
    !selected.every((item) =>
      release.sources.some(
        (source) =>
          source.id === item.id && source.tableType === item.tableType,
      ),
    )
  ) {
    throw new Error('Monthly release selection changed');
  }
  return release;
}

export function publishDatasetVersion(token: string, id: number) {
  return api<DatasetVersionItem>(
    `${insightApiBase()}/datasets/versions/${id}/publish`,
    {
      method: 'POST',
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export interface PublishVersionItem {
  id: number;
  status: string;
  message?: string | null;
}

export interface PublishVersionsResult {
  published: number;
  skipped: number;
  failed: number;
  items: PublishVersionItem[];
}

export function publishDatasetVersions(token: string, ids: number[]) {
  return api<PublishVersionsResult>(
    `${insightApiBase()}/datasets/versions/publish`,
    {
      method: 'POST',
      data: { ids },
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export function getDefaultDatasetVersion(token: string) {
  return api<DatasetVersionItem | null>(
    `${insightApiBase()}/datasets/default`,
    {
      method: 'GET',
      headers: { Authorization: `Bearer ${token}` },
      skipErrorHandler: true,
    },
  );
}

export function getDatasetPeriods(token: string) {
  return api<DatasetPeriods>(`${insightApiBase()}/datasets/periods`, {
    method: 'GET',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
}
