package com.buukle.agent.insight.module.report.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The frozen input of one monthly report: released dataset version, frozen metric results
 * and series, and the per-chapter composition state. Workers must use this snapshot, never
 * the latest catalog or dataset; corrections flow through a new release and an explicit retry.
 */
record MonthlySnapshot(
        UUID requestId,
        String period,
        String scope,
        String perspective,
        String perspectiveName,
        Long datasetVersionId,
        String datasetVersion,
        String subject,
        List<String> sections,
        Map<String, ReportChapterComposer.FrozenMetric> metrics,
        Map<String, List<ReportChapterComposer.MonthPoint>> series,
        List<Chapter> chapters,
        Long jobId) {

    MonthlySnapshot {
        sections = sections == null ? List.of() : List.copyOf(sections);
        metrics = metrics == null ? java.util.Collections.emptyMap() : Map.copyOf(metrics);
        series = series == null ? java.util.Collections.emptyMap() : Map.copyOf(series);
        chapters = chapters == null ? List.of() : List.copyOf(chapters);
    }

    enum ChapterStatus { PENDING, PROCESSING, VERIFIED, MISSING_INPUT, FAILED }

    /** One chapter bound to a reusable layout component; narrative strings are session-editable in the UI. */
    record Chapter(String code, String componentKey, String title, String shortTitle,
                   ChapterStatus status, String headline, String analysis, String recommendation,
                   ChapterFacts facts, String error) {

        static Chapter pending(String code, String componentKey, String title, String shortTitle) {
            return new Chapter(code, componentKey, title, shortTitle, ChapterStatus.PENDING,
                    null, null, null, null, null);
        }

        static Chapter failed(Chapter chapter, String error) {
            return new Chapter(chapter.code(), chapter.componentKey(), chapter.title(),
                    chapter.shortTitle(), ChapterStatus.FAILED, chapter.headline(),
                    chapter.analysis(), chapter.recommendation(), chapter.facts(), error);
        }
    }

    MonthlySnapshot withChapters(List<Chapter> next) {
        return new MonthlySnapshot(requestId, period, scope, perspective, perspectiveName,
                datasetVersionId, datasetVersion, subject, sections, metrics, series, next, jobId);
    }

    MonthlySnapshot withJob(Long id) {
        return new MonthlySnapshot(requestId, period, scope, perspective, perspectiveName,
                datasetVersionId, datasetVersion, subject, sections, metrics, series, chapters, id);
    }
}
