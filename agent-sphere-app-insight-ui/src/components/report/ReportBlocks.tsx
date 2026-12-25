import { useIntl } from '@umijs/max';
import type { ReactNode } from 'react';
import type {
  ReportChapterFacts,
  ReportIssue,
  ReportKpi,
  ReportSeries,
  ReportTable,
} from '@/services/reportApi';
import styles from './ReportView.module.css';
import { resolveCumulativePeriod } from './reportPeriod';
import { useReportChart } from './useReportChart';

const NUMBER_FORMAT = new Intl.NumberFormat('zh-CN', {
  maximumFractionDigits: 2,
});
const NUMERIC_CELL = /^[+-]?(?:\d[\d,]*(?:\.\d+)?%?|—)$/;

const CHART_COLORS = [
  '#0077b5',
  '#49a9d4',
  '#91a9bd',
  '#ed8b23',
  '#0d998c',
  '#c84d5e',
];
const CHART_TEXT = '#365b7e';
const CHART_GRID = '#dce9f5';
const CHART_AXIS = '#b9d4e7';
const DELTA_UP = '#52c41a';
const DELTA_DOWN = '#ff4d4f';
const TOTAL_BLUE = '#1677ff';
const LONG_HEADLINE_LENGTH = 32;
const READABLE_TABLE_MIN_WIDTH = 310;
const READABLE_TABLE_MAX_WIDTH = 1600;
const READABLE_COLUMN_MIN_WIDTH = 64;
const READABLE_COLUMN_MAX_WIDTH = 180;
const LONG_TEXT_COLUMN_WIDTH = 240;
const LONG_TEXT_THRESHOLD = 18;
const TABLE_CELL_PADDING = 24;
const TABLE_TEXT_UNIT_WIDTH = 6.5;
const TABLE_NUMERIC_UNIT_WIDTH = 7.5;

const fmt = (value: number | null | undefined) =>
  value === null || value === undefined ? '—' : NUMBER_FORMAT.format(value);

const signed = (value: number | null | undefined) => {
  if (value === null || value === undefined) return '—';
  return `${value > 0 ? '+' : ''}${fmt(value)}`;
};

const isNumericCell = (value: string | undefined) =>
  Boolean(value?.trim() && NUMERIC_CELL.test(value.trim()));

const numericColumns = (table: ReportTable) =>
  table.columns.map((_, index) => {
    let hasNumber = false;
    for (const row of table.rows) {
      const value = row[index]?.trim();
      if (!value || value === '—') continue;
      if (!isNumericCell(value)) return false;
      hasNumber = true;
    }
    return hasNumber;
  });

export interface ReadableTableLayout {
  longTextColumns: boolean[];
  minWidth: number;
}

const visualTextUnits = (value: string) =>
  [...value].reduce(
    (total, character) =>
      total + ((character.codePointAt(0) ?? 0) >= 0x2e80 ? 2 : 1),
    0,
  );

/** Gives long-text columns a readable floor while preserving intrinsic numeric/header widths. */
export const readableTableLayout = (
  table: ReportTable,
  numeric: readonly boolean[],
): ReadableTableLayout => {
  const longTextColumns = table.columns.map((column, index) => {
    if (numeric[index]) return false;
    const longest = Math.max(
      column.length,
      ...table.rows.map((row) => (row[index] ?? '').length),
    );
    return longest > LONG_TEXT_THRESHOLD;
  });
  const widths = table.columns.map((column, index) => {
    if (longTextColumns[index]) return LONG_TEXT_COLUMN_WIDTH;
    const values = table.rows.map((row) => row[index] ?? '');
    const headerWidth =
      visualTextUnits(column) * TABLE_TEXT_UNIT_WIDTH + TABLE_CELL_PADDING;
    const contentWidth = numeric[index]
      ? Math.max(...values.map((value) => visualTextUnits(value)), 0) *
          TABLE_NUMERIC_UNIT_WIDTH +
        TABLE_CELL_PADDING
      : Math.max(...values.map((value) => visualTextUnits(value)), 0) *
          TABLE_TEXT_UNIT_WIDTH +
        TABLE_CELL_PADDING;
    return Math.min(
      READABLE_COLUMN_MAX_WIDTH,
      Math.max(
        READABLE_COLUMN_MIN_WIDTH,
        Math.ceil(Math.max(headerWidth, contentWidth)),
      ),
    );
  });
  return {
    longTextColumns,
    minWidth: Math.min(
      READABLE_TABLE_MAX_WIDTH,
      Math.max(
        READABLE_TABLE_MIN_WIDTH,
        widths.reduce((sum, width) => sum + width, 0),
      ),
    ),
  };
};

