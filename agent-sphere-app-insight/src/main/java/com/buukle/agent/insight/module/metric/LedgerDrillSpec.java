package com.buukle.agent.insight.module.metric;

import java.util.List;

/**
 * A named read-only drill into one ledger sheet's published rows.
 *
 * <p>A drill may use a named filter (filter) or an inline column filter
 * (filterColumn/filterOp/filterValue) for parameterized per-entity variants.
 * A join filter (joinSheet/joinOn/joinFilterColumn/joinFilterValue) restricts the
 * base rows to those whose join key matches a published row of another sheet that
 * carries the filter column, for example the customer code held only on the
 * sales-order sheet while the contribution sheet has none. monthOffset shifts the
 * resolved business month relative to the selected period (trailing-month drills).</p>
 */
public record LedgerDrillSpec(
        String key,
        String sheet,
        String title,
        String formula,
        String monthColumn,
        String filter,
        String filterColumn,
        String filterOp,
        String filterValue,
        String joinSheet,
        String joinOn,
        String joinFilterColumn,
        String joinFilterValue,
        boolean priorMonth,
        Integer monthOffset,
        List<String> columns) {
    public LedgerDrillSpec {
        columns = columns == null ? List.of() : List.copyOf(columns);
    }
}
