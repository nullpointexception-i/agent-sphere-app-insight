package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.report.entity.Report;
import com.buukle.agent.insight.module.report.service.MonthlySnapshot.Chapter;
import com.buukle.agent.insight.module.report.service.MonthlySnapshot.ChapterStatus;
import com.buukle.agent.insight.module.report.service.MonthlySnapshot.Comparison;
import com.buukle.agent.insight.module.report.service.MonthlySnapshot.ComparisonPoint;
import com.buukle.agent.insight.module.report.service.ReportService.ReportMetric;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end render of the generic monthly path against a frozen snapshot: shared
 * document shell, humanized display, KPI caps, gap blocks and evidence dedup.
 * No DB, no AS; the render only reads the snapshot and the report record.
 */
class MonthlyReportRenderTest {

    private final MonthlyReportService service = new MonthlyReportService(
            null, null, null, null, null, null, null, null, null, null,
            null, null, null, null, null, null, null, null);

    private static ReportMetric metric(String code, String unit, BigDecimal value, Comparison comparison) {
        return new ReportMetric(code, unit, value, 200L, "operations", "1.0.0", 38L, "2026-11", "2026-11-01",
                "ALL", null, "formula", "COMPUTED", null, null, null, null, comparison);
    }

    private static ComparisonPoint previous(String unit, BigDecimal value, BigDecimal delta,
                                            BigDecimal relative, BigDecimal points) {
        return new ComparisonPoint("2026-10", "COMPUTED", null, value, unit, 100L, 35L, "2026-10-v1",
                "2026-10-01", "1.0.0", "formula", "ALL", null, Map.of(),
                null, null, null, null, null, delta, relative, points, null);
    }

    private static Comparison comparison(String unit, BigDecimal value, BigDecimal delta,
                                         BigDecimal relative, BigDecimal points) {
        return new Comparison(previous(unit, value, delta, relative, points), null, null, null, null);
    }

    private MonthlySnapshot snapshot() {
        List<String> sections = List.of("REVENUE_AND_BUDGET", "ORDER_VALUE", "REFUNDS_AND_REPURCHASE",
                "PRODUCT_CONTRIBUTION", "SALES_REVIEW");
        List<ReportMetric> metrics = List.of(
                metric("SALES_REVENUE", "CNY", BigDecimal.valueOf(61407),
                        comparison("CNY", BigDecimal.valueOf(15573), BigDecimal.valueOf(45834),
                                new BigDecimal("2.9432"), null)),
                metric("SALES_REVENUE_ATTAINMENT", "RATIO", new BigDecimal("0.944723"), null),
                metric("AOV", "CNY/ORDER", BigDecimal.valueOf(6939),
                        comparison("CNY/ORDER", BigDecimal.valueOf(5865), BigDecimal.valueOf(1074),
                                new BigDecimal("0.1831"), null)),
                metric("REFUND_RATE", "RATIO", new BigDecimal("0.034775"),
                        comparison("RATIO", BigDecimal.ZERO, new BigDecimal("0.034775"), null,
                                new BigDecimal("3.48"))),
                metric("REPURCHASE_RATE", "RATIO", new BigDecimal("0.25"),
                        comparison("RATIO", BigDecimal.ZERO, new BigDecimal("0.25"), null,
                                new BigDecimal("25.00"))),
                metric("SKU_AVG_CONTRIBUTION", "CNY/SKU", BigDecimal.valueOf(1234), null));
        List<Chapter> chapters = List.of(
                new Chapter(ChapterStatus.VERIFIED, "本期营业收入[[SALES_REVENUE]]。", "需核实口径。", "建议跟踪。", null),
                Chapter.failed("AS_INVALID_BODY"),
                new Chapter(ChapterStatus.VERIFIED, "退款率与复购率已核验。", "需核实退款归属。", "建议复核。", null),
                Chapter.missing("MISSING_INPUT:SKU_AVG_CONTRIBUTION"),
                new Chapter(ChapterStatus.VERIFIED, "复盘分析。", "需核实范围。", "建议持续跟踪。", null));
        var template = new MonthlySnapshot.Template(null, null, null, Map.of(), Map.of());
        return new MonthlySnapshot(UUID.randomUUID(), "2026-11", "ALL", "SALES", "2026-11-v2", "subject",
                template, sections, metrics, 1L, chapters.getFirst(), List.of(), List.of(), List.of(), chapters);
    }

