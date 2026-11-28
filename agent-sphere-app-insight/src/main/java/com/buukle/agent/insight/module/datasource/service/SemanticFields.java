package com.buukle.agent.insight.module.datasource.service;

import java.util.Locale;
import java.util.Map;

/** Resolves semantic field names from Excel headers or physical column names. */
public final class SemanticFields {

    private static final Map<String, String> ALIASES = Map.ofEntries(
            Map.entry("net_revenue", "net_revenue"),
            Map.entry("gross_profit", "gross_profit"),
            Map.entry("contribution", "contribution"),
            Map.entry("on_time", "on_time"),
            Map.entry("delivered", "delivered"),
            Map.entry("order_line", "order_line"),
            Map.entry("order_line_id", "order_line"),
            Map.entry("receivable_amount", "receivable_amount"),
            Map.entry("overdue_days", "overdue_days"),
            Map.entry("净收入_元", "net_revenue"),
            Map.entry("毛利_元", "gross_profit"),
            Map.entry("订单贡献_元", "contribution"),
            Map.entry("应收金额_元", "receivable_amount"),
            Map.entry("应收余额_元", "receivable_amount"),
            Map.entry("逾期天数", "overdue_days"),
            Map.entry("订单行", "order_line"),
            Map.entry("订单行编码", "order_line"),
            Map.entry("是否按时签收", "on_time"),
            Map.entry("按时签收", "on_time"),
            Map.entry("是否交付", "delivered"),
            Map.entry("交付", "delivered"));

    private SemanticFields() {
    }

    public static String resolve(String label) {
        if (label == null) {
            return "";
        }
        String key = label.trim();
        String direct = ALIASES.get(key);
        if (direct != null) {
            return direct;
        }
        return ALIASES.getOrDefault(key.toLowerCase(Locale.ROOT), key);
    }
}
