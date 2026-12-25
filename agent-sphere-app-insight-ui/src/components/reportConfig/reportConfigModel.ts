// Pure model for the monthly report config card (design spec v1.0).
// No React, no services: state transitions and the offline one-sentence
// rule parser live here so they can be unit-tested in isolation.

import {
  REPORT_DEFAULT_SCOPE,
  REPORT_SCOPE_META,
  type ReportCatalogData,
  type ReportScope,
  type ReportSectionDef,
  reportScopeKey,
} from '@/constants/reportCatalog';

export interface ReportConfigState {
  scope: ReportScope;
  objectKey: string;
  /** Report period, YYYY-MM. */
  period: string;
  checked: Record<string, boolean>;
  top5: Record<string, boolean>;
  renamed: Record<string, string>;
}

export type ConfigChangeOp =
  | { type: 'add'; key: string }
  | { type: 'noop'; key: string }
  | { type: 'top5'; key: string }
  | { type: 'rename'; key: string; name: string };

// Recognition patterns for the offline one-sentence config. Only built-in
// rules are recognized; raw text is never uploaded. Targets are resolved by
// section title so the rules survive catalog-driven section keys.
const OVERDUE_PATTERN = /逾期应收/;
const TOP_FIVE_PATTERN = /前五|前5|top ?5/i;
const RENAME_PATTERN = /改名为([^。，,；;\s]+)/;
const NET_TITLE_PATTERN = /确认净收入/;

export function sectionsFor(
  catalog: ReportCatalogData,
  scope: ReportScope,
  objectKey: string,
): ReportSectionDef[] | undefined {
  return catalog.sections[reportScopeKey(scope, objectKey)];
}

function allChecked(sections: ReportSectionDef[] | undefined) {
  const checked: Record<string, boolean> = {};
  for (const section of sections ?? []) checked[section.key] = true;
  return checked;
}

/** Switching scope/object restarts the checklist with every section checked. */
export function selectObject(
  state: ReportConfigState,
  catalog: ReportCatalogData,
  scope: ReportScope,
  objectKey: string,
): ReportConfigState {
  return {
    ...state,
    scope,
    objectKey,
    checked: allChecked(sectionsFor(catalog, scope, objectKey)),
    top5: {},
    renamed: {},
  };
}

/**
 * Initial selection: default scope, first object, and the current natural month when it is
 * published. Otherwise retain the latest published month so the generated report stays valid.
 */
export function initialConfigState(
  catalog: ReportCatalogData,
  currentPeriod: string,
): ReportConfigState {
  const scope = REPORT_DEFAULT_SCOPE;
  const objectKey = catalog.objects[scope][0] ?? '';
  const period = catalog.months.includes(currentPeriod)
    ? currentPeriod
    : (catalog.months[0] ?? '');
  return selectObject(
    { scope, objectKey, period, checked: {}, top5: {}, renamed: {} },
    catalog,
    scope,
    objectKey,
  );
}

export function setPeriod(
  state: ReportConfigState,
  period: string,
): ReportConfigState {
  return { ...state, period };
}

export function toggleSection(
  state: ReportConfigState,
  key: string,
  checked: boolean,
): ReportConfigState {
  return { ...state, checked: { ...state.checked, [key]: checked } };
}

export function selectAllSections(
  state: ReportConfigState,
  catalog: ReportCatalogData,
): ReportConfigState {
  return {
    ...state,
    checked: allChecked(sectionsFor(catalog, state.scope, state.objectKey)),
  };
}

export function clearSections(state: ReportConfigState): ReportConfigState {
  return { ...state, checked: {} };
}

export function checkedCount(
  sections: ReportSectionDef[] | undefined,
  checked: Record<string, boolean>,
): number {
  return (sections ?? []).filter((section) => checked[section.key]).length;
}

/** Generation requires an implemented object, checked sections and a published month. */
export function canGenerate(
  state: ReportConfigState,
  sections: ReportSectionDef[] | undefined,
  catalog: ReportCatalogData,
): boolean {
  return (
    Boolean(state.objectKey) &&
    catalog.enabled[state.objectKey] !== false &&
    Boolean(sections?.length) &&
    checkedCount(sections, state.checked) > 0 &&
    catalog.months.includes(state.period)
  );
}

export function sectionTitle(
  section: ReportSectionDef,
  renamed: Record<string, string>,
): string {
  return renamed[section.key] || section.title;
}

/**
 * Offline one-sentence parser: recognizes built-in rules only (add section /
 * Top N / rename). Rules apply only when the targeted section exists in the
 * current checklist; the preview is a pure diff and never mutates state.
 */
export function parseConfigSentence(
  text: string,
  sections: ReportSectionDef[] | undefined,
  checked: Record<string, boolean>,
): ConfigChangeOp[] {
  if (!sections?.length) return [];
  const overdue = sections.find((section) =>
    OVERDUE_PATTERN.test(section.title),
  );
  const net = sections.find((section) => NET_TITLE_PATTERN.test(section.title));
  const ops: ConfigChangeOp[] = [];
  if (OVERDUE_PATTERN.test(text) && overdue) {
    ops.push(
      checked[overdue.key]
        ? { type: 'noop', key: overdue.key }
        : { type: 'add', key: overdue.key },
    );
  }
  if (TOP_FIVE_PATTERN.test(text) && overdue) {
    ops.push({ type: 'top5', key: overdue.key });
  }
  const rename = text.match(RENAME_PATTERN);
  if (rename && net) {
    ops.push({ type: 'rename', key: net.key, name: rename[1] });
  }
  return ops;
}

export function applyConfigOps(
  state: ReportConfigState,
  ops: ConfigChangeOp[],
): ReportConfigState {
  const checked = { ...state.checked };
  const top5 = { ...state.top5 };
  const renamed = { ...state.renamed };
  for (const op of ops) {
    if (op.type === 'add') checked[op.key] = true;
    if (op.type === 'top5') top5[op.key] = true;
    if (op.type === 'rename') renamed[op.key] = op.name;
  }
  return { ...state, checked, top5, renamed };
}

/** Object field label key for the active scope (chrome copy stays in locales). */
export function scopeKindLabelKey(scope: ReportScope): string {
  return REPORT_SCOPE_META[scope].kindLabelKey;
}
