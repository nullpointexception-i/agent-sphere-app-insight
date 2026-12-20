package com.buukle.agent.insight.module.dataset.dto;

import java.math.BigDecimal;

/** A single participating sheet line. No customer information or other raw columns. */
public record PaidOrderRow(int rowNo, String orderNo, BigDecimal grossGmv, BigDecimal refundAmount) {
}
