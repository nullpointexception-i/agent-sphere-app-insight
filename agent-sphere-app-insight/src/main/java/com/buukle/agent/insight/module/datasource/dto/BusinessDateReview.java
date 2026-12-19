package com.buukle.agent.insight.module.datasource.dto;

import java.util.List;

/** The date evidence and period groups discovered during workbook review. */
public record BusinessDateReview(
        String source,
        Integer column,
        String period,
        List<String> candidatePeriods,
        List<PeriodSummary> periods,
        List<WorkbookPreviewVO.Issue> issues) {

    public BusinessDateReview {
        candidatePeriods = candidatePeriods == null ? List.of() : List.copyOf(candidatePeriods);
        periods = periods == null ? List.of() : List.copyOf(periods);
        issues = issues == null ? List.of() : List.copyOf(issues);
    }

    public record PeriodSummary(String period, int rowCount, List<Integer> sourceRows) {
        public PeriodSummary {
            sourceRows = sourceRows == null ? List.of() : List.copyOf(sourceRows);
        }
    }
}
