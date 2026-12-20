package com.buukle.agent.insight.module.dataset.dto;

import java.util.List;

/** Stable semantic keys written at review time, independent of the original account spelling. */
public final class ExpenseCategory {
    public static final String CATEGORY = "expense_category";
    public static final String PLATFORM = "platform_fee";
    public static final String PROMOTION = "promotion_fee";
    public static final String PACKAGING = "packaging_fee";
    public static final String LOGISTICS = "logistics_fee";
    public static final String AFTER_SALES = "after_sales_expense";
    public static final String SELLING = "selling_expense";
    public static final String MANAGEMENT = "management_expense";
    public static final String EXCLUDED = "excluded";
    public static final String SERVICE_FEE = "after_sales_fee";
    public static final String DIFFERENCE = "after_sales_difference";
    public static final List<String> VARIABLE = List.of(PLATFORM, PROMOTION, PACKAGING, LOGISTICS, AFTER_SALES, SELLING);

    private ExpenseCategory() {}
}
