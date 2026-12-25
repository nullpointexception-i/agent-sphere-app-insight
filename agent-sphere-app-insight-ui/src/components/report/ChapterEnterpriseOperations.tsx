import { useIntl } from '@umijs/max';
import { useState } from 'react';
import type { ReportKpi } from '@/services/reportApi';
import type { ChapterProps } from './ChapterStandard';
import { factsOf } from './ChapterStandard';
import { ChapterHeading, ChapterSources, IssueAlerts } from './ReportBlocks';
import styles from './ReportView.module.css';
import {
  EVIDENCE_KPI_CODES,
  FOLLOWUP_KPI_CODES,
  forecastDisplay,
  formatForecastNumber,
} from './reportEnterpriseOps';
import type { ProfitTranslator } from './reportProfit';
import { formatProfitNumber } from './reportProfit';
import { useReportChart } from './useReportChart';

const ZERO_TOLERANCE = 0.000001;

const momNote = (kpi: ReportKpi, t: ProfitTranslator) => {
  if (kpi.delta === null) return t('ops.momMissing');
  if (Math.abs(kpi.delta) < ZERO_TOLERANCE) return t('ops.momFlat');
  return t(kpi.delta > 0 ? 'ops.momIncrease' : 'ops.momDecrease', {
    value: formatProfitNumber(Math.abs(kpi.delta)),
    unit: kpi.deltaUnit ?? kpi.unit,
  });
};

function OperationKpiDeck({
  kpis,
  order,
  t,
}: {
  kpis: ReportKpi[];
  order: string[];
  t: ProfitTranslator;
}) {
  return (
    <div className={styles['insight-kpi-grid']}>
      {order
        .map((code) => kpis.find((item) => item.code === code))
        .filter(Boolean)
        .map((kpi) => {
          const item = kpi as ReportKpi;
          const unavailable = item.status !== 'COMPUTED';
          return (
            <article
              className={styles['insight-kpi-card']}
              data-code={item.code}
              data-status={item.status}
              data-tone={unavailable ? 'unavailable' : 'normal'}
              data-unit={item.unit}
              key={item.code}
            >
              <div className={styles['insight-kpi-label']}>{item.label}</div>
              <div className={styles['insight-kpi-value']}>
                <span className={styles['insight-kpi-number']}>
                  {formatProfitNumber(item.value)}
                </span>
                {item.unit ? (
                  <span className={styles['insight-kpi-unit']}>
                    {item.unit}
                  </span>
                ) : null}
              </div>
              <div className={styles['insight-kpi-delta']}>
                {momNote(item, t)}
              </div>
              {unavailable && item.reason ? (
                <div className={styles['insight-kpi-reason']}>
                  {item.reason}
                </div>
              ) : null}
            </article>
          );
        })}
    </div>
  );
}

const formatObserved = (value: number | null) =>
  value === null
    ? '—'
    : new Intl.NumberFormat('zh-CN', { maximumFractionDigits: 4 }).format(
        value,
      );

