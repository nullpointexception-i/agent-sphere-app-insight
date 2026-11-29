package com.buukle.agent.insight.module.datasource.service;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Resolves semantic field names from Excel headers or physical column names. */
public final class SemanticFields {

    private static final int MAX_LABEL_LENGTH = 256;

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

    /** Resolves a known semantic alias, or null when the label is not mapped. */
    public static String resolve(String label) {
        if (label == null) {
            return null;
        }
        String key = label.trim();
        if (key.isEmpty()) {
            return null;
        }
        String direct = ALIASES.get(key);
        if (direct != null) {
            return direct;
        }
        return ALIASES.get(key.toLowerCase(Locale.ROOT));
    }

    /** Generates a unique ASCII placeholder for an unmapped column. */
    public static String unmapped(int index, Set<String> seen) {
        String base = "unmapped_" + index;
        String candidate = base;
        int suffix = 2;
        while (!seen.add(candidate)) {
            candidate = base + "_" + suffix;
            suffix++;
        }
        return candidate;
    }

    /** Keeps the original header for display while respecting the column limit. */
    public static String label(String value) {
        String label = value == null ? "" : value.trim();
        return label.length() <= MAX_LABEL_LENGTH ? label : label.substring(0, MAX_LABEL_LENGTH);
    }
}
