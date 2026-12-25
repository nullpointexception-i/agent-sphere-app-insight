package com.buukle.agent.insight.module.report.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Frozen presentation facts of one report chapter. Every number carries its unit and
 * computation basis; missing inputs stay null with a status, never zero-filled.
 */
record ChapterFacts(
        List<Kpi> kpis,
        List<RibbonItem> ribbon,
        List<Series> series,
        List<Table> tables,
        List<Issue> issues,
        List<Forecast> forecasts,
        List<CashWeek> cashWeeks,
        List<String> sources,
        List<PageBlock> pages) {

    /** Scales for presentation normalization of landed numeric tails. */
    private static final int TAIL_SCALE_LIMIT = 6;
    private static final int DISPLAY_SCALE = 2;

    /** Single-page chapters (the six standard layouts) carry no page blocks. */
    ChapterFacts(List<Kpi> kpis, List<RibbonItem> ribbon, List<Series> series, List<Table> tables,
                 List<Issue> issues, List<Forecast> forecasts, List<CashWeek> cashWeeks,
                 List<String> sources) {
        this(kpis, ribbon, series, tables, issues, forecasts, cashWeeks, sources, List.of());
    }

    ChapterFacts {
        kpis = immutable(kpis);
        ribbon = immutable(ribbon);
        series = immutable(series);
        tables = immutable(tables);
        issues = immutable(issues);
        forecasts = immutable(forecasts);
        cashWeeks = immutable(cashWeeks);
        sources = immutable(sources);
        pages = immutable(pages);
    }

    /** One stacked page of a specialty chapter: its own conclusion and presentation facts. */
    record PageBlock(String pageKey, String title, String conclusion, ChapterFacts facts) {
    }

    private static <T> List<T> immutable(List<T> value) {
        return value == null ? List.of() : List.copyOf(value);
    }

    /** One headline statistic card; delta is month-over-month in the same unit. */
    record Kpi(String code, String label, BigDecimal value, String unit, BigDecimal delta,
               String deltaUnit, String status, String reason, String formulaSnapshot) {
    }

    /** Ribbon band item keys are presentation labels resolved by the UI locale. */
    record RibbonItem(String key, BigDecimal value, String unit) {
    }

    record NamedSeries(String name, List<BigDecimal> values) {
        NamedSeries {
            values = values == null ? List.of()
                    : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(values));
        }
    }

    /** One chart; drillSheet names the landed table behind click-through drills. */
    record Series(String title, String unit, List<String> labels, List<NamedSeries> series,
                  String drillSheet, String chartType) {
        Series {
            labels = labels == null ? List.of() : List.copyOf(labels);
            series = series == null ? List.of() : List.copyOf(series);
            chartType = chartType == null || chartType.isBlank() ? "bar" : chartType;
        }

        Series(String title, String unit, List<String> labels, List<NamedSeries> series,
               String drillSheet) {
            this(title, unit, labels, series, drillSheet, "bar");
        }
    }

    record Table(String title, List<String> columns, List<List<String>> rows, String note) {
        Table {
            columns = columns == null ? List.of() : List.copyOf(columns);
            rows = rows == null ? List.of() : rows.stream().map(Table::displayRow).toList();
        }

        private static List<String> displayRow(List<String> cells) {
            return cells == null ? List.of() : cells.stream().map(Table::displayCell).toList();
        }

        /**
         * Landing can carry binary floating-point tails (e.g. 99507.73999999999).
         * Presentation trims tails beyond six decimals to two; deliberate precision
         * (rates, unit prices) and non-numeric cells pass through untouched.
         */
        private static String displayCell(String cell) {
            if (cell == null || cell.isBlank()) return cell;
            try {
                BigDecimal value = new BigDecimal(cell.trim());
                if (value.scale() <= TAIL_SCALE_LIMIT) return cell;
                return value.setScale(DISPLAY_SCALE, RoundingMode.HALF_UP)
                        .stripTrailingZeros().toPlainString();
            } catch (NumberFormatException e) {
                return cell;
            }
        }
    }

    /** One registered-rule hit with evidence and responsible departments. */
    record Issue(String ruleCode, String name, String objectKey, BigDecimal observed,
                 BigDecimal baseline, BigDecimal amount, String unit, List<String> owners,
                 String overlapGroup, String explanation, String suggestion) {
        Issue {
            owners = owners == null ? List.of() : List.copyOf(owners);
        }
    }

    /** Next-period forecast frozen from the model verification tables. */
    record Forecast(String code, String label, String unit, BigDecimal current, BigDecimal forecast,
                    BigDecimal lower, BigDecimal upper, String method, String targetPeriod,
                    String reliability) {
    }

    /** One week of the 13-week local cash projection. */
    record CashWeek(int week, BigDecimal inflow, BigDecimal outflow, BigDecimal balance) {
    }
}
