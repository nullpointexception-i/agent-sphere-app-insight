package com.buukle.agent.insight.module.dataset.dto;

import java.math.BigDecimal;

/** Aggregate values only. Null means incomplete input, not an empty set of paid rows. */
public record PaidSalesSummary(BigDecimal paidRows, BigDecimal paidOrders, BigDecimal payingUsers,
                               BigDecimal repeatBuyers, BigDecimal soldSkus,
                               BigDecimal grossGmv, BigDecimal refundAmount) {
}
