package com.buukle.agent.insight.module.report.dto;

import java.util.List;

/** The explicit, ordered selection for one business month. */
public record ReportOutlineDTO(String period, Long datasetVersionId, String perspective, List<String> sections,
                               List<SalesRanking> salesRankings, List<CostRanking> costRankings,
                               List<ExpenseRanking> expenseRankings, List<Long> metricResultIds) {
    public ReportOutlineDTO(String period, Long datasetVersionId, String perspective, List<String> sections,
                            List<SalesRanking> salesRankings) {
        this(period, datasetVersionId, perspective, sections, salesRankings, List.of(), List.of(), null);
    }

    public ReportOutlineDTO(String period, Long datasetVersionId, String perspective, List<String> sections,
                            List<SalesRanking> salesRankings, List<Long> metricResultIds) {
        this(period, datasetVersionId, perspective, sections, salesRankings, List.of(), List.of(), metricResultIds);
    }
}
