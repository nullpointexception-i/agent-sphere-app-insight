import { useIntl } from '@umijs/max';
import type { ChapterProps } from './ChapterStandard';
import { factsOf } from './ChapterStandard';
import { ChapterHeading, ChapterSources, IssueAlerts } from './ReportBlocks';
import styles from './ReportView.module.css';
import type { ProfitTranslator } from './reportProfit';
import { formatProfitNumber } from './reportProfit';
import {
  formatSectorChange,
  formatSectorMom,
  sectorPageFacts,
  sectorReviewRows,
} from './reportSectorBusiness';

const ReviewAmount = ({
  value,
  unit,
}: {
  value: number | null;
  unit: string;
}) => {
  if (value === null) return <span>—</span>;
  return (
    <>
      <span>{formatProfitNumber(value)}</span>
      {unit ? <small>{unit}</small> : null}
    </>
  );
};

/** Cross-month business review: four metric comparisons followed by old-debt recovery analysis. */
export function ChapterSectorReview(props: ChapterProps) {
  const intl = useIntl();
  const t: ProfitTranslator = (key, values) =>
    intl.formatMessage({ id: `pages.reports.view.${key}` }, values);
  const outerFacts = factsOf(props.chapter);
  const pageTitle = outerFacts.pages?.[0]?.title || props.chapter.title;
  const facts = sectorPageFacts(outerFacts);
  const rows = sectorReviewRows(facts);

  return (
    <div className={styles['insight-chapter']} data-sector-review="true">
      <ChapterHeading
        title={pageTitle}
        period={props.period}
        headline={props.headline}
        onHeadline={(next) => props.onEdit('headline', next)}
        editable={props.editable}
      />
      <div className={styles['insight-kpi-grid']}>
        {rows.map((row) => {
          const unavailable = row.status !== 'COMPUTED' || row.current === null;
          return (
            <button
              type="button"
              className={`${styles['insight-kpi-card']} ${styles['insight-sector-review-card']}`}
              data-code={row.code}
              data-status={row.status}
              data-tone={unavailable ? 'unavailable' : 'normal'}
              data-unit={row.unit}
              disabled={!row.drillSheet}
              key={row.code}
              onClick={() => props.onDrill?.(row.drillSheet)}
            >
              <span className={styles['insight-kpi-label']}>{row.label}</span>
              <span className={styles['insight-kpi-value']}>
                <span className={styles['insight-kpi-number']}>
                  {formatProfitNumber(row.current)}
                </span>
                {row.unit ? (
                  <span className={styles['insight-kpi-unit']}>{row.unit}</span>
                ) : null}
              </span>
              <span className={styles['insight-kpi-delta']}>
                {formatSectorMom(row, t)}
              </span>
              {unavailable && row.reason ? (
                <span className={styles['insight-kpi-reason']}>
                  {row.reason}
                </span>
              ) : null}
            </button>
          );
        })}
      </div>
      <div className={styles['insight-sector-review-grid']}>
        <section className={styles['insight-sector-review-panel']}>
          <h3 className={styles['insight-block-title']}>
            {t('sector.review.previousToCurrent')}
          </h3>
          <div className={styles['insight-sector-review-rows']}>
            {rows.map((row) => (
              <button
                type="button"
                className={styles['insight-sector-review-row']}
                data-insight-review-compare={row.code}
                disabled={!row.drillSheet}
                key={row.code}
                onClick={() => props.onDrill?.(row.drillSheet)}
              >
                <span className={styles['insight-sector-review-label']}>
                  {row.label}
                </span>
                <strong className={styles['insight-sector-review-values']}>
                  <ReviewAmount value={row.previous} unit={row.unit} />
                  <i aria-hidden="true">→</i>
                  <ReviewAmount value={row.current} unit={row.unit} />
                </strong>
              </button>
            ))}
          </div>
        </section>
        <aside className={styles['insight-sector-review-side']}>
          <section className={styles['insight-sector-review-panel']}>
            <h3 className={styles['insight-block-title']}>
              {t('sector.review.momChange')}
            </h3>
            <div className={styles['insight-sector-review-rows']}>
              {rows.map((row) => (
                <button
                  type="button"
                  className={styles['insight-sector-review-row']}
                  data-insight-review-change={row.code}
                  disabled={!row.drillSheet}
                  key={row.code}
                  onClick={() => props.onDrill?.(row.drillSheet)}
                >
                  <span className={styles['insight-sector-review-label']}>
                    {row.label}
                  </span>
                  <strong className={styles['insight-sector-review-delta']}>
                    {formatSectorChange(
                      row.delta,
                      row.deltaUnit ?? row.unit,
                      t,
                    )}
                  </strong>
                </button>
              ))}
            </div>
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
