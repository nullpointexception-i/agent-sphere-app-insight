package com.buukle.agent.insight.module.dataset.dto;

import java.math.BigDecimal;
import java.util.List;

/** Reviewed measures are additive within one business month and table version. */
public record FulfillmentFields(BigDecimal openingInventory, BigDecimal closingInventory,
                                BigDecimal pickingLines, BigDecimal pickingErrorLines) {
    public static final String OPENING = "opening_inventory";
    public static final String CLOSING = "closing_inventory";
    public static final List<String> BALANCES = List.of(OPENING, CLOSING);
    public static final String LINE_UNIT = "LINE";
    public static final String LINES = "picking_lines";
    public static final String ERRORS = "picking_error_lines";
    public static final List<String> COUNTS = List.of(LINES, ERRORS);

    public BigDecimal value(String field) {
        return switch (field) {
            case OPENING -> openingInventory;
            case CLOSING -> closingInventory;
            case LINES -> pickingLines;
            case ERRORS -> pickingErrorLines;
            default -> throw new IllegalArgumentException("unknown fulfillment field");
        };
    }
}
