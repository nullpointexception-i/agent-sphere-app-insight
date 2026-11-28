package com.buukle.agent.insight.module.metric.dto;

import java.math.BigDecimal;
import java.util.List;

/** Overview payload for the first screen. Codes are stable; the UI owns display copy. */
public record OverviewVO(
        String period,
        String dataNature,
        List<MetricVO> metrics,
        List<FindingVO> findings) {

    public record MetricVO(String code, String unit, BigDecimal value) {
    }

    public record FindingVO(String ruleId, String objectKey, BigDecimal amount, String status) {
    }
}