const compactNote = (note: string) => {
  const trimmed = note.trim();
  return (
    trimmed.length > 0 && trimmed.length <= 4 && !/[，。；;]/.test(trimmed)
  );
};

/** Session-editable narrative text; commits on blur, never persisted. */
export function EditableText({
  text,
  onCommit,
  className,
  editable,
}: {
  text: string;
  onCommit: (next: string) => void;
  className?: string;
  editable: boolean;
}) {
  if (!editable) return <span className={className}>{text}</span>;
  return (
    // biome-ignore lint/a11y/useSemanticElements: contenteditable narrative needs an explicit textbox role
    <span
      className={className}
      contentEditable
      suppressContentEditableWarning
      role="textbox"
      tabIndex={0}
      onBlur={(event) => onCommit(event.currentTarget.textContent ?? '')}
    >
      {text}
    </span>
  );
}

export function KpiRow({ kpis }: { kpis: ReportKpi[] }) {
  const intl = useIntl();
  if (!kpis.length) return null;
  return (
    <div className={styles['insight-kpi-grid']}>
      {kpis.map((kpi) => {
        const tone =
          kpi.status !== 'COMPUTED'
            ? 'unavailable'
            : kpi.delta !== null &&
                kpi.delta < 0 &&
                kpi.unit !== '%' &&
                kpi.unit !== '％'
              ? 'risk'
              : 'normal';
        const deltaText =
          kpi.delta === null
            ? intl.formatMessage({ id: 'pages.reports.view.deltaMissing' })
            : `${intl.formatMessage({ id: 'pages.reports.view.mom' })} ${signed(kpi.delta)}${kpi.deltaUnit ? ` ${kpi.deltaUnit}` : ''}`;
        return (
          <article
            className={styles['insight-kpi-card']}
            data-tone={tone}
            data-status={kpi.status}
            data-unit={kpi.unit}
            key={kpi.code}
          >
            <div className={styles['insight-kpi-label']}>{kpi.label}</div>
            <div className={styles['insight-kpi-value']}>
              <span className={styles['insight-kpi-number']}>
                {fmt(kpi.value)}
              </span>
              {kpi.unit ? (
                <span className={styles['insight-kpi-unit']}>{kpi.unit}</span>
              ) : null}
            </div>
            <div className={styles['insight-kpi-delta']}>{deltaText}</div>
            {kpi.status !== 'COMPUTED' && kpi.reason ? (
              <div className={styles['insight-kpi-reason']}>{kpi.reason}</div>
            ) : null}
          </article>
        );
      })}
    </div>
  );
}

export function Ribbon({
  facts,
  period,
}: {
  facts: ReportChapterFacts;
  period?: string;
}) {
  const intl = useIntl();
  if (!facts.ribbon.length) return null;
  const labels = facts.series.find((series) => series.labels.length)?.labels;
  const cumulativePeriod = resolveCumulativePeriod(labels, period);
  const labelFor = (key: string) => {
    if (key === 'cumulative' && cumulativePeriod) {
      const range =
        cumulativePeriod.start === cumulativePeriod.end
          ? cumulativePeriod.start
          : intl.formatMessage(
              { id: 'pages.reports.view.ribbon.range' },
              { start: cumulativePeriod.start, end: cumulativePeriod.end },
            );
      return intl.formatMessage(
        { id: 'pages.reports.view.ribbon.cumulativeRange' },
        { range },
      );
    }
    return intl.formatMessage({
      id: `pages.reports.view.ribbon.${key}`,
    });
  };
  return (
    <div className={styles['insight-ribbon']}>
      {facts.ribbon.map((item) => (
        <div className={styles['insight-ribbon-item']} key={item.key}>
          <div className={styles['insight-ribbon-label']}>
            {labelFor(item.key)}
          </div>
          <div className={styles['insight-ribbon-value']}>
            <strong>{fmt(item.value)}</strong>
            {item.unit ? (
              <span className={styles['insight-ribbon-unit']}>{item.unit}</span>
            ) : null}
          </div>
        </div>
      ))}
    </div>
  );
}

const chartTooltip = {
  trigger: 'axis',
  backgroundColor: 'rgba(12, 46, 73, 0.94)',
  borderWidth: 0,
  padding: [8, 11],
  textStyle: { color: '#fff', fontSize: 12 },
  axisPointer: { lineStyle: { color: '#9fc5dc' } },
};

