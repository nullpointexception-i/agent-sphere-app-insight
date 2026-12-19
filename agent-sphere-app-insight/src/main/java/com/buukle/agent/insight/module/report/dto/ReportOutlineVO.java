package com.buukle.agent.insight.module.report.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/** Confirming an outline does not generate or persist a report. */
public record ReportOutlineVO(String period, Long datasetVersionId, String perspective,
                              String scope, List<String> sections,
                              @JsonInclude(JsonInclude.Include.NON_EMPTY) List<SalesRanking> salesRankings,
                              @JsonInclude(JsonInclude.Include.NON_EMPTY) List<CostRanking> costRankings,
                              @JsonInclude(JsonInclude.Include.NON_EMPTY) List<ExpenseRanking> expenseRankings,
                              @JsonInclude(JsonInclude.Include.NON_EMPTY) List<Long> metricResultIds) {
    public ReportOutlineVO(String period, Long datasetVersionId, String perspective, String scope,
                           List<String> sections, List<SalesRanking> salesRankings) {
        this(period, datasetVersionId, perspective, scope, sections, salesRankings, List.of(), List.of(), null);
    }

    public ReportOutlineVO(String period, Long datasetVersionId, String perspective, String scope,
                           List<String> sections, List<SalesRanking> salesRankings, List<Long> metricResultIds) {
        this(period, datasetVersionId, perspective, scope, sections, salesRankings, List.of(), List.of(), metricResultIds);
    }
}
