import { useIntl } from '@umijs/max';
import type { ReportKpi } from '@/services/reportApi';
import type { ChapterProps } from './ChapterStandard';
import { factsOf } from './ChapterStandard';
import { ChapterHeading, ChapterSources, IssueAlerts } from './ReportBlocks';
import styles from './ReportView.module.css';
import { formatProfitNumber } from './reportProfit';

const KPI_ORDER = ['OP', 'OP_RATE', 'REV', 'COGS'];

const round2 = (value: number) => Math.round(value * 100) / 100;

/** Enterprise profit and revenue chapter laid out as the prototype flow and cost list. */
export function ChapterProfitRevenue(props: ChapterProps) {
  const intl = useIntl();
  const t = (key: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id: `pages.reports.view.${key}` }, values);
  const facts = factsOf(props.chapter);
  const orderedKpis = KPI_ORDER.map((code) =>
    facts.kpis.find((item) => item.code === code),
  ).filter((item): item is ReportKpi => Boolean(item));
  const kpiValue = (code: string) =>
    facts.kpis.find((item) => item.code === code)?.value ?? null;
  const revenue = kpiValue('REV');
  const operatingProfit = kpiValue('OP');
  const costsAndExpenses =
    revenue !== null && operatingProfit !== null
      ? round2(revenue - operatingProfit)
      : null;
  const unit = facts.kpis.find((item) => item.code === 'REV')?.unit ?? '';
  const costTable = facts.tables[0];
  const costRows = costTable?.rows ?? [];
  const costUnit = costTable?.note?.trim() || unit;

  const kpiNote = (kpi: ReportKpi) => {
    if (kpi.code === 'REV') return t('profitRevenue.confirmRevenueNote');
    if (kpi.code === 'COGS') return t('profitRevenue.monthlyCloseNote');
    if (kpi.status !== 'COMPUTED' || kpi.delta === null) {
      return t('deltaMissing');
    }
    if (Math.abs(kpi.delta) < 0.000001) return t('profitRevenue.momFlat');
    const key =
      kpi.delta < 0 ? 'profitRevenue.momDecrease' : 'profitRevenue.momIncrease';
    return t(key, {
      value: formatProfitNumber(Math.abs(kpi.delta)),
      unit: kpi.deltaUnit ?? '',
    });
  };

  return (
    <div className={styles['insight-chapter']}>
      <ChapterHeading
        title={props.chapter.title}
        period={props.period}
        headline={props.headline}
        onHeadline={(next) => props.onEdit('headline', next)}
        editable={props.editable}
      />
      <div className={styles['insight-kpi-grid']}>
        {orderedKpis.map((kpi) => {
          const unavailable = kpi.status !== 'COMPUTED';
          const risk =
            !unavailable &&
            kpi.code === 'OP' &&
            kpi.delta !== null &&
            kpi.delta < 0 &&
            kpi.unit !== '%';
          const tone = unavailable ? 'unavailable' : risk ? 'risk' : 'normal';
          return (
            <article
              className={styles['insight-kpi-card']}
              data-code={kpi.code}
              data-status={kpi.status}
              data-tone={tone}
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
              <div className={styles['insight-kpi-delta']}>{kpiNote(kpi)}</div>
              {unavailable && kpi.reason ? (
                <div className={styles['insight-kpi-reason']}>{kpi.reason}</div>
              ) : null}
            </article>
          );
        })}
      </div>
      <div className={styles['insight-report-split']}>
        <div className={styles['insight-report-primary']}>
          <section className={styles['insight-profit-flow-block']}>
            <h3 className={styles['insight-block-title']}>
              {t('profitRevenue.flowTitle')}
            </h3>
            <div className={styles['insight-profit-flow']}>
              <div
                className={`${styles['insight-profit-flow-step']} ${styles['insight-profit-flow-revenue']}`}
                data-insight-profit-flow-step="revenue"
              >
                <strong>
                  {formatProfitNumber(revenue)}
                  {revenue !== null ? <small>{unit}</small> : null}
                </strong>
                <span>{t('profitRevenue.confirmRevenue')}</span>
              </div>
              <div
                className={`${styles['insight-profit-flow-step']} ${styles['insight-profit-flow-cost']}`}
                data-insight-profit-flow-step="costs"
              >
                <strong>
                  {formatProfitNumber(costsAndExpenses)}
                  {costsAndExpenses !== null ? <small>{unit}</small> : null}
                </strong>
                <span>{t('profitRevenue.minusCosts')}</span>
              </div>
              <div
                className={`${styles['insight-profit-flow-step']} ${styles['insight-profit-flow-profit']}`}
                data-insight-profit-flow-step="profit"
                data-negative={
                  operatingProfit !== null && operatingProfit < 0
                    ? 'true'
                    : undefined
                }
              >
                <strong>
                  {formatProfitNumber(operatingProfit)}
                  {operatingProfit !== null ? <small>{unit}</small> : null}
                </strong>
                <span>{t('profitRevenue.operatingProfit')}</span>
              </div>
            </div>
          </section>
        </div>
        <aside className={styles['insight-report-aside']}>
          <section className={styles['insight-profit-cost-block']}>
            <h3 className={styles['insight-block-title']}>
              {t('profitRevenue.costTitle')}
            </h3>
            <dl className={styles['insight-profit-cost-list']}>
              {costRows.map(([label, value]) => {
                const hasValue = Boolean(value && value.trim() !== '—');
                return (
                  <div
                    className={styles['insight-profit-cost-row']}
                    data-insight-profit-cost-row={label}
                    key={label}
                  >
                    <dt>{label}</dt>
                    <dd>
                      <strong>{value || '—'}</strong>
                      {hasValue && costUnit ? <small>{costUnit}</small> : null}
                    </dd>
                  </div>
                );
              })}
            </dl>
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
