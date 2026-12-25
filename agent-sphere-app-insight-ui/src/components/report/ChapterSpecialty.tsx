import type { ReportPageBlock } from '@/services/reportApi';
import type { ChapterProps } from './ChapterStandard';
import { factsOf } from './ChapterStandard';
import {
  ChapterHeading,
  ChapterSources,
  ChartBlock,
  EditableText,
  FactsTable,
  IssueAlerts,
  KpiRow,
} from './ReportBlocks';
import styles from './ReportView.module.css';

const normalizedNarrative = (text: string) => text.replace(/\s+/g, '');

/**
 * Specialty chapter layout (sales D01 / manufacturing D06 / sector boards): stacked pages,
 * each with its own conclusion, KPI cards, typed charts and tables. Page conclusions are
 * session-editable like the chapter narrative; numbers stay frozen (ADR 0007/0008).
 */
export function ChapterSpecialty(props: ChapterProps) {
  const facts = factsOf(props.chapter);
  const pages: ReportPageBlock[] = facts.pages ?? [];
  const pageEdits = props.pageEdits ?? {};
  const sectorLayout = props.chapter.componentKey.startsWith('sector-');
  return (
    <div className={styles['insight-chapter']}>
      {pages.length === 0 ? (
        <ChapterHeading
          title={props.chapter.title}
          period={props.period}
          headline={props.headline}
          onHeadline={(next) => props.onEdit('headline', next)}
          editable={props.editable}
        />
      ) : null}
      {pages.map((page, pageIndex) => {
        const pageConclusion = pageEdits[page.pageKey] ?? page.conclusion;
        const showPageConclusion =
          pageIndex === 0 ||
          normalizedNarrative(pageConclusion) !==
            normalizedNarrative(props.headline);
        const charts = page.facts.series.map((series) => (
          <ChartBlock
            key={`${series.title}-${series.unit}`}
            series={series}
            onDrill={props.onDrill}
          />
        ));
        const tables = page.facts.tables.map((table) => (
          <FactsTable
            key={`${table.title}-${table.note}`}
            table={table}
            readable
          />
        ));
        const split = charts.length > 0 && tables.length > 0;
        return (
          <section
            key={page.pageKey}
            className={`${styles['insight-report-page']} ${styles['insight-specialty-page']}`}
          >
            <div className={styles['insight-page-heading']}>
              {sectorLayout ? null : (
                <span className={styles['insight-page-index']}>
                  {String(pageIndex + 1).padStart(2, '0')}
                </span>
              )}
              <div>
                <h3 className={styles['insight-page-title']}>{page.title}</h3>
                {showPageConclusion ? (
                  <div className={styles['insight-page-conclusion']}>
                    <EditableText
                      text={pageConclusion}
                      onCommit={(next) =>
                        props.onPageEdit?.(page.pageKey, next)
                      }
                      editable={props.editable}
                    />
                  </div>
                ) : null}
              </div>
            </div>
            <KpiRow kpis={page.facts.kpis} />
            {split ? (
              <div className={styles['insight-report-split']}>
                <div className={styles['insight-report-primary']}>{charts}</div>
                <aside className={styles['insight-report-aside']}>
                  {tables}
                </aside>
              </div>
            ) : (
              <div className={styles['insight-report-stack']}>
                {charts}
                {tables}
              </div>
            )}
          </section>
        );
      })}
      <IssueAlerts
        issues={facts.issues}
        analysis={props.analysis}
        recommendation={props.recommendation}
        onAnalysis={(next) => props.onEdit('analysis', next)}
        onRecommendation={(next) => props.onEdit('recommendation', next)}
        editable={props.editable}
      />
      <ChapterSources facts={facts} />
    </div>
  );
}