const categoryAxis = (labels: string[]) => ({
  type: 'category',
  data: labels,
  axisLine: { lineStyle: { color: CHART_AXIS } },
  axisTick: { show: false },
  axisLabel: { color: CHART_TEXT, fontSize: 11, margin: 10 },
});

const valueAxis = () => ({
  type: 'value',
  splitNumber: 4,
  axisLabel: { color: CHART_TEXT, fontSize: 11 },
  splitLine: { lineStyle: { color: CHART_GRID, type: 'dashed' } },
});

const chartLegend = {
  bottom: 0,
  left: 'center',
  icon: 'roundRect',
  itemWidth: 11,
  itemHeight: 10,
  itemGap: 18,
  textStyle: { color: CHART_TEXT, fontSize: 11 },
};

/** Builds an ECharts option for the declared chart type (SVG renderer, print-safe). */
export function buildChartOption(series: ReportSeries) {
  const type = series.chartType ?? 'bar';
  const first = series.series[0];
  if (type === 'ring') {
    return {
      color: CHART_COLORS,
      tooltip: { ...chartTooltip, trigger: 'item', axisPointer: undefined },
      legend: chartLegend,
      series: [
        {
          name: first?.name ?? series.title,
          type: 'pie',
          radius: ['40%', '70%'],
          center: ['50%', '43%'],
          padAngle: 2,
          itemStyle: { borderColor: '#fff', borderWidth: 2 },
          data: series.labels.flatMap((label, index) => {
            const value = first?.values[index];
            return value === null || value === undefined
              ? []
              : [{ name: label, value }];
          }),
          label: {
            color: CHART_TEXT,
            fontSize: 10,
            formatter: '{b}\n{d}%',
          },
          labelLine: {
            length: 8,
            length2: 6,
            lineStyle: { color: CHART_AXIS },
          },
        },
      ],
    };
  }
  if (type === 'waterfall') {
    const values = first?.values ?? [];
    const bases: (number | null)[] = [];
    const bars: {
      value: number | null;
      itemStyle: { color: string; borderRadius: number[] };
    }[] = [];
    let running = 0;
    values.forEach((raw, index) => {
      if (raw === null || raw === undefined) {
        bases.push(null);
        bars.push({
          value: null,
          itemStyle: { color: CHART_TEXT, borderRadius: [3, 3, 0, 0] },
        });
        return;
      }
      const value = raw;
      const total = index === 0 || index === values.length - 1;
      if (total) {
        bases.push(0);
        bars.push({
          value,
          itemStyle: { color: TOTAL_BLUE, borderRadius: [3, 3, 0, 0] },
        });
        running = value;
      } else {
        bases.push(Math.min(running, running + value));
        bars.push({
          value: Math.abs(value),
          itemStyle: {
            color: value >= 0 ? DELTA_UP : DELTA_DOWN,
            borderRadius: [3, 3, 0, 0],
          },
        });
        running += value;
      }
    });
    return {
      tooltip: chartTooltip,
      grid: { left: 14, right: 14, top: 26, bottom: 34, containLabel: true },
      xAxis: categoryAxis(series.labels),
      yAxis: valueAxis(),
      series: [
        {
          name: 'base',
          type: 'bar',
          stack: 'waterfall',
          itemStyle: { color: 'transparent' },
          emphasis: { itemStyle: { color: 'transparent' } },
          data: bases,
          tooltip: { show: false },
          barMaxWidth: 30,
        },
        {
          name: first?.name ?? series.title,
          type: 'bar',
          stack: 'waterfall',
          barMaxWidth: 30,
          data: bars,
          label: {
            show: true,
            position: 'top',
            color: CHART_TEXT,
            fontSize: 10,
            formatter: (params: { dataIndex: number }) =>
              fmt(values[params.dataIndex]),
          },
        },
      ],
    };
  }
  const horizontal = type === 'bars' || type === 'rank';
  const line = type === 'line';
  const stacked = type === 'stack';
  const grouped = !horizontal && !line && series.series.length > 1;
  return {
    color: CHART_COLORS,
    textStyle: { fontFamily: 'system-ui, sans-serif' },
    tooltip: chartTooltip,
    legend: { ...chartLegend, show: series.series.length > 1 },
    grid: {
      left: 12,
      right: horizontal ? 34 : 16,
      top: 24,
      bottom: series.series.length > 1 ? 46 : 28,
      containLabel: true,
    },
    xAxis: horizontal ? valueAxis() : categoryAxis(series.labels),
    yAxis: horizontal ? categoryAxis(series.labels) : valueAxis(),
    series: series.series.map((named, index) => ({
      name: named.name,
      type: line ? 'line' : 'bar',
      stack: stacked ? 'total' : undefined,
      barMaxWidth: horizontal ? 22 : 26,
      barGap: grouped ? '16%' : undefined,
      barCategoryGap: grouped ? '28%' : undefined,
      smooth: line ? 0.18 : undefined,
      symbol: line ? 'circle' : undefined,
      symbolSize: line ? 8 : undefined,
      lineStyle: line
        ? { width: 3, color: CHART_COLORS[index % CHART_COLORS.length] }
        : undefined,
      itemStyle: {
        color: CHART_COLORS[index % CHART_COLORS.length],
        borderRadius: horizontal ? [0, 3, 3, 0] : [3, 3, 0, 0],
      },
      data:
        type === 'delta'
          ? named.values.map((value) => ({
              value,
              itemStyle: {
                color:
                  value === null
                    ? CHART_TEXT
                    : value >= 0
                      ? DELTA_UP
                      : DELTA_DOWN,
                borderRadius: [3, 3, 0, 0],
              },
            }))
          : named.values,
      label: {
        show: line || horizontal || !grouped,
        position: horizontal ? 'right' : line ? 'top' : 'top',
        distance: 6,
        color: CHART_TEXT,
        fontSize: 10,
        formatter: (params: { value: number | null }) => fmt(params.value),
      },
    })),
  };
}

