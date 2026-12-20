package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.report.dto.CostRanking;
import com.buukle.agent.insight.module.report.dto.ExpenseRanking;
import com.buukle.agent.insight.module.metric.dto.MetricComparisonVO;
import com.buukle.agent.insight.module.report.dto.SalesRanking;
import com.buukle.agent.insight.module.report.service.ReportService.ReportMetric;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The worker must use this persisted snapshot, never the latest template or dataset. The SSO
 * subject and per-chapter AS task ids live here so any worker can resume polling after a
 * restart; the subject is an identity reference, never a token.
 */
record MonthlySnapshot(UUID requestId, String period, String scope, String perspective, String datasetVersion,
                       String subject, Template template, List<String> sections, List<ReportMetric> metrics,
                       Long jobId, Chapter chapter, List<SalesRanking.Result> salesRankings,
                       List<CostRanking.Result> costRankings, List<ExpenseRanking.Result> expenseRankings,
                       List<Chapter> chapters) {
    MonthlySnapshot(UUID requestId, String period, String scope, String perspective, String datasetVersion,
                    String subject, Template template, List<String> sections, List<ReportMetric> metrics,
                    Long jobId, Chapter chapter, List<SalesRanking.Result> salesRankings,
                    List<CostRanking.Result> costRankings, List<ExpenseRanking.Result> expenseRankings) {
        this(requestId, period, scope, perspective, datasetVersion, subject, template, sections, metrics, jobId,
                chapter, salesRankings, costRankings, expenseRankings, null);
    }

    MonthlySnapshot(UUID requestId, String period, String scope, String perspective, String datasetVersion,
                    String subject, Template template, List<String> sections, List<ReportMetric> metrics,
                    Long jobId, Chapter chapter, List<SalesRanking.Result> salesRankings) {
        this(requestId, period, scope, perspective, datasetVersion, subject, template, sections, metrics, jobId,
                chapter, salesRankings, List.of(), List.of(), null);
    }

    MonthlySnapshot {
        sections = sections == null ? List.of() : List.copyOf(sections);
        metrics = metrics == null ? List.of() : List.copyOf(metrics);
        salesRankings = salesRankings == null ? List.of() : List.copyOf(salesRankings);
        costRankings = costRankings == null ? List.of() : List.copyOf(costRankings);
        expenseRankings = expenseRankings == null ? List.of() : List.copyOf(expenseRankings);
        if (chapters == null || chapters.isEmpty()) {
            chapters = chapter == null ? List.of() : List.of(chapter);
        } else {
            chapters = List.copyOf(chapters);
        }
        if (chapter == null && !chapters.isEmpty()) {
            chapter = chapters.getFirst();
        }
    }

    record Template(Long id, String name, Integer version, Map<String, String> sectionTitles,
                    Map<String, Object> displayParams) { }

    record Comparison(ComparisonPoint previous, ComparisonPoint yearAgo, ComparisonPoint benchmark,
                      List<ComparisonPoint> benchmarks, ComparisonPoint target) {
        Comparison {
            benchmarks = benchmarks == null ? java.util.Collections.emptyList() : List.copyOf(benchmarks);
        }

        static Comparison from(MetricComparisonVO value) {
            if (value == null) return null;
            return new Comparison(ComparisonPoint.from(value.previous()), ComparisonPoint.from(value.yearAgo()),
                    ComparisonPoint.from(value.benchmark()), value.benchmarks().stream()
                            .map(ComparisonPoint::from).toList(), ComparisonPoint.from(value.target()));
        }
    }

    record ComparisonPoint(String period, String status, String reason, java.math.BigDecimal value, String unit,
                           Long resultId, Long datasetVersionId, String datasetVersion, String asOf,
                           String metricVersion, String formulaSnapshot, String scopeType, String scopeKey,
                           Map<String, Long> sourceVersionIds, Long benchmarkId, String benchmarkType,
                           String name, String source, String version, java.math.BigDecimal delta,
                           java.math.BigDecimal relativeChange, java.math.BigDecimal percentagePoints,
                           String changeReason) {
        ComparisonPoint {
            sourceVersionIds = sourceVersionIds == null ? java.util.Collections.emptyMap()
                    : Map.copyOf(sourceVersionIds);
        }

        static ComparisonPoint from(MetricComparisonVO.Point point) {
            if (point == null) return null;
            return new ComparisonPoint(point.period(), point.status(), point.reason(), point.value(), point.unit(),
                    point.resultId(), point.datasetVersionId(), point.datasetVersion(), point.asOf(),
                    point.metricVersion(), point.formulaSnapshot(), point.scopeType(), point.scopeKey(),
                    point.sourceVersionIds(), point.benchmarkId(), point.benchmarkType(), point.name(),
                    point.source(), point.version(), point.delta(), point.relativeChange(),
                    point.percentagePoints(), point.changeReason());
        }
    }

    enum ChapterStatus { PENDING, PROCESSING, VERIFIED, MISSING_INPUT, FAILED }

    record Chapter(ChapterStatus status, String analysis, String verification, String recommendation, String error,
                   Long taskId, Long taskSubmittedAt) {
        Chapter(ChapterStatus status, String analysis, String verification, String recommendation, String error) {
            this(status, analysis, verification, recommendation, error, null, null);
        }

        static Chapter pending() {
            return new Chapter(ChapterStatus.PENDING, null, null, null, null);
        }

        static Chapter processing(long taskId, long submittedAt) {
            return new Chapter(ChapterStatus.PROCESSING, null, null, null, null, taskId, submittedAt);
        }

        static Chapter missing(String reason) {
            return new Chapter(ChapterStatus.MISSING_INPUT, null, null, null, reason);
        }

        static Chapter failed(String code) {
            return new Chapter(ChapterStatus.FAILED, null, null, null, code);
        }

        Chapter withTask(Long taskId, Long taskSubmittedAt) {
            return new Chapter(status, analysis, verification, recommendation, error, taskId, taskSubmittedAt);
        }
    }

    MonthlySnapshot withChapter(Chapter result) {
        List<Chapter> next = new ArrayList<>(chapters);
        if (next.isEmpty()) {
            next.add(result);
        } else {
            next.set(0, result);
        }
        return withChapters(next);
    }

    MonthlySnapshot withChapters(List<Chapter> result) {
        List<Chapter> next = result == null ? List.of() : List.copyOf(result);
        return new MonthlySnapshot(requestId, period, scope, perspective, datasetVersion, subject, template,
                sections, metrics, jobId, next.isEmpty() ? null : next.getFirst(), salesRankings,
                costRankings, expenseRankings, next);
    }
}
