import type { ReportChapter } from '@/services/reportApi';
import { ChapterShell, ChartBlock } from './ReportBlocks';

export interface ChapterProps {
  chapter: ReportChapter;
  period?: string;
  headline: string;
  analysis: string;
  recommendation: string;
  editable: boolean;
  onEdit: (
    field: 'headline' | 'analysis' | 'recommendation',
    next: string,
  ) => void;
  onDrill?: (sheet: string | null) => void;
  pageEdits?: Record<string, string>;
  onPageEdit?: (pageKey: string, next: string) => void;
}

const emptyFacts = {
  kpis: [],
  ribbon: [],
  series: [],
  tables: [],
  issues: [],
  forecasts: [],
  cashWeeks: [],
  sources: [],
  pages: [],
};

export const factsOf = (chapter: ReportChapter) => chapter.facts ?? emptyFacts;

/** 组件1 经营总览: headline + KPI + ribbon + trend/grouped chart + breakdown table. */
export function ChapterOverview(props: ChapterProps) {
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
    >
      {facts.series.map((series) => (
        <ChartBlock
          key={series.title}
          series={series}
          onDrill={props.onDrill}
        />
      ))}
    </ChapterShell>
  );
}

/** 组件2 对象分析: department object distribution + calculation source table. */
export function ChapterObjects(props: ChapterProps) {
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
    >
      {facts.series.map((series) => (
        <ChartBlock
          key={series.title}
          series={series}
          onDrill={props.onDrill}
        />
      ))}
    </ChapterShell>
  );
}

/** 组件3 目标对照: registered annual goals + monthly formal goal matrix. */
export function ChapterTargets(props: ChapterProps) {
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
    ></ChapterShell>
  );
}

/** 组件4 协同核实: rule hit distribution + evidence table. */
export function ChapterEvidence(props: ChapterProps) {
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
    >
      {facts.series.map((series) => (
        <ChartBlock
          key={series.title}
          series={series}
          onDrill={props.onDrill}
        />
      ))}
    </ChapterShell>
  );
}
