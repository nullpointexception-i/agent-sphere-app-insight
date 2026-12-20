import {
  REPORT_PERSPECTIVES,
  type ReportMetricDelta,
  type ReportMetricReference,
  type ReportSummary,
} from '@/services/insight';

type Translate = (key: string) => string;
type Snapshot = ReportSummary;
export const LEGACY = 'LEGACY';
export const HISTORY_VIEWS = [...REPORT_PERSPECTIVES, LEGACY];

export function perspectiveLabel(view: string | undefined, t: Translate) {
  if (!view || view === LEGACY) return t('pages.reports.history.legacy');
  return HISTORY_VIEWS.includes(view)
    ? t(`pages.reports.outline.${view}`)
    : view;
}

export function sectionLabel(row: Snapshot, section: string, t: Translate) {
  const saved = row.sectionTitles?.[section];
  if (saved) return saved;
  const key = `pages.reports.section.${section}`;
  const label = t(key);
  return label === key ? section : label;
}

export function reportLabel(row: Snapshot, t: Translate) {
  return `#${row.id} · ${row.period} · ${perspectiveLabel(row.perspective, t)}`;
}

export function reportVersion(row: Snapshot) {
  return [
    row.datasetVersionId && `#${row.datasetVersionId}`,
    row.datasetVersion,
    row.templateName,
    row.templateVersion != null && `v${row.templateVersion}`,
  ]
    .filter(Boolean)
    .join(' ');
}

export function comparisonKind(base: Snapshot, target: Snapshot) {
  if (base.period !== target.period) return 'pages.reports.history.crossMonth';
  return base.datasetVersionId &&
    target.datasetVersionId &&
    base.datasetVersionId !== target.datasetVersionId
    ? 'pages.reports.history.revision'
    : 'pages.reports.history.sameMonth';
}

export function numberedSection(row: Snapshot, code: string, t: Translate) {
  const index = row.sections?.indexOf(code) ?? -1;
  return index < 0
    ? t('pages.reports.history.notIncluded')
    : `${index + 1}. ${sectionLabel(row, code, t)}`;
}

const amount = new Intl.NumberFormat(undefined, { maximumFractionDigits: 6 });
const percent = new Intl.NumberFormat(undefined, {
  style: 'percent',
  maximumFractionDigits: 6,
});

export function snapshotValue(
  value: number | null,
  metric: ReportMetricReference | null | undefined,
  t: Translate,
) {
  if (value == null) {
    if (!metric) return t('pages.reports.history.notIncluded');
    if (metric.status === 'MISSING_INPUT')
      return t('pages.metrics.summary.status.missing');
    if (metric.status === 'NOT_CALCULABLE')
      return t('pages.metrics.summary.status.notCalculable');
    if (metric.status === 'NOT_EXECUTED')
      return t('pages.metrics.summary.status.notExecuted');
    return '—';
  }
  return metric?.unit === 'RATIO'
    ? percent.format(value)
    : [amount.format(value), metric?.unit].filter(Boolean).join(' ');
}

export function snapshotDelta(row: ReportMetricDelta, t: Translate) {
  if (row.reason) return t(`pages.reports.history.${row.reason}`);
  const value = row.percentagePoints ?? row.delta;
  if (value == null) return t('pages.reports.history.MISSING_VALUE');
  const unit =
    row.percentagePoints != null
      ? t('pages.reports.history.points')
      : row.targetMetric?.unit;
  return [`${value > 0 ? '+' : ''}${amount.format(value)}`, unit]
    .filter(Boolean)
    .join(' ');
}
