package com.buukle.agent.insight.module.report.dto;

import com.buukle.agent.insight.module.dataset.dto.PaidOrderRow;
import com.buukle.agent.insight.module.metric.dto.MetricResultStatus;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A requested display rule, not a client-supplied value or group. */
public record SalesRanking(String metricCode, String dimension, Integer limit) {
    public static final String REVENUE = "SALES_REVENUE";
    public static final String REFUND_RATE = "REFUND_RATE";
    public static final List<String> METRICS = List.of(REVENUE, REFUND_RATE);
    public static final int MAX_LIMIT = 20;
    private static final int RULE_FIELDS = 3;

    // Do not let permissive JSON coercion turn a fractional limit into a different confirmed rule.
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static SalesRanking parse(JsonNode rule) {
        var limit = rule.path("limit");
        if (rule.size() != RULE_FIELDS || !limit.isIntegralNumber() || !limit.canConvertToInt()) {
            throw new IllegalArgumentException("expected only metricCode, dimension and integer limit");
        }
        return new SalesRanking(rule.path("metricCode").textValue(), rule.path("dimension").textValue(), limit.intValue());
    }

    public record Result(SalesRanking rule, Long salesVersionId, String metricVersion, String formulaSnapshot,
                         String unit, List<Group> groups) { }

    public record Group(String key, BigDecimal grossGmv, BigDecimal refundAmount, long rowCount,
                        BigDecimal value, MetricResultStatus status) { }

    public record Orders(Long reportId, String period, Long datasetVersionId, Long salesVersionId,
                         SalesRanking rule, String key, List<PaidOrderRow> orders) { }

    public static void validate(List<SalesRanking> requested, List<String> dimensions) {
        Set<String> selected = new HashSet<>();
        for (SalesRanking rule : requested) {
            if (rule == null || rule.metricCode == null || !METRICS.contains(rule.metricCode)
                    || rule.dimension == null || !dimensions.contains(rule.dimension)
                    || rule.limit == null || rule.limit < 1 || rule.limit > MAX_LIMIT
                    || !selected.add(rule.metricCode + ":" + rule.dimension)) {
                throw new IllegalArgumentException("invalid, duplicate or unavailable sales ranking");
            }
        }
    }
}