export function ChartBlock({
  series,
  onDrill,
}: {
  series: ReportSeries;
  onDrill?: (sheet: string | null) => void;
}) {
  const option = buildChartOption(series);
  const ref = useReportChart(option);
  return (
    <section className={styles['insight-chart-block']}>
      <h3 className={styles['insight-block-title']}>
        <span>{series.title}</span>
        {series.unit ? <small>{` · ${series.unit}`}</small> : null}
      </h3>
      <button
        type="button"
        className={styles['insight-chart-button']}
        onClick={() => onDrill?.(series.drillSheet)}
        aria-label={series.title}
      >
        <div ref={ref} className={styles['insight-chart-canvas']} />
      </button>
    </section>
  );
}

export function FactsTable({
  table,
  readable = false,
}: {
  table: ReportTable;
  readable?: boolean;
}) {
  const numeric = numericColumns(table);
  const layout = readable ? readableTableLayout(table, numeric) : null;
  const noteInTitle = Boolean(table.note) && compactNote(table.note);
  const noteBelow =
    Boolean(table.note) && !noteInTitle && table.rows.length > 0;
  return (
    <section className={styles['insight-table-block']}>
      <h3 className={styles['insight-block-title']}>
        <span>{table.title}</span>
        {noteInTitle ? <small>{` · ${table.note.trim()}`}</small> : null}
      </h3>
      <div className={styles['insight-table-wrap']}>
        <table
          className={styles['insight-facts-table']}
          aria-label={table.title}
          data-readable={layout ? 'true' : undefined}
          style={layout ? { minWidth: layout.minWidth } : undefined}
        >
          <thead>
            <tr>
              {table.columns.map((column, index) => (
                <th
                  data-long-text={
                    layout?.longTextColumns[index] ? 'true' : undefined
                  }
                  data-numeric={numeric[index] ? 'true' : undefined}
                  key={column}
                  scope="col"
                >
                  {column}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {table.rows.length ? (
              table.rows.map((row) => (
                <tr key={row.join('|')}>
                  {table.columns.map((column, cellIndex) => (
                    <td
                      data-long-text={
                        layout?.longTextColumns[cellIndex] ? 'true' : undefined
                      }
                      data-numeric={
                        numeric[cellIndex] && isNumericCell(row[cellIndex])
                          ? 'true'
                          : undefined
                      }
                      key={column}
                    >
                      {row[cellIndex] ?? ''}
                    </td>
                  ))}
                </tr>
              ))
            ) : (
              <tr>
                <td
                  className={styles['insight-table-empty']}
                  colSpan={Math.max(table.columns.length, 1)}
                >
                  {table.note || '—'}
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
      {noteBelow ? (
        <div className={styles['insight-table-note']}>{table.note}</div>
      ) : null}
    </section>
  );
}

export function IssueAlerts({
  issues,
  analysis,
  recommendation,
  onAnalysis,
  onRecommendation,
  editable,
}: {
  issues: ReportIssue[];
  analysis: string;
  recommendation: string;
  onAnalysis: (next: string) => void;
  onRecommendation: (next: string) => void;
  editable: boolean;
}) {
  const intl = useIntl();
  const hasAnalysis = analysis.trim().length > 0;
  const hasRecommendation = recommendation.trim().length > 0;
  if (!hasAnalysis && !hasRecommendation && !issues.length) return null;
  return (
    <div className={styles['insight-issues']}>
      {hasAnalysis ? (
        <div
          className={`${styles['insight-issue']} ${styles['insight-issue-analysis']}`}
        >
          <strong>
            {intl.formatMessage({ id: 'pages.reports.view.issueAnalysis' })}
          </strong>
          <EditableText
            className={styles['insight-issue-text']}
            text={analysis}
            onCommit={onAnalysis}
            editable={editable}
          />
        </div>
      ) : null}
      {hasRecommendation ? (
        <div
          className={`${styles['insight-issue']} ${styles['insight-issue-recommendation']}`}
        >
          <strong>
            {intl.formatMessage({ id: 'pages.reports.view.improvement' })}
          </strong>
          <EditableText
            className={styles['insight-issue-text']}
            text={recommendation}
            onCommit={onRecommendation}
            editable={editable}
          />
        </div>
      ) : null}
      {issues.length ? (
        <div className={styles['insight-issue-count']}>
          {intl.formatMessage(
            { id: 'pages.reports.view.issueCount' },
            { count: issues.length },
          )}
        </div>
      ) : null}
    </div>
  );
}

export function ChapterHeading({
  title,
  period,
  headline,
  onHeadline,
  editable,
}: {
  title: string;
  period?: string;
  headline: string;
  onHeadline: (next: string) => void;
  editable: boolean;
}) {
  return (
    <header className={styles['insight-chapter-heading']}>
      <div className={styles['insight-chapter-eyebrow']}>
        <span>{title}</span>
        {period ? <span>{period}</span> : null}
      </div>
      <div
        className={styles['insight-chapter-lead']}
        data-long={headline.length > LONG_HEADLINE_LENGTH ? 'true' : undefined}
      >
        <EditableText
          className={styles['insight-headline-text']}
          text={headline}
          onCommit={onHeadline}
          editable={editable}
        />
      </div>
    </header>
  );
}

export function ChapterSources({ facts }: { facts: ReportChapterFacts }) {
  const intl = useIntl();
  if (!facts.sources.length) return null;
  return (
    <div className={styles['insight-report-sources']}>
      <span>{intl.formatMessage({ id: 'pages.reports.view.sources' })}</span>
      <span>{facts.sources.join(' / ')}</span>
    </div>
  );
}

/** Shared studio shell: headline + KPI + ribbon + chart/table split + narrative. */
export function ChapterShell({
  title,
  period,
  headline,
  onHeadline,
  facts,
  children,
  analysis,
  recommendation,
  onAnalysis,
  onRecommendation,
  editable,
}: {
  title: string;
  period?: string;
  headline: string;
  onHeadline: (next: string) => void;
  facts: ReportChapterFacts;
  children?: ReactNode;
  analysis: string;
  recommendation: string;
  onAnalysis: (next: string) => void;
  onRecommendation: (next: string) => void;
  editable: boolean;
}) {
  const hasNarrative = Boolean(
    analysis.trim() || recommendation.trim() || facts.issues.length,
  );
  const split = Boolean(
    children && facts.series.length && (facts.tables.length || hasNarrative),
  );
  const tables = facts.tables.map((table) => (
    <FactsTable key={`${table.title}-${table.note}`} table={table} />
  ));
  const issues = (
    <IssueAlerts
      issues={facts.issues}
      analysis={analysis}
      recommendation={recommendation}
      onAnalysis={onAnalysis}
      onRecommendation={onRecommendation}
      editable={editable}
    />
  );
  return (
    <div className={styles['insight-chapter']}>
      <ChapterHeading
        title={title}
        period={period}
        headline={headline}
        onHeadline={onHeadline}
        editable={editable}
      />
      <KpiRow kpis={facts.kpis} />
      <Ribbon facts={facts} period={period} />
      {split ? (
        <div className={styles['insight-report-split']}>
          <div className={styles['insight-report-primary']}>{children}</div>
          <aside className={styles['insight-report-aside']}>
            {tables}
            {issues}
          </aside>
        </div>
      ) : (
        <div className={styles['insight-report-stack']}>
          {children}
          {tables}
          {issues}
        </div>
      )}
      <ChapterSources facts={facts} />
    </div>
  );
}
