package com.buukle.agent.insight.module.dataset.dto;

import java.math.BigDecimal;
import java.util.List;

/** The three normalized CNY measures in a confirmed manufacturing ledger. */
public record CostComponents(BigDecimal materialCost, BigDecimal laborCost, BigDecimal manufacturingOverhead) {
    public static final String MATERIAL = "material_cost";
    public static final String LABOR = "labor_cost";
    public static final String OVERHEAD = "manufacturing_overhead";
    public static final List<String> FIELDS = List.of(MATERIAL, LABOR, OVERHEAD);

    public BigDecimal amount(String field) {
        return switch (field) {
            case MATERIAL -> materialCost;
            case LABOR -> laborCost;
            case OVERHEAD -> manufacturingOverhead;
            default -> throw new IllegalArgumentException("unknown manufacturing component");
        };
    }
}
