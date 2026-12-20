package com.buukle.agent.insight.module.dataset.service;

import com.buukle.agent.insight.module.dataset.dto.PaidSalesSummary;
import com.buukle.agent.insight.module.dataset.mapper.DatasetRowMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Aggregates the paid rows of one already selected business month in the mart. */
@Service
@RequiredArgsConstructor
public class PaidSalesService {
    public static final List<String> PAID_STATUSES = List.of(
            "已支付", "支付成功", "已付款", "已完成", "交易成功", "已退款", "全额退款",
            "部分退款", "是", "paid", "refunded", "1", "true");
    private static final int MINIMUM_REPEAT_ORDERS = 2;
    private static final String DECIMAL_AMOUNT = "^[+-]?([0-9]+([.][0-9]*)?|[.][0-9]+)$";
    private final DatasetRowMapper rows;

    public PaidSalesSummary summarize(Long tenantId, Long salesId, LocalDate asOf, Map<String, String> columns) {
        return rows.paidSales(tenantId, salesId, asOf, columns, PAID_STATUSES, MINIMUM_REPEAT_ORDERS, DECIMAL_AMOUNT);
    }
}