/** Enterprise evidence chapter: grouped distribution, responsible objects and narrative alerts. */
export function ChapterEvidenceEnterprise(props: ChapterProps) {
  const intl = useIntl();
  const t: ProfitTranslator = (key, values) =>
    intl.formatMessage({ id: `pages.reports.view.${key}` }, values);
  const facts = factsOf(props.chapter);
  const [showAll, setShowAll] = useState(false);
  const distribution = facts.series[0];
  const values = distribution?.series[0]?.values ?? [];
  const bars = (distribution?.labels ?? []).flatMap((label, index) => {
    const value = values[index];
    return value === null || value === undefined ? [] : [{ label, value }];
  });
  const maximum = Math.max(1, ...bars.map((bar) => bar.value));
  const visibleIssues = showAll ? facts.issues : facts.issues.slice(0, 5);
  return (
    <div
      className={styles['insight-chapter']}
      data-enterprise-chapter="evidence"
    >
      <ChapterHeading
        title={props.chapter.title}
        period={props.period}
        headline={props.headline}
        onHeadline={(next) => props.onEdit('headline', next)}
        editable={props.editable}
      />
      <OperationKpiDeck kpis={facts.kpis} order={EVIDENCE_KPI_CODES} t={t} />
      <div className={styles['insight-report-split']}>
        <div className={styles['insight-report-primary']}>
          <section className={styles['insight-evidence-distribution']}>
            <h3 className={styles['insight-block-title']}>
              {t('evidence.distribution')}
            </h3>
            {bars.length ? (
              <div className={styles['insight-evidence-bars']}>
                {bars.map(({ label, value }) => (
                  <div
                    className={styles['insight-evidence-bar-row']}
                    data-insight-evidence-category={label}
                    key={label}
                  >
                    <span className={styles['insight-evidence-bar-label']}>
                      {label}
                    </span>
                    <div
                      className={styles['insight-evidence-track']}
                      aria-hidden="true"
                    >
                      <i style={{ width: `${(value / maximum) * 100}%` }} />
                    </div>
                    <strong>
                      {value} {distribution?.unit}
                    </strong>
                  </div>
                ))}
              </div>
            ) : (
              <p className={styles['insight-ops-guidance']}>
                {t('evidence.distributionEmpty')}
              </p>
            )}
          </section>
        </div>
        <aside className={styles['insight-report-aside']}>
          <section className={styles['insight-evidence-objects']}>
            <h3 className={styles['insight-block-title']}>
              <button
                type="button"
                className={styles['insight-ops-title-button']}
                aria-expanded={showAll}
                onClick={() => setShowAll((current) => !current)}
              >
                {t('evidence.objectsTitle')}
              </button>
            </h3>
            {visibleIssues.length ? (
              <dl className={styles['insight-evidence-object-list']}>
                {visibleIssues.map((issue) => (
                  <div
                    className={styles['insight-evidence-object-row']}
                    data-insight-evidence-object={issue.objectKey}
                    key={`${issue.ruleCode}-${issue.objectKey}`}
                  >
                    <dt>{issue.objectKey}</dt>
                    <dd>
                      <strong>{formatObserved(issue.observed)}</strong>
                      {issue.observed === null ? null : (
                        <small> {issue.unit}</small>
                      )}
                    </dd>
                  </div>
                ))}
              </dl>
            ) : (
              <p className={styles['insight-ops-guidance']}>
                {t('evidence.objectsEmpty')}
              </p>
            )}
            {facts.issues.length > 5 ? (
              <p className={styles['insight-ops-hint']}>
                {t('ops.showAllHint')}
              </p>
            ) : null}
          </section>
          <IssueAlerts
            issues={[]}
            analysis={props.analysis}
            recommendation={props.recommendation}
            onAnalysis={(next) => props.onEdit('analysis', next)}
            onRecommendation={(next) => props.onEdit('recommendation', next)}
            editable={props.editable}
          />
        </aside>
      </div>
      <ChapterSources facts={facts} />
    </div>
  );
}

const cashWeekLabel = (period: string | undefined, week: number) => {
  const match = /^(\d{4})-(\d{2})$/.exec(period ?? '');
  if (!match) return `W${week}`;
  const date = new Date(
    Date.UTC(Number(match[1]), Number(match[2]), 1 + (week - 1) * 7),
  );
  const month = String(date.getUTCMonth() + 1).padStart(2, '0');
  const day = String(date.getUTCDate()).padStart(2, '0');
  return `${month}-${day}`;
};

const forecastChange = (
  delta: number | null,
  rawUnit: string,
  t: ProfitTranslator,
) => {
  if (delta === null) return t('deltaMissing');
  if (Math.abs(delta) < ZERO_TOLERANCE) return t('ops.flat');
  const value = formatProfitNumber(Math.abs(delta));
  const unit = rawUnit === '%' ? t('cash.percentagePoint') : rawUnit;
  return t(delta > 0 ? 'cash.changeIncrease' : 'cash.changeDecrease', {
    value,
    unit,
  });
};

const comparisonTitle = (code: string, t: ProfitTranslator) =>
  code === 'OP_RATE' ? t('cash.compareMargin') : t('cash.compareProfit');