    private static Report report() {
        Report report = new Report();
        report.setId(113L);
        report.setPeriod("2026-11");
        report.setDatasetVersionId(38L);
        report.setCreatedByName("Pan");
        report.setCreatedAt(LocalDateTime.of(2026, 12, 20, 9, 0));
        return report;
    }

    @Test
    void rendersTheSharedDocumentShellWithCoverTocAndChineseTitles() {
        String html = service.render(report(), snapshot());
        assertTrue(html.contains("class=\"cover\""));
        assertTrue(html.contains("销售视角 &middot; 经营月报"));
        assertTrue(html.contains("class=\"toc\""));
        assertTrue(html.contains("收入与预算"));
        assertTrue(html.contains("销售复盘"));
        assertTrue(html.contains("href=\"#s5\""));
        assertTrue(html.contains("编制人 Pan"));
        assertTrue(html.contains("style-src 'sha256-"));
        assertFalse(html.contains("<script"));
        assertFalse(html.contains("unsafe-inline"));
        assertFalse(html.contains("<h2>REVENUE_AND_BUDGET</h2>"));
    }

    @Test
    void humanizesValuesAndColorsDeltasByGoodDirection() {
        String html = service.render(report(), snapshot());
        assertTrue(html.contains("61,407 元"));
        assertTrue(html.contains("94.47%"));
        assertFalse(html.contains("0.944723 RATIO"));
        assertTrue(html.contains("向好"));
        assertTrue(html.contains("转差"));
        assertTrue(html.contains("本期营业收入61,407 元。"));
    }

    @Test
    void capsSummaryChapterKpisAndNotesTheOverflow() {
        String html = service.render(report(), snapshot());
        assertTrue(html.contains("完整指标清单见依据摘要"));
        // Six review metrics, four cards: the fifth and sixth stay out of the KPI row.
        String review = html.substring(html.indexOf("id=\"s5\""));
        assertEquals(4, review.split("<div class=\"kpi\">", -1).length - 1);
    }

    @Test
    void failedAndMissingChaptersRenderGapBlocksButKeepFacts() {
        String html = service.render(report(), snapshot());
        assertTrue(html.contains("class=\"gap\""));
        assertTrue(html.contains("内容缺口"));
        assertTrue(html.contains("AS_INVALID_BODY"));
        assertTrue(html.contains("data-metric-comparison=\"AOV\""));
    }

    @Test
    void dedupsEvidenceAcrossChaptersWithCompactReferences() {
        String html = service.render(report(), snapshot());
        assertEquals(1, html.split("id=\"m-SALES_REVENUE\"", -1).length - 1);
        assertEquals(1, html.split("data-metric-comparison=\"SALES_REVENUE\"", -1).length - 1);
        String review = html.substring(html.indexOf("id=\"s5\""));
        assertTrue(review.contains("class=\"ref\""));
        assertTrue(review.contains("href=\"#m-SALES_REVENUE\""));
        assertTrue(review.contains("详见首次出现"));
        assertFalse(review.contains("data-metric-comparison=\"SALES_REVENUE\""));
    }

    @Test
    void reviewStateMarkerSurvivesTheNewShell() {
        String html = service.render(report(), snapshot());
        String reviewed = ReportHtmlExport.withReviewState(html, "REVIEWED");
        assertTrue(reviewed.contains("月报待发布"));
        String published = ReportHtmlExport.withReviewState(html, "PUBLISHED");
        assertTrue(published.contains("正式版"));
    }
}
