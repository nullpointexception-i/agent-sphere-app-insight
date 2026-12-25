import { useIntl } from '@umijs/max';
import type { ReportKpi } from '@/services/reportApi';
import type { ChapterProps } from './ChapterStandard';
import { factsOf } from './ChapterStandard';
import { ChapterHeading, ChapterSources, IssueAlerts } from './ReportBlocks';
import styles from './ReportView.module.css';
import { formatProfitNumber } from './reportProfit';

const KPI_ORDER = ['OP', 'OP_RATE', 'targets', 'reviewed'];

/** Enterprise target chapter: two-period actuals, review counts and registered goals. */
export function ChapterTargetsEnterprise(props: ChapterProps) {
  const intl = useIntl();
  const t = (key: string, values?: Record<string, string | number>) =>
    intl.formatMessage({ id: `pages.reports.view.${key}` }, values);
  const facts = factsOf(props.chapter);
  const orderedKpis = KPI_ORDER.map((code) =>
    facts.kpis.find((item) => item.code === code),
  ).filter((item): item is ReportKpi => Boolean(item));
  const labelFor = (code: string) => {
    if (code === 'OP') return t('profitRevenue.metric.operatingProfit');
    if (code === 'OP_RATE') return t('profitRevenue.metric.operatingMargin');
    if (code === 'targets') return t('target.registered');
    return t('target.reviewed');
  };
  const kpiNote = (kpi: ReportKpi) => {
    if (kpi.code === 'targets') return t('target.registeredNote');
    if (kpi.code === 'reviewed') return t('target.reviewedNote');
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
  const actualTable = facts.tables[0];
  const reviewTable = facts.tables[1];
  const actualRows = (actualTable?.rows ?? []).map((row, index) => {
    const code = KPI_ORDER[index] ?? 'OP';
    const kpi = orderedKpis.find((item) => item.code === code);
    const unit = code === 'OP_RATE' ? '%' : (kpi?.unit ?? '');
    return {
      code,
      label: `${labelFor(code)}（${unit}）`,
      current: row[1] ?? '—',
      previous: row[2] ?? '—',
      difference: row[3] ?? '—',
    };
  });
  const targetRows = reviewTable?.rows ?? [];

  return (
    <div className={styles['insight-chapter']}>
      <ChapterHeading
        title={t('target.eyebrowTitle')}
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
              <div className={styles['insight-kpi-label']}>
                {labelFor(kpi.code)}
              </div>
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
          <section className={styles['insight-target-actual-block']}>
            <h3 className={styles['insight-block-title']}>
              {t('target.actualTitle')}
            </h3>
            <div className={styles['insight-table-wrap']}>
              <table
                className={styles['insight-facts-table']}
                aria-label={t('target.actualTitle')}
              >
                <thead>
                  <tr>
                    <th scope="col">{t('target.column.indicator')}</th>
                    <th data-numeric="true" scope="col">
                      {t('target.column.current')}
                    </th>
                    <th data-numeric="true" scope="col">
                      {t('target.column.previous')}
                    </th>
                    <th data-numeric="true" scope="col">
                      {t('target.column.diff')}
                    </th>
                  </tr>
                </thead>
                <tbody>
                  {actualRows.map((row) => (
                    <tr
                      data-insight-target-actual-row={row.code}
                      key={row.code}
                    >
                      <td>{row.label}</td>
                      <td data-numeric="true">{row.current}</td>
                      <td data-numeric="true">{row.previous}</td>
                      <td data-numeric="true">{row.difference}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </section>
        </div>
        <aside className={styles['insight-report-aside']}>
          <section className={styles['insight-target-review-block']}>
            <h3 className={styles['insight-block-title']}>
              {t('target.reviewTitle')}
            </h3>
            {targetRows.length ? (
              <dl className={styles['insight-target-review-list']}>
                {targetRows.map(([label, target, status]) => (
                  <div
                    className={styles['insight-target-review-row']}
                    data-insight-target-review-row={label}
                    key={label}
                  >
                    <dt>{label}</dt>
                    <dd>
                      <strong>{target}</strong>
                      <small>· {status}</small>
                    </dd>
                  </div>
                ))}
              </dl>
            ) : (
              <p className={styles['insight-target-guidance']}>
                {t('target.emptyGuidance')}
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
