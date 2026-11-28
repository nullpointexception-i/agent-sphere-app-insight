package com.buukle.agent.insight.module.scenario.dto;

import java.math.BigDecimal;
import java.util.List;

/** Baseline versus scenario result for one dataset version. */
public record ScenarioResultVO(
        Long datasetVersionId,
        BigDecimal baseRevenue,
        BigDecimal scenarioRevenue,
        BigDecimal revenueDelta,
        BigDecimal baseGrossProfit,
        BigDecimal scenarioGrossProfit,
        BigDecimal grossProfitDelta,
        BigDecimal scenarioMargin,
        List<String> notes) {
}
