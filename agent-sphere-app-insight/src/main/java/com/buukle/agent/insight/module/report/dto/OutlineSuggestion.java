package com.buukle.agent.insight.module.report.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;

/** Only the draft is editable. Insight owns the context and supplies both sides of the preview. */
public record OutlineSuggestion(String period, Long datasetVersionId, String perspective,
                                Long templateId, Integer templateVersion, Draft before, Draft after) {
    public record Request(@NotBlank String period, @NotNull Long datasetVersionId, @NotBlank String perspective,
                          Long templateId, Integer templateVersion, @NotNull Draft current,
                          @NotBlank @Size(max = 500) String instruction) { }

    public record Draft(List<String> sections, Map<String, String> sectionTitles,
                        List<SalesRanking> salesRankings,
                        @JsonInclude(JsonInclude.Include.NON_EMPTY) List<CostRanking> costRankings,
                        @JsonInclude(JsonInclude.Include.NON_EMPTY) List<ExpenseRanking> expenseRankings) {
        public Draft {
            salesRankings = salesRankings == null ? List.of() : List.copyOf(salesRankings);
            costRankings = costRankings == null ? List.of() : List.copyOf(costRankings);
            expenseRankings = expenseRankings == null ? List.of() : List.copyOf(expenseRankings);
        }

        public Draft(List<String> sections, Map<String, String> sectionTitles, List<SalesRanking> salesRankings) {
            this(sections, sectionTitles, salesRankings, List.of(), List.of());
        }
    }
}
