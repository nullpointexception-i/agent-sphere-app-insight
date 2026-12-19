package com.buukle.agent.insight.module.report.dto;

import com.buukle.agent.insight.module.dataset.dto.ManufacturingCostRow;
import com.buukle.agent.insight.module.metric.dto.MetricResultStatus;
import com.buukle.agent.insight.module.datasource.dto.ImportSourceVO;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A requested direct-cost ranking rule and its frozen product groups. */
public record CostRanking(String metricCode, String dimension, Integer limit) {
    public static final String DIRECT_COST = "DIRECT_COST";
    public static final String PRODUCT_CODE = "product_code";
    public static final List<String> METRICS = List.of(DIRECT_COST);
    public static final List<String> DIMENSIONS = List.of(PRODUCT_CODE);
    public static final int MAX_LIMIT = 20;
    private static final int RULE_FIELDS = 3;

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static CostRanking parse(JsonNode rule) {
        var value = rule.path("limit");
        if (rule.size() != RULE_FIELDS || !value.isIntegralNumber() || !value.canConvertToInt()) {
            throw new IllegalArgumentException("expected only metricCode, dimension and integer limit");
        }
        return new CostRanking(rule.path("metricCode").textValue(), rule.path("dimension").textValue(),
                value.intValue());
    }

    public record Result(CostRanking rule, Long costVersionId, String metricVersion, String formulaSnapshot,
                         String unit, List<Group> groups) { }

    public record Group(String key, BigDecimal materialCost, BigDecimal laborCost,
                        BigDecimal manufacturingOverhead, BigDecimal value, long rowCount,
                        MetricResultStatus status) { }

    public record Rows(Long reportId, String period, Long datasetVersionId, Long costVersionId,
                       CostRanking rule, String key, int page, int size, long total,
                       ImportSourceVO source, List<ManufacturingCostRow> rows) { }

    public static void validate(List<CostRanking> requested, List<String> dimensions) {
        if (requested == null || dimensions == null) {
            throw new IllegalArgumentException("cost rankings are required");
        }
        Set<String> selected = new HashSet<>();
        for (CostRanking rule : requested) {
            if (rule == null || !DIRECT_COST.equals(rule.metricCode()) || !PRODUCT_CODE.equals(rule.dimension())
                    || !dimensions.contains(rule.dimension())
                    || rule.limit() == null || rule.limit() < 1 || rule.limit() > MAX_LIMIT
                    || !selected.add(rule.metricCode() + ":" + rule.dimension())) {
                throw new IllegalArgumentException("invalid, duplicate or unavailable cost ranking");
            }
        }
    }
}
