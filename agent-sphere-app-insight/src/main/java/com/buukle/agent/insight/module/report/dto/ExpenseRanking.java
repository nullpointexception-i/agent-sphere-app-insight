package com.buukle.agent.insight.module.report.dto;

import com.buukle.agent.insight.module.dataset.dto.ExpenseRow;
import com.buukle.agent.insight.module.datasource.dto.ImportSourceVO;
import com.buukle.agent.insight.module.metric.dto.MetricResultStatus;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A requested variable-cost composition ranking and its frozen expense groups. */
public record ExpenseRanking(String metricCode, String dimension, Integer limit) {
    public static final String VARIABLE_COST = "VARIABLE_COST";
    public static final String EXPENSE_CATEGORY = "expense_category";
    public static final int MAX_LIMIT = 20;
    private static final int RULE_FIELDS = 3;

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static ExpenseRanking parse(JsonNode rule) {
        var value = rule.path("limit");
        if (rule.size() != RULE_FIELDS || !value.isIntegralNumber() || !value.canConvertToInt()) {
            throw new IllegalArgumentException("expected only metricCode, dimension and integer limit");
        }
        return new ExpenseRanking(rule.path("metricCode").textValue(), rule.path("dimension").textValue(),
                value.intValue());
    }

    public record Result(ExpenseRanking rule, Long expenseVersionId, String metricVersion,
                         String formulaSnapshot, String unit, List<Group> groups) { }

    public record Group(String key, BigDecimal value, long rowCount, MetricResultStatus status) { }

    public record Rows(Long reportId, String period, Long datasetVersionId, Long expenseVersionId,
                       ExpenseRanking rule, String key, int page, int size, long total,
                       ImportSourceVO source, List<ExpenseRow> rows) { }

    public static void validate(List<ExpenseRanking> requested, List<String> dimensions) {
        if (requested == null || dimensions == null) {
            throw new IllegalArgumentException("expense rankings are required");
        }
        Set<String> selected = new HashSet<>();
        for (ExpenseRanking rule : requested) {
            if (rule == null || !VARIABLE_COST.equals(rule.metricCode()) || !EXPENSE_CATEGORY.equals(rule.dimension())
                    || !dimensions.contains(rule.dimension()) || rule.limit() == null || rule.limit() < 1
                    || rule.limit() > MAX_LIMIT || !selected.add(rule.metricCode() + ":" + rule.dimension())) {
                throw new IllegalArgumentException("invalid, duplicate or unavailable expense ranking");
            }
        }
    }
}
