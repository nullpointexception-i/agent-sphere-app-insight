package com.buukle.agent.insight.module.metric.dto;

import java.math.BigDecimal;
import java.util.List;

/** Operations-ledger overview: core cards and ratio cards with comparisons. */
public record LedgerOverviewVO(String period, List<Card> core, List<Card> ratios) {

    /**
     * One metric card; priorValue null when no comparable prior month, target null when unset.
     * numerator/denominator expose frozen ratio operands (met/total for line-rate metrics);
     * priorNumerator supports prior-period inventory labels; recent carries the trailing
     * six published values for sparkline-style cards (null when not applicable).
     */
    public record Card(
            String code,
            String name,
            String category,
            BigDecimal value,
            String unit,
            String status,
            BigDecimal priorValue,
            BigDecimal target,
            String direction,
            BigDecimal attainment,
            boolean highRisk,
            String reason,
            BigDecimal numerator,
            BigDecimal denominator,
            BigDecimal priorNumerator,
            List<BigDecimal> recent) {
    }
}
