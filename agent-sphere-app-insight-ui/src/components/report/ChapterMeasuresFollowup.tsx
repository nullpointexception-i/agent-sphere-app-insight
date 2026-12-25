import { useIntl } from '@umijs/max';
import type { ChapterProps } from './ChapterStandard';
import { factsOf } from './ChapterStandard';
import { ChapterShell } from './ReportBlocks';
import styles from './ReportView.module.css';
import { useReportChart } from './useReportChart';

const MEASURE_NUMBER = new Intl.NumberFormat('zh-CN', {
  maximumFractionDigits: 2,
});

const formatMeasureValue = (value: number | null) =>
  value === null ? '—' : MEASURE_NUMBER.format(value);
const forecastValue = (forecast: { unit: string; forecast: number | null }) =>
  forecast.unit === '元' && forecast.forecast !== null
    ? forecast.forecast / 10000
    : forecast.forecast;
const forecastUnit = (unit: string) => (unit === '元' ? '万元' : unit);

/** 组件5 资金与措施: forecast cards + 13-week cash projection + measure/scenario tables. */
export function ChapterMeasures(props: ChapterProps) {
  const intl = useIntl();
  const facts = factsOf(props.chapter);
  const cash = facts.cashWeeks;
  const cashLabel = (key: string) =>
    intl.formatMessage({ id: `pages.reports.view.cash.${key}` });
  const option = cash.length
    ? {
        color: ['#0d998c', '#0077b5', '#91a9bd'],
        tooltip: {
          trigger: 'axis',
          backgroundColor: 'rgba(12, 46, 73, 0.94)',
          borderWidth: 0,
          textStyle: { color: '#fff', fontSize: 12 },
        },
        legend: {
          bottom: 0,
          left: 'center',
          icon: 'roundRect',
          itemWidth: 11,
          itemHeight: 10,
          itemGap: 18,
          textStyle: { color: '#365b7e', fontSize: 11 },
        },
        grid: { left: 12, right: 16, top: 24, bottom: 46, containLabel: true },
        xAxis: {
          type: 'category',
          data: cash.map((week) => `W${week.week}`),
          axisLine: { lineStyle: { color: '#b9d4e7' } },
          axisTick: { show: false },
          axisLabel: { color: '#365b7e', fontSize: 11, margin: 10 },
        },
        yAxis: {
          type: 'value',
          splitNumber: 4,
          axisLabel: { color: '#365b7e', fontSize: 11 },
          splitLine: { lineStyle: { color: '#dce9f5', type: 'dashed' } },
        },
        series: [
          {
            name: cashLabel('balance'),
            type: 'line',
            smooth: 0.18,
            symbol: 'circle',
            symbolSize: 7,
            lineStyle: { width: 3 },
            data: cash.map((week) => week.balance),
          },
          {
            name: cashLabel('inflow'),
            type: 'bar',
            barMaxWidth: 22,
            itemStyle: { borderRadius: [3, 3, 0, 0] },
            data: cash.map((week) => week.inflow),
          },
          {
            name: cashLabel('outflow'),
            type: 'bar',
            barMaxWidth: 22,
            itemStyle: { borderRadius: [3, 3, 0, 0] },
            data: cash.map((week) => week.outflow),
          },
        ],
      }
    : null;
  const ref = useReportChart(option);
  return (
    <ChapterShell
      title={props.chapter.title}
      period={props.period}
      headline={props.headline}
      onHeadline={(next) => props.onEdit('headline', next)}
      facts={facts}
      analysis={props.analysis}
      recommendation={props.recommendation}
      onAnalysis={(next) => props.onEdit('analysis', next)}
      onRecommendation={(next) => props.onEdit('recommendation', next)}
      editable={props.editable}
    >
      {facts.forecasts.length ? (
        <div className={styles['insight-forecast-grid']}>
          {facts.forecasts.map((forecast) => (
            <article
              className={styles['insight-forecast-card']}
              key={forecast.code}
            >
              <div className={styles['insight-forecast-label']}>
                {forecast.label} · {forecast.targetPeriod}
              </div>
              <div className={styles['insight-forecast-value']}>
                <strong>{formatMeasureValue(forecastValue(forecast))}</strong>
                <span>{forecastUnit(forecast.unit)}</span>
              </div>
              <div className={styles['insight-forecast-meta']}>
                {forecast.method} · {forecast.reliability}
              </div>
            </article>
          ))}
        </div>
      ) : null}
      {option ? (
        <section className={styles['insight-chart-block']}>
          <h3 className={styles['insight-block-title']}>
            <span>{cashLabel('title')}</span>
            <small>{` · ${cashLabel('unit')}`}</small>
          </h3>
          <div ref={ref} className={styles['insight-chart-canvas']} />
        </section>
      ) : null}
    </ChapterShell>
  );
}

/** 组件6 上月复盘: registration counts + three-question tables + item index. */
export function ChapterFollowup(props: ChapterProps) {
  const facts = factsOf(props.chapter);
  return (
    <ChapterShell
      title={props.chapter.title}
      period={props.period}
      headline={props.headline}
      onHeadline={(next) => props.onEdit('headline', next)}
      facts={facts}
      analysis={props.analysis}
      recommendation={props.recommendation}
      onAnalysis={(next) => props.onEdit('analysis', next)}
      onRecommendation={(next) => props.onEdit('recommendation', next)}
      editable={props.editable}
    />
  );
}
