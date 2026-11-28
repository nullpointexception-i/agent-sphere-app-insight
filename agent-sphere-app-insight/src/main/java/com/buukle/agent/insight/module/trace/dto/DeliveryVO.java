package com.buukle.agent.insight.module.trace.dto;

import java.math.BigDecimal;

/** Delivery performance grouped by order line. */
public record DeliveryVO(
        String objectKey,
        long lineCount,
        BigDecimal delivered,
        BigDecimal onTime,
        BigDecimal onTimeRate) {
}
