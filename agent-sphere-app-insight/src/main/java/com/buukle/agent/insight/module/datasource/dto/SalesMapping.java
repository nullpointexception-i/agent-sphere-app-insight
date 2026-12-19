package com.buukle.agent.insight.module.datasource.dto;

import java.util.Map;

/** A layout rule only. Row and column numbers start at one, as in Excel. */
public record SalesMapping(String sheet, Integer headerRow, Map<String, Integer> columns,
                           Map<String, String> units, String layout, String tableType) {
    public static final String SALES = "sales";
    public static final String COST = "cost";
    public static final String EXPENSE = "expense";
    public static final String AFTER_SALES = "after_sales";
    public static final String BUDGET = "budget";
    public static final String INVENTORY = "inventory";
    public static final String PICKING = "picking";

    public boolean budget() {
        return BUDGET.equals(tableType);
    }

    public boolean fulfillment() {
        return PICKING.equals(tableType) || INVENTORY.equals(tableType);
    }

    public static boolean finance(String table) {
        return EXPENSE.equals(table) || AFTER_SALES.equals(table);
    }

    public SalesMapping {
        if (tableType == null) tableType = SALES;
        if (!SALES.equals(tableType) && !COST.equals(tableType) && !finance(tableType)
                && !BUDGET.equals(tableType) && !PICKING.equals(tableType) && !INVENTORY.equals(tableType)) {
            throw new IllegalArgumentException("unknown business table");
        }
    }

    public SalesMapping(String sheet, Integer headerRow, Map<String, Integer> columns,
                        Map<String, String> units, String layout) {
        this(sheet, headerRow, columns, units, layout, SALES);
    }

    public boolean finance() {
        return finance(tableType);
    }

    public boolean cost() {
        return COST.equals(tableType);
    }
}
