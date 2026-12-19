package com.buukle.agent.insight.module.dataset.dto;

import java.math.BigDecimal;

/** Aggregated cost components for one confirmed product group. */
public record CostGroup(String productCode, BigDecimal materialCost, BigDecimal laborCost,
                        BigDecimal manufacturingOverhead, long rowCount) {
    public BigDecimal total() {
        return materialCost.add(laborCost).add(manufacturingOverhead);
    }
}
