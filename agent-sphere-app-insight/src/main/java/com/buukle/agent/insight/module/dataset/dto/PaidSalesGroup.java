package com.buukle.agent.insight.module.dataset.dto;

import java.math.BigDecimal;

/** Paid order-line totals, before evaluating the metric formula. */
public record PaidSalesGroup(String key, BigDecimal grossGmv, BigDecimal refundAmount, long rowCount) {
}
