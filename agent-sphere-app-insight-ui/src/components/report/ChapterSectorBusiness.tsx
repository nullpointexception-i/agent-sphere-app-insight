import { useIntl } from '@umijs/max';
import type { ReportKpi, ReportSeries } from '@/services/reportApi';
import type { ChapterProps } from './ChapterStandard';
import { factsOf } from './ChapterStandard';
import { ChapterHeading, ChapterSources, IssueAlerts } from './ReportBlocks';
import styles from './ReportView.module.css';
import type { ProfitTranslator } from './reportProfit';
import { formatProfitNumber } from './reportProfit';
import {
  buildSectorBand,
  formatSectorChange,
  formatSectorMom,
  orderedSectorKpis,
  sectorPageFacts,
  sectorRankingRows,
  sectorRankingSeries,
  sectorTrendSeries,
} from './reportSectorBusiness';
import { useReportChart } from './useReportChart';

const buildTrendOption = (series: ReportSeries | undefined) => {
  if (!series) return null;
  const named = series.series[0];
  const values = named?.values ?? [];
  if (!values.some((value) => value !== null && Number.isFinite(value))) {
    return null;
  }
  return {
    grid: { left: 24, right: 24, top: 34, bottom: 28 },
    tooltip: {
      trigger: 'axis',
      backgroundColor: 'rgba(12, 46, 73, 0.94)',
      borderWidth: 0,
      padding: [8, 11],
      textStyle: { color: '#fff', fontSize: 12 },
      axisPointer: { lineStyle: { color: '#9fc5dc' } },
    },
    xAxis: {
      type: 'category',
      boundaryGap: false,
      data: series.labels,
      axisLine: { show: false },
      axisTick: { show: false },
      axisLabel: {
        interval: 0,
        color: '#365b7e',
        fontSize: 11,
        margin: 10,
      },
    },
    yAxis: {
      type: 'value',
      scale: true,
      show: false,
      splitNumber: 3,
      splitLine: { lineStyle: { color: '#d6e5f1', width: 1 } },
    },
    series: [
      {
        name: named?.name ?? series.title,
        type: 'line',
        smooth: 0.16,
        symbol: 'circle',
        symbolSize: 8,
        lineStyle: { width: 3, color: '#0b77af' },
        itemStyle: { color: '#0b77af', borderColor: '#fff', borderWidth: 2 },
        data: values.map((value, index) =>
          value === null || !Number.isFinite(value)
            ? null
            : {
                value,
                symbolSize: index === values.length - 1 ? 9 : 8,
                itemStyle: {
                  color: index === values.length - 1 ? '#079787' : '#0b77af',
                  borderColor: '#fff',
                  borderWidth: 2,
                },
              },
        ),
        label: {
          show: true,
          position: 'top',
          distance: 8,
          color: '#365b7e',
          fontSize: 11,
          formatter: (params: { value?: unknown }) => {
            const value = params.value;
            return typeof value === 'number' && Number.isFinite(value)
              ? formatProfitNumber(value)
              : '';
          },
        },
      },
    ],
  };
};

const SectorKpiDeck = ({
  kpis,
  currentCode,
  t,
}: {
  kpis: ReportKpi[];
  currentCode: string;
  t: ProfitTranslator;
}) => (
  <div className={styles['insight-kpi-grid']}>
    {orderedSectorKpis(kpis, currentCode).map((kpi) => {
      const unavailable = kpi.status !== 'COMPUTED';
      return (
        <article
          className={styles['insight-kpi-card']}
          data-code={kpi.code}
          data-sector-current={kpi.code === currentCode ? 'true' : undefined}
          data-status={kpi.status}
          data-tone={unavailable ? 'unavailable' : 'normal'}
          data-unit={kpi.unit}
          key={kpi.code}
        >
          <div className={styles['insight-kpi-label']}>{kpi.label}</div>
          <div className={styles['insight-kpi-value']}>
            <span className={styles['insight-kpi-number']}>
              {formatProfitNumber(kpi.value)}
            </span>
            {kpi.unit ? (
              <span className={styles['insight-kpi-unit']}>{kpi.unit}</span>
            ) : null}
          </div>
          <div className={styles['insight-kpi-delta']}>
            {formatSectorMom(kpi, t)}
          </div>
          {unavailable && kpi.reason ? (
            <div className={styles['insight-kpi-reason']}>{kpi.reason}</div>
          ) : null}
        </article>
      );
    })}
  </div>
);

