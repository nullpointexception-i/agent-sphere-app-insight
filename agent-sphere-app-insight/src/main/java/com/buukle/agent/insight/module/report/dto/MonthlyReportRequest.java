package com.buukle.agent.insight.module.report.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Final selection, not a client-supplied metric or AS identity. */
public record MonthlyReportRequest(@NotNull UUID requestId, @NotBlank String period, @NotNull Long datasetVersionId,
                                   @NotBlank String perspective, @NotBlank String scope, List<String> sections,
                                   @NotBlank String packCode, @NotNull @Size(min = 1, max = 64) List<@NotNull Long> metricResultIds,
                                   Long templateId, Integer templateVersion, Map<String, String> sectionTitles,
                                   List<SalesRanking> salesRankings, List<CostRanking> costRankings,
                                   List<ExpenseRanking> expenseRankings) {
    public ReportOutlineDTO outline() {
        return new ReportOutlineDTO(period, datasetVersionId, perspective, sections, salesRankings,
                costRankings, expenseRankings, metricResultIds);
    }
}