/** Enterprise funds and measures chapter: four forecast cards, weekly cash line and comparison. */
export function ChapterMeasuresEnterprise(props: ChapterProps) {
  const intl = useIntl();
  const t: ProfitTranslator = (key, values) =>
    intl.formatMessage({ id: `pages.reports.view.${key}` }, values);
  const facts = factsOf(props.chapter);
  const [showMeasures, setShowMeasures] = useState(false);
  const forecasts = facts.forecasts.map(forecastDisplay);
  const cash = facts.cashWeeks;
  const minimum = cash.reduce(
    (current, week) => (week.balance < current.balance ? week : current),
    cash[0],
  );
  const option = cash.length
    ? {
        grid: { left: 10, right: 20, top: 30, bottom: 24, containLabel: true },
        tooltip: {
          trigger: 'axis',
          backgroundColor: 'rgba(12, 46, 73, 0.94)',
          borderWidth: 0,
          textStyle: { color: '#fff', fontSize: 12 },
        },
        xAxis: {
          type: 'category',
          boundaryGap: false,
          data: cash.map((week) => cashWeekLabel(props.period, week.week)),
          axisLine: { lineStyle: { color: '#b9d4e7' } },
          axisTick: { show: false },
          axisLabel: {
            color: '#365b7e',
            fontSize: 10,
            interval: 1,
            margin: 10,
          },
        },
        yAxis: {
          type: 'value',
          scale: true,
          splitNumber: 3,
          axisLabel: { color: '#365b7e', fontSize: 11 },
          splitLine: { lineStyle: { color: '#dce9f5', type: 'dashed' } },
        },
        series: [
          {
            name: t('cash.balance'),
            type: 'line',
            smooth: 0.18,
            symbol: 'circle',
            symbolSize: 8,
            lineStyle: { width: 3, color: '#226ccc' },
            itemStyle: { color: '#226ccc' },
            data: cash.map((week, index) => ({
              value: week.balance,
              symbolSize: index === cash.length - 1 ? 9 : 8,
              itemStyle: {
                color: index === cash.length - 1 ? '#07867d' : '#226ccc',
              },
              label: {
                show:
                  index === 0 || index % 3 === 0 || index === cash.length - 1,
                position: index === 0 ? 'bottom' : 'top',
                color: '#365b7e',
                fontSize: 10,
                formatter: ({ value }: { value: number }) =>
                  formatProfitNumber(value),
              },
            })),
          },
        ],
      }
    : null;
  const chartRef = useReportChart(option);
  const measures = facts.tables.find(
    (table) => table.title === '本月措施与承诺',
  );
  const measureRows = measures?.rows ?? [];
  return (
    <div
      className={styles['insight-chapter']}
      data-enterprise-chapter="measures"
    >
      <ChapterHeading
        title={props.chapter.title}
        period={props.period}
        headline={props.headline}
        onHeadline={(next) => props.onEdit('headline', next)}
        editable={props.editable}
      />
      {forecasts.length ? (
        <div className={styles['insight-kpi-grid']}>
          {forecasts.flatMap((item) => [
            <article
              className={styles['insight-kpi-card']}
              data-code={`${item.code}_ACTUAL`}
              data-status={item.current === null ? 'MISSING_INPUT' : 'COMPUTED'}
              data-tone={item.current === null ? 'unavailable' : 'normal'}
              data-unit={item.unit}
              key={`${item.code}-actual`}
            >
              <div className={styles['insight-kpi-label']}>{item.label}</div>
              <div className={styles['insight-kpi-value']}>
                <span className={styles['insight-kpi-number']}>
                  {formatProfitNumber(item.current)}
                </span>
                {item.unit ? (
                  <span className={styles['insight-kpi-unit']}>
                    {item.unit}
                  </span>
                ) : null}
              </div>
              <div className={styles['insight-kpi-delta']}>
                {t('cash.actualNote')}
              </div>
            </article>,
            <article
              className={styles['insight-kpi-card']}
              data-code={`${item.code}_FORECAST`}
              data-status={
                item.forecast === null ? 'MISSING_INPUT' : 'COMPUTED'
              }
              data-tone={item.forecast === null ? 'unavailable' : 'normal'}
              data-unit={item.unit}
              key={`${item.code}-forecast`}
            >
              <div className={styles['insight-kpi-label']}>
                {t('cash.forecast')}
              </div>
              <div className={styles['insight-kpi-value']}>
                <span className={styles['insight-kpi-number']}>
                  {formatProfitNumber(item.forecast)}
                </span>
                {item.unit ? (
                  <span className={styles['insight-kpi-unit']}>
                    {item.unit}
                  </span>
                ) : null}
              </div>
              <div className={styles['insight-kpi-delta']}>
                {forecastChange(item.delta, item.raw.unit, t)}
              </div>
            </article>,
          ])}
        </div>
      ) : null}
      <div className={styles['insight-report-split']}>
        <div className={styles['insight-report-primary']}>
          <section className={styles['insight-cash-outlook']}>
            <h3 className={styles['insight-block-title']}>
              {t('cash.weekBalanceTitle', { unit: t('profitRevenue.unitWan') })}
            </h3>
            {option ? (
              <>
                <div ref={chartRef} className={styles['insight-cash-chart']} />
                <div className={styles['insight-cash-minimum']}>
                  <span>
                    {t('cash.minimumLabel', {
                      date: cashWeekLabel(props.period, minimum.week),
                    })}
                  </span>
                  <strong>
                    {formatProfitNumber(minimum.balance)}{' '}
                    {t('profitRevenue.unitWan')}
                  </strong>
                </div>
              </>
            ) : (
              <p className={styles['insight-ops-guidance']}>
                {t('cash.empty')}
              </p>
            )}
          </section>
        </div>
        <aside className={styles['insight-report-aside']}>
          <section className={styles['insight-cash-compare-block']}>
            <h3 className={styles['insight-block-title']}>
              {t('cash.compareTitle')}
            </h3>
            <div className={styles['insight-cash-compare-grid']}>
              {forecasts.map((item) => (
                <article
                  className={styles['insight-cash-compare-card']}
                  data-insight-cash-compare={item.code}
                  key={item.code}
                >
                  <div className={styles['insight-cash-compare-label']}>
                    {comparisonTitle(item.code, t)}
                  </div>
                  <div className={styles['insight-cash-compare-value']}>
                    <strong>{formatProfitNumber(item.forecast)}</strong>
                    {item.unit ? <span>{item.unit}</span> : null}
                  </div>
                  <div className={styles['insight-cash-compare-meta']}>
                    {t('cash.compareCurrent', {
                      value: formatProfitNumber(item.current),
                      unit: item.unit,
                      change: forecastChange(item.delta, item.raw.unit, t),
                    })}
                  </div>
                </article>
              ))}
            </div>
          </section>
          <button
            type="button"
            className={styles['insight-cash-measures']}
            aria-expanded={showMeasures}
            disabled={!measureRows.length}
            onClick={() => setShowMeasures((current) => !current)}
          >
            <span>{t('cash.measures')}</span>
            <strong>
              {t('cash.measureCount', { count: measureRows.length })}
            </strong>
          </button>
          {showMeasures && measureRows.length ? (
            <div className={styles['insight-cash-measure-list']}>
              {measureRows.map((row) => (
                <div
                  className={styles['insight-cash-measure-row']}
                  key={row[0]}
                >
                  <strong>{row[2]}</strong>
                  <span>
                    {[row[1], row[3], row[4]].filter(Boolean).join(' · ')}
                  </span>
                </div>
              ))}
            </div>
          ) : null}
          <IssueAlerts
            issues={[]}
            analysis={props.analysis}
            recommendation={props.recommendation}
            onAnalysis={(next) => props.onEdit('analysis', next)}
            onRecommendation={(next) => props.onEdit('recommendation', next)}
            editable={props.editable}
          />
        </aside>
      </div>
      <ChapterSources facts={facts} />
    </div>
  );
}

