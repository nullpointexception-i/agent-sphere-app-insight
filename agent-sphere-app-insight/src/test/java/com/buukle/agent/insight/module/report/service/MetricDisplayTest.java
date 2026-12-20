package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.report.service.ReportService.ReportMetric;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Presentation-only humanization; frozen values and calibers never change. */
class MetricDisplayTest {

    private static final ResourceBundle COPY = ResourceBundle.getBundle("monthly", Locale.SIMPLIFIED_CHINESE);

    private static ReportMetric metric(String code, String unit, BigDecimal value,
                                       MonthlySnapshot.Comparison comparison) {
        return new ReportMetric(code, unit, value, 1L, "operations", "1.0.0", 38L, "2026-11", "2026-11-01",
                "ALL", null, "formula", "COMPUTED", null, null, null, null, comparison);
    }

    private static MonthlySnapshot.ComparisonPoint previous(BigDecimal value, String unit, BigDecimal delta,
                                                            BigDecimal relative, BigDecimal points) {
        return new MonthlySnapshot.ComparisonPoint("2026-10", "COMPUTED", null, value, unit, 2L, 35L,
                "2026-10-v1", "2026-10-01", "1.0.0", "formula", "ALL", null, Map.of(),
                null, null, null, null, null, delta, relative, points, null);
    }

    @Test
    void formatsRatiosAsPercentagesAndMoneyWithGrouping() {
        assertEquals("94.47%", MetricDisplay.value(new BigDecimal("0.944723"), "RATIO", COPY));
        assertEquals("61,407 元", MetricDisplay.value(BigDecimal.valueOf(61407), "CNY", COPY));
        assertEquals("6,939 元/单", MetricDisplay.value(BigDecimal.valueOf(6939), "CNY/ORDER", COPY));
        assertEquals("12.3 天", MetricDisplay.value(new BigDecimal("12.34"), "DAY", COPY));
        assertEquals("—", MetricDisplay.value(null, "CNY", COPY));
    }

    @Test
    void usesRegisteredNamesAndStatusLabels() {
        assertEquals("营业收入", MetricDisplay.name("SALES_REVENUE", COPY));
        assertEquals("已计算", MetricDisplay.status("COMPUTED", COPY));
        assertEquals("缺少预算目标", MetricDisplay.reason("BUDGET_MISSING", COPY));
        assertEquals("UNKNOWN_CODE", MetricDisplay.name("UNKNOWN_CODE", COPY));
    }

    @Test
    void knowsTheGoodDirectionOfEachMetric() {
        assertEquals(MetricDisplay.GoodDirection.UP, MetricDisplay.direction("SALES_REVENUE"));
        assertEquals(MetricDisplay.GoodDirection.DOWN, MetricDisplay.direction("REFUND_RATE"));
        assertEquals(MetricDisplay.GoodDirection.DOWN, MetricDisplay.direction("INVENTORY_TURNOVER_DAYS"));
        assertEquals(MetricDisplay.GoodDirection.NEUTRAL, MetricDisplay.direction("UNKNOWN_CODE"));
    }

    @Test
    void colorsDeltasByGoodDirectionWithArrowAndWord() {
        var revenue = metric("SALES_REVENUE", "CNY", BigDecimal.valueOf(61407),
                new MonthlySnapshot.Comparison(previous(BigDecimal.valueOf(15573), "CNY",
                        BigDecimal.valueOf(45834), new BigDecimal("2.9432"), null), null, null, null, null));
        var revenueDelta = MetricDisplay.kpiDelta(revenue, COPY);
        assertEquals("good", revenueDelta.cssClass());
        assertTrue(revenueDelta.text().contains("▲"));
        assertTrue(revenueDelta.text().contains("向好"));

        var refund = metric("REFUND_RATE", "RATIO", new BigDecimal("0.034775"),
                new MonthlySnapshot.Comparison(previous(BigDecimal.ZERO, "RATIO",
                        new BigDecimal("0.034775"), null, new BigDecimal("3.48")), null, null, null, null));
        var refundDelta = MetricDisplay.kpiDelta(refund, COPY);
        assertEquals("bad", refundDelta.cssClass());
        assertTrue(refundDelta.text().contains("▲"));
        assertTrue(refundDelta.text().contains("转差"));
        assertTrue(refundDelta.text().contains("3.48"));
    }

    @Test
    void missingOrUncomputablePreviousStaysFlat() {
        var noComparison = metric("SALES_REVENUE", "CNY", BigDecimal.valueOf(61407), null);
        assertEquals("flat", MetricDisplay.kpiDelta(noComparison, COPY).cssClass());
        var missingPrevious = metric("SALES_REVENUE", "CNY", BigDecimal.valueOf(61407),
                new MonthlySnapshot.Comparison(new MonthlySnapshot.ComparisonPoint("2026-10", "MISSING_INPUT",
                        "BUDGET_MISSING", null, "CNY", 2L, 35L, "2026-10-v1", "2026-10-01", "1.0.0",
                        "formula", "ALL", null, Map.of(), null, null, null, null, null,
                        null, null, null, null), null, null, null, null));
        var delta = MetricDisplay.kpiDelta(missingPrevious, COPY);
        assertEquals("flat", delta.cssClass());
        assertEquals(COPY.getString("kpi.noPrevious"), delta.text());
    }
}
