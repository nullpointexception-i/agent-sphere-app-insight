package com.buukle.agent.insight.module.trace.dto;

import java.math.BigDecimal;

/** Receivable ageing grouped by order line. */
public record CashflowVO(
        String objectKey,
        BigDecimal receivable,
        BigDecimal current,
        BigDecimal days1To30,
        BigDecimal days31To60,
        BigDecimal daysOver60) {
}