const signedCount = (value: number | null) => {
  if (value === null) return '—';
  if (value === 0) return '0';
  return `${value > 0 ? '+' : ''}${value}`;
};

/** Enterprise follow-up chapter: four progression counts, comparison matrix and current items. */
export function ChapterFollowupEnterprise(props: ChapterProps) {
  const intl = useIntl();
  const t: ProfitTranslator = (key, values) =>
    intl.formatMessage({ id: `pages.reports.view.${key}` }, values);
  const facts = factsOf(props.chapter);
  const [showAll, setShowAll] = useState(false);
  const orderedKpis = FOLLOWUP_KPI_CODES.map((code) =>
    facts.kpis.find((item) => item.code === code),
  ).filter((item): item is ReportKpi => Boolean(item));
  const currentTable =
    facts.tables.find((table) => table.title === '本月新增及持续事项索引') ??
    facts.tables.at(-1);
  const currentRows = currentTable?.rows ?? [];
  const visibleRows = showAll ? currentRows : currentRows.slice(0, 5);
  const priorActions = facts.tables.find(
    (table) => table.title === '上个月说要解决的问题做了没有',
  );
  const indicatorTable = facts.tables.find(
    (table) => table.title === '做完后指标有没有改善',
  );
  const indicators = new Map<string, string>();
  const lineIndex = priorActions?.columns.indexOf('主线') ?? -1;
  const indicatorIndex = indicatorTable?.columns.indexOf('指标') ?? -1;
  (priorActions?.rows ?? []).forEach((row, index) => {
    const line = lineIndex >= 0 ? row[lineIndex] : row[2];
    const indicator =
      indicatorIndex >= 0
        ? indicatorTable?.rows[index]?.[indicatorIndex]
        : indicatorTable?.rows[index]?.[1];
    if (line && indicator) indicators.set(line, indicator);
  });
  return (
    <div
      className={styles['insight-chapter']}
      data-enterprise-chapter="followup"
    >
      <ChapterHeading
        title={props.chapter.title}
        period={props.period}
        headline={props.headline}
        onHeadline={(next) => props.onEdit('headline', next)}
        editable={props.editable}
      />
      <OperationKpiDeck kpis={facts.kpis} order={FOLLOWUP_KPI_CODES} t={t} />
      <div className={styles['insight-report-split']}>
        <div className={styles['insight-report-primary']}>
          <section className={styles['insight-followup-progress']}>
            <h3 className={styles['insight-block-title']}>
              {t('followup.progressTitle')}
            </h3>
            <div className={styles['insight-table-wrap']}>
              <table
                className={styles['insight-facts-table']}
                aria-label={t('followup.progressTitle')}
              >
                <thead>
                  <tr>
                    <th scope="col">{t('followup.columnStatus')}</th>
                    <th data-numeric="true" scope="col">
                      {t('followup.columnCurrent')}
                    </th>
                    <th data-numeric="true" scope="col">
                      {t('followup.columnPrevious')}
                    </th>
                    <th data-numeric="true" scope="col">
                      {t('followup.columnChange')}
                    </th>
                  </tr>
                </thead>
                <tbody>
                  {orderedKpis.map((kpi) => {
                    const previous =
                      kpi.value !== null && kpi.delta !== null
                        ? kpi.value - kpi.delta
                        : null;
                    return (
                      <tr data-insight-followup-row={kpi.code} key={kpi.code}>
                        <td>{kpi.label}</td>
                        <td data-numeric="true">
                          {formatProfitNumber(kpi.value)}
                        </td>
                        <td data-numeric="true">
                          {formatProfitNumber(previous)}
                        </td>
                        <td data-numeric="true">{signedCount(kpi.delta)}</td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </section>
        </div>
        <aside className={styles['insight-report-aside']}>
          <section className={styles['insight-followup-items']}>
            <h3 className={styles['insight-block-title']}>
              <button
                type="button"
                className={styles['insight-ops-title-button']}
                aria-expanded={showAll}
                onClick={() => setShowAll((current) => !current)}
              >
                {t('followup.currentTitle')}
              </button>
            </h3>
            {visibleRows.length ? (
              <dl className={styles['insight-followup-list']}>
                {visibleRows.map((row) => {
                  const indicator = indicators.get(row[1]);
                  return (
                    <div
                      className={styles['insight-followup-row']}
                      data-insight-followup-item={row[0]}
                      key={row[0]}
                    >
                      <dt>{row[0]}</dt>
                      <dd>{indicator ? `${row[1]} · ${indicator}` : row[1]}</dd>
                    </div>
                  );
                })}
              </dl>
            ) : (
              <p className={styles['insight-ops-guidance']}>
                {t('followup.empty')}
              </p>
            )}
            {currentRows.length > 5 ? (
              <p className={styles['insight-ops-hint']}>
                {t('ops.showAllHint')}
              </p>
            ) : null}
          </section>
          <IssueAlerts
            issues={[]}
            analysis={props.analysis}
            recommendation={props.recommendation}
            onAnalysis={(next) => props.onEdit('analysis', next)}
            onRecommendation={(next) => props.onEdit('recommendation', next)}
            editable={props.editable}
          />
        </aside>
      </div>
      <ChapterSources facts={facts} />
    </div>
  );
}
