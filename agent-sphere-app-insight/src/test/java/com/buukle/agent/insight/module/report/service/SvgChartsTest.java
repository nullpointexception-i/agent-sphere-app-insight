package com.buukle.agent.insight.module.report.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Static chart geometry: zero baseline, negatives, direct labels, no scripts. */
class SvgChartsTest {

    private static final ResourceBundle COPY = ResourceBundle.getBundle("monthly", Locale.SIMPLIFIED_CHINESE);

    @Test
    void monthBarsSupportNegativeValuesOnAZeroBaseline() {
        StringBuilder html = new StringBuilder();
        SvgCharts.monthBars(html, "经营利润 · 同口径月份对比", List.of(
                new SvgCharts.Bar("2026-10", BigDecimal.valueOf(-100)),
                new SvgCharts.Bar("2026-11", BigDecimal.valueOf(200))), "CNY", COPY);
        String svg = html.toString();
        assertTrue(svg.contains("viewBox=\"0 0 640 280\""));
        assertEquals(2, svg.split("class=\"bar\"", -1).length - 1);
        assertTrue(svg.contains("-100 元"));
        assertTrue(svg.contains("200 元"));
        assertTrue(svg.contains("class=\"axis\""));
        assertFalse(svg.contains("<script"));
    }

    @Test
    void monthBarsSurviveAnAllZeroSpan() {
        StringBuilder html = new StringBuilder();
        SvgCharts.monthBars(html, "退款率", List.of(
                new SvgCharts.Bar("2026-10", BigDecimal.ZERO),
                new SvgCharts.Bar("2026-11", BigDecimal.ZERO)), "RATIO", COPY);
        assertTrue(html.toString().contains("class=\"bar\""));
        assertTrue(html.toString().contains("0.00%"));
    }

    @Test
    void rankingBarsTruncateLongLabelsAndKeepFullTitle() {
        StringBuilder html = new StringBuilder();
        String longName = "一个非常非常非常长的商品名称超过限制";
        SvgCharts.rankingBars(html, "商品排名", List.of(
                new SvgCharts.Bar(longName, BigDecimal.valueOf(500)),
                new SvgCharts.Bar("短名", BigDecimal.valueOf(300))), "CNY", COPY);
        String svg = html.toString();
        assertTrue(svg.contains("&hellip;"));
        assertTrue(svg.contains("<title>" + longName + " · 500 元</title>"));
        assertTrue(svg.contains("500 元"));
        assertTrue(svg.contains("viewBox=\"0 0 640 "));
    }

    @Test
    void emptySeriesRenderNothing() {
        StringBuilder html = new StringBuilder();
        SvgCharts.monthBars(html, "empty", List.of(), "CNY", COPY);
        SvgCharts.rankingBars(html, "empty", List.of(), "CNY", COPY);
        assertEquals(0, html.length());
    }
}
