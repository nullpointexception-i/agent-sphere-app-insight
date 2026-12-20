package com.buukle.agent.insight.module.metric.dto;

import com.buukle.agent.insight.module.metric.entity.MetricResult;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** Immutable pack metric result exposed to the UI. */
public record PackMetricResultVO(
        Long id,
        String metricCode,
        String metricVersion,
        Long datasetVersionId,
        String period,
        LocalDate asOf,
        String scopeType,
        String scopeKey,
        BigDecimal value,
        String unit,
        String status,
        LocalDateTime createdAt,
        String packCode,
        String formulaSnapshot,
        BigDecimal numerator,
        BigDecimal denominator,
        MetricBasis basis,
        String reason) {

    private static final String ZERO_DENOMINATOR = "ZERO_DENOMINATOR";
    private static final String UNKNOWN_REASON = "REASON_UNAVAILABLE";

    public static PackMetricResultVO from(MetricResult result) {
        MetricBasis basis = MetricBasis.read(result.getSourceRef());
        String reason = null;
        if (result.getValue() == null) {
            reason = basis != null && basis.reason() != null ? basis.reason()
                    : MetricResultStatus.NOT_CALCULABLE.name().equals(result.getStatus())
                    ? ZERO_DENOMINATOR : basis == null ? UNKNOWN_REASON : basis.missingInputs();
        }
        return new PackMetricResultVO(result.getId(), result.getMetricCode(),
                result.getMetricVersion(), result.getDatasetVersionId(), result.getPeriod(),
                result.getAsOf(), result.getScopeType(), result.getScopeKey(), result.getValue(),
                result.getUnit(), result.getStatus(), result.getCreatedAt(), result.getPackCode(),
                result.getFormulaSnapshot(), result.getNumerator(), result.getDenominator(),
                basis, reason);
    }
}
