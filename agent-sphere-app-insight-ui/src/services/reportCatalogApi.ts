import { insightApiBase } from '@/shell/runtimeConfig';
import { api } from './apiClient';

/** One chapter of a report perspective, bound to a reusable layout component. */
export interface ReportCatalogChapter {
  code: string;
  title: string;
  shortTitle: string;
  description: string;
  componentKey: string;
  metricCodes: string[];
  params: Record<string, string>;
}

/** One report perspective; disabled perspectives are listed but not generatable yet. */
export interface ReportCatalogPerspective {
  code: string;
  name: string;
  scope: string;
  enabled: boolean;
  chapters: ReportCatalogChapter[];
}

export interface ReportCatalog {
  perspectives: ReportCatalogPerspective[];
}

const catalogPath = () => `${insightApiBase()}/reports`;

const validChapter = (chapter: ReportCatalogChapter) =>
  Boolean(chapter?.code) &&
  Boolean(chapter.title) &&
  Boolean(chapter.componentKey) &&
  Array.isArray(chapter.metricCodes) &&
  Boolean(chapter.params) &&
  typeof chapter.params === 'object';

const validPerspective = (perspective: ReportCatalogPerspective) =>
  Boolean(perspective?.code) &&
  Boolean(perspective.name) &&
  Boolean(perspective.scope) &&
  typeof perspective.enabled === 'boolean' &&
  Array.isArray(perspective.chapters) &&
  perspective.chapters.length > 0 &&
  perspective.chapters.every(validChapter);

/** Pack-driven report catalog; required fields are validated at runtime. */
export async function getReportCatalog(token: string) {
  const catalog = await api<ReportCatalog>(`${catalogPath()}/catalog`, {
    method: 'GET',
    headers: { Authorization: `Bearer ${token}` },
    skipErrorHandler: true,
  });
  if (
    !Array.isArray(catalog?.perspectives) ||
    !catalog.perspectives.length ||
    !catalog.perspectives.every(validPerspective)
  )
    throw new Error('Invalid report catalog');
  return catalog;
}