/** Sector business board: current metric first, period comparison, trend and object contribution. */
export function ChapterSectorBusiness(props: ChapterProps) {
  const intl = useIntl();
  const t: ProfitTranslator = (key, values) =>
    intl.formatMessage({ id: `pages.reports.view.${key}` }, values);
  const facts = sectorPageFacts(factsOf(props.chapter));
  const currentCode = props.chapter.componentKey;
  const currentKpi = facts.kpis.find((item) => item.code === currentCode);
  const trend = sectorTrendSeries(facts);
  const rankingSeries = sectorRankingSeries(facts);
  const ranking = sectorRankingRows(rankingSeries);
  const band = buildSectorBand(facts, currentCode, props.period, t);
  const drillSheet =
    rankingSeries?.drillSheet ??
    trend?.drillSheet ??
    facts.sources.at(-1) ??
    null;
  const trendOption = buildTrendOption(trend);
  const trendRef = useReportChart(trendOption);
  const metricLabel = currentKpi?.label ?? props.chapter.title;
  const unit = trend?.unit ?? currentKpi?.unit ?? '';
  const maximum = Math.max(1, ...ranking.map((row) => Math.abs(row.value)));

  return (
    <div
      className={styles['insight-chapter']}
      data-sector-business={currentCode}
    >
      <ChapterHeading
        title={props.chapter.title}
        period={props.period}
        headline={props.headline}
        onHeadline={(next) => props.onEdit('headline', next)}
        editable={props.editable}
      />
      <SectorKpiDeck kpis={facts.kpis} currentCode={currentCode} t={t} />
      {band ? (
        <section
          className={styles['insight-sector-band']}
          aria-label={band.heading}
        >
          <button
            type="button"
            className={`${styles['insight-sector-band-cell']} ${styles['insight-sector-band-lead']}`}
            disabled={!drillSheet}
            onClick={() => props.onDrill?.(drillSheet)}
          >
            <b>{band.heading}</b>
            <small>{band.metricLabel}</small>
          </button>
          {band.items.map((item) => (
            <button
              type="button"
              className={`${styles['insight-sector-band-cell']} ${styles['insight-sector-band-item']}`}
              data-band-key={item.key}
              disabled={!drillSheet}
              key={item.key}
              onClick={() => props.onDrill?.(drillSheet)}
            >
              <small>{item.label}</small>
              {item.kind === 'change' ? (
                <strong className={styles['insight-sector-band-change']}>
                  {formatSectorChange(item.value, band.unit, t)}
                </strong>
              ) : (
                <span className={styles['insight-sector-band-value']}>
                  <strong>{formatProfitNumber(item.value)}</strong>
                  {item.value === null ? null : <span>{band.unit}</span>}
                </span>
              )}
            </button>
          ))}
        </section>
      ) : null}
      <div className={styles['insight-sector-spread']}>
        <section className={styles['insight-sector-trend-panel']}>
          <h3 className={styles['insight-block-title']}>
            <span>{metricLabel}</span>
            {unit ? <small>{` · ${unit}`}</small> : null}
            <small>{` · ${t('sector.monthlyChange')}`}</small>
          </h3>
          {trendOption ? (
            <button
              type="button"
              className={styles['insight-sector-trend-button']}
              aria-label={`${metricLabel} ${t('sector.monthlyChange')}`}
              disabled={!drillSheet}
              onClick={() => props.onDrill?.(drillSheet)}
            >
              <div
                ref={trendRef}
                className={styles['insight-sector-trend-canvas']}
              />
            </button>
          ) : (
            <p className={styles['insight-ops-guidance']}>
              {t('sector.noTrend')}
            </p>
          )}
        </section>
        <aside className={styles['insight-sector-side']}>
          <section className={styles['insight-sector-ranking-panel']}>
            <h3 className={styles['insight-block-title']}>
              <button
                type="button"
                className={styles['insight-ops-title-button']}
                disabled={!drillSheet}
                onClick={() => props.onDrill?.(drillSheet)}
              >
                {metricLabel}
              </button>
            </h3>
            {ranking.length ? (
              <div className={styles['insight-sector-ranking']}>
                {ranking.map((row) => (
                  <button
                    type="button"
                    className={styles['insight-sector-rank-row']}
                    data-negative={row.value < 0 ? 'true' : undefined}
                    data-sector-rank={row.label}
                    disabled={!drillSheet}
                    key={row.label}
                    aria-label={`${row.label} ${formatProfitNumber(row.value)} ${unit}`}
                    onClick={() => props.onDrill?.(drillSheet)}
                  >
                    <span>{row.label}</span>
                    <span
                      className={styles['insight-sector-rank-track']}
                      aria-hidden="true"
                    >
                      <i
                        style={{
                          width: `${(Math.abs(row.value) / maximum) * 100}%`,
                        }}
                      />
                    </span>
                    <strong>
                      {formatProfitNumber(row.value)}
                      {unit ? <small>{unit}</small> : null}
                    </strong>
                  </button>
                ))}
              </div>
            ) : (
              <p className={styles['insight-ops-guidance']}>
                {t('sector.noRanking')}
              </p>
            )}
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
