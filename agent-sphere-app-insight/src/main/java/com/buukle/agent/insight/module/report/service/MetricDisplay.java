package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.metric.dto.MetricResultStatus;
import com.buukle.agent.insight.module.report.service.MonthlySnapshot.Comparison;
import com.buukle.agent.insight.module.report.service.MonthlySnapshot.ComparisonPoint;
import com.buukle.agent.insight.module.report.service.ReportService.ReportMetric;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;

/**
 * Presentation-only humanization of frozen metric facts: registered Chinese names,
 * status/reason labels, unit-aware number formatting and the good direction of a
 * metric (指标好方向). Never changes a frozen value or its caliber.
 */
final class MetricDisplay {

    /** Business expectation for a metric's change; unknown codes stay neutral. */
    enum GoodDirection { UP, DOWN, NEUTRAL }

    record KpiDelta(String text, String cssClass) { }

    private static final String RATIO = "RATIO";
    private static final String DAY = "DAY";
    private static final String AOV = "AOV";
    private static final String COMPUTED = MetricResultStatus.COMPUTED.name();
    private static final String METRIC_PREFIX = "metric.";
    private static final String STATUS_PREFIX = "status.";
    private static final String REASON_PREFIX = "reason.";
    private static final String UNIT_PREFIX = "unit.";
    private static final String GOOD = "good";
    private static final String BAD = "bad";
    private static final String FLAT = "flat";
    private static final int PERCENT_SCALE = 2;
    private static final int DAY_SCALE = 1;
    private static final Map<String, GoodDirection> DIRECTIONS = Map.ofEntries(
            Map.entry(ReportPerspectiveCatalog.SALES_REVENUE, GoodDirection.UP),
            Map.entry(ReportPerspectiveCatalog.OPERATING_PROFIT, GoodDirection.UP),
            Map.entry(ReportPerspectiveCatalog.GROSS_MARGIN, GoodDirection.UP),
            Map.entry(ReportPerspectiveCatalog.REPURCHASE_RATE, GoodDirection.UP),
            Map.entry(ReportPerspectiveCatalog.SKU_AVG_CONTRIBUTION, GoodDirection.UP),
            Map.entry(ReportPerspectiveCatalog.PICKING_ACCURACY, GoodDirection.UP),
            Map.entry(ReportPerspectiveCatalog.SALES_REVENUE_ATTAINMENT, GoodDirection.UP),
            Map.entry(ReportPerspectiveCatalog.OPERATING_PROFIT_ATTAINMENT, GoodDirection.UP),
            Map.entry(AOV, GoodDirection.UP),
            Map.entry(ReportPerspectiveCatalog.REFUND_RATE, GoodDirection.DOWN),
            Map.entry(ReportPerspectiveCatalog.EXPENSE_RATE, GoodDirection.DOWN),
            Map.entry(ReportPerspectiveCatalog.DIRECT_COST, GoodDirection.DOWN),
            Map.entry(ReportPerspectiveCatalog.VARIABLE_COST, GoodDirection.DOWN),
            Map.entry(ReportPerspectiveCatalog.INVENTORY_TURNOVER_DAYS, GoodDirection.DOWN));

    private MetricDisplay() {
    }

    static String name(String code, ResourceBundle copy) {
        return label(METRIC_PREFIX + code, code, copy);
    }

    static String status(String status, ResourceBundle copy) {
        return status == null ? "" : label(STATUS_PREFIX + status, status, copy);
    }

    static String reason(String reason, ResourceBundle copy) {
        return reason == null ? "" : label(REASON_PREFIX + reason, reason, copy);
    }

    static GoodDirection direction(String code) {
        return DIRECTIONS.getOrDefault(code, GoodDirection.NEUTRAL);
    }

    static KpiDelta flat(String text) {
        return new KpiDelta(text, FLAT);
    }

    /** Unit-aware display value: ratios as percentages, money grouped, days scaled. */
    static String value(BigDecimal value, String unit, ResourceBundle copy) {
        if (value == null) return copy.getString("value.missing");
        if (RATIO.equals(unit)) return percent(value);
        DecimalFormat format = new DecimalFormat("#,##0.######", DecimalFormatSymbols.getInstance(Locale.ROOT));
        if (DAY.equals(unit)) {
            return value.setScale(DAY_SCALE, RoundingMode.HALF_UP).toPlainString() + " " + unitLabel(unit, copy);
        }
        String label = unitLabel(unit, copy);
        return format.format(value) + (label.isEmpty() ? "" : " " + label);
    }

    static String percent(BigDecimal fraction) {
        return fraction.movePointRight(PERCENT_SCALE).setScale(PERCENT_SCALE, RoundingMode.HALF_UP).toPlainString() + "%";
    }

    static String unitLabel(String unit, ResourceBundle copy) {
        if (unit == null || unit.isBlank()) return "";
        return label(UNIT_PREFIX + unit, unit, copy);
    }

    /**
     * KPI delta against the comparable previous period. Color is direction-aware and
     * always accompanied by an arrow and a good/bad word, never color alone.
     */
    static KpiDelta kpiDelta(ReportMetric metric, ResourceBundle copy) {
        Comparison comparison = metric.comparison();
        ComparisonPoint previous = comparison == null ? null : comparison.previous();
        if (previous == null || !COMPUTED.equals(previous.status()) || previous.value() == null
                || previous.reason() != null) {
            return new KpiDelta(copy.getString("kpi.noPrevious"), FLAT);
        }
        boolean ratio = RATIO.equals(metric.unit());
        BigDecimal change = ratio && previous.percentagePoints() != null ? previous.percentagePoints()
                : previous.relativeChange() != null ? previous.relativeChange() : previous.delta();
        if (change == null) return new KpiDelta(copy.getString("kpi.noPrevious"), FLAT);
        int sign = change.signum();
        String arrow = sign > 0 ? "▲" : sign < 0 ? "▼" : "―";
        String magnitude = ratio && previous.percentagePoints() != null
                ? change.abs().setScale(PERCENT_SCALE, RoundingMode.HALF_UP).toPlainString()
                        + " " + copy.getString("comparison.points")
                : previous.relativeChange() != null ? percent(change.abs())
                : value(change.abs(), metric.unit(), copy);
        GoodDirection direction = direction(metric.code());
        String css = sign == 0 || direction == GoodDirection.NEUTRAL ? FLAT
                : (sign > 0) == (direction == GoodDirection.UP) ? GOOD : BAD;
        String word = GOOD.equals(css) ? copy.getString("kpi.better")
                : BAD.equals(css) ? copy.getString("kpi.worse") : "";
        String text = copy.getString("kpi.vsPrevious") + " " + arrow + " " + magnitude
                + (word.isEmpty() ? "" : " · " + word);
        return new KpiDelta(text, css);
    }

    /** KPI cards never dedup: they summarize, while evidence blocks carry the basis. */
    static List<ReportDocument.Kpi> cards(List<ReportMetric> facts, ResourceBundle copy) {
        List<ReportDocument.Kpi> cards = new ArrayList<>();
        for (ReportMetric metric : facts) {
            KpiDelta delta = metric.value() == null ? flat(status(metric.status(), copy)) : kpiDelta(metric, copy);
            cards.add(new ReportDocument.Kpi(name(metric.code(), copy), value(metric.value(), metric.unit(), copy),
                    delta.text(), delta.cssClass()));
        }
        return cards;
    }

    private static String label(String key, String fallback, ResourceBundle copy) {
        return copy.containsKey(key) ? copy.getString(key) : fallback;
    }
}
