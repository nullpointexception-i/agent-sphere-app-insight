package com.buukle.agent.insight.module.dataset.dto;

import java.math.BigDecimal;

/**
 * One milestone-style chart row with a per-row drill key and three detail numbers.
 *
 * <p>Detail semantics depend on the chart type: oee carries availability / performance /
 * quality ratios; capacity carries demand / available hours (detailC null); efficiency
 * carries standard / actual / extra hours; otif carries met / due line counts (value is the
 * 0-1 rate); pricediff carries affected / total line counts (value is the variance amount).</p>
 */
public record LedgerMilestoneRow(String drill, String name, BigDecimal detailA,
                                 BigDecimal detailB, BigDecimal detailC, BigDecimal value) {
}
