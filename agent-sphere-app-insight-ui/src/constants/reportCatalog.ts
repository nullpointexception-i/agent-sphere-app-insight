// Report perspective/chapter catalog types and the pure builder that turns the
// backend pack catalog into config-card cascades. Section titles/descriptions are
// business config data delivered by the pack; UI chrome copy lives in locales.

import type { ReportCatalogPerspective } from '@/services/reportCatalogApi';

export type ReportScope = 'enterprise' | 'business' | 'department';

export interface ReportSectionDef {
  key: string;
  title: string;
  desc: string;
  /** Reusable chapter layout component key (dept-1…dept-6 for the standard skeleton). */
  componentKey?: string;
  shortTitle?: string;
  params?: Record<string, string>;
}

export interface ReportScopeMeta {
  /** i18n key for the object field label. */
  kindLabelKey: string;
}

export const REPORT_SCOPE_ORDER: ReportScope[] = [
  'enterprise',
  'business',
  'department',
];

export const REPORT_SCOPE_META: Record<ReportScope, ReportScopeMeta> = {
  enterprise: { kindLabelKey: 'pages.reports.config.kind.enterprise' },
  business: { kindLabelKey: 'pages.reports.config.kind.business' },
  department: { kindLabelKey: 'pages.reports.config.kind.department' },
};

export const REPORT_DEFAULT_SCOPE: ReportScope = 'enterprise';

export function reportScopeKey(scope: ReportScope, objectKey: string): string {
  return `${scope}:${objectKey}`;
}

/** Config-card cascades derived from the backend catalog plus published months. */
export interface ReportCatalogData {
  objects: Record<ReportScope, string[]>;
  names: Record<string, string>;
  enabled: Record<string, boolean>;
  sections: Record<string, ReportSectionDef[]>;
  months: string[];
}

const SCOPE_BY_PACK: Record<string, ReportScope> = {
  ALL: 'enterprise',
  SECTOR: 'business',
  DEPT: 'department',
};

/** Pure mapping from pack perspectives to scope/object/section cascades. */
export function catalogFromPerspectives(
  perspectives: ReportCatalogPerspective[],
  months: string[],
): ReportCatalogData {
  const objects: Record<ReportScope, string[]> = {
    enterprise: [],
    business: [],
    department: [],
  };
  const names: Record<string, string> = {};
  const enabled: Record<string, boolean> = {};
  const sections: Record<string, ReportSectionDef[]> = {};
  for (const perspective of perspectives) {
    const scope = SCOPE_BY_PACK[perspective.scope];
    if (!scope) continue;
    objects[scope].push(perspective.code);
    names[perspective.code] = perspective.name;
    enabled[perspective.code] = perspective.enabled;
    sections[reportScopeKey(scope, perspective.code)] =
      perspective.chapters.map((chapter) => ({
        key: chapter.code,
        title: chapter.title,
        desc: chapter.description,
        componentKey: chapter.componentKey,
        shortTitle: chapter.shortTitle,
        params: chapter.params,
      }));
  }
  return { objects, names, enabled, sections, months };
}
