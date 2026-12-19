package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.metric.dto.MetricResultStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Cost and expense citations follow the same string-only contract; comparisons render server-side. */
class CostExpenseChapterTest {

    private final ObjectMapper json = new ObjectMapper();
    private final CostExpenseChapter chapter = new CostExpenseChapter(json);

    private ReportService.ReportMetric metric(MonthlySnapshot.Comparison comparison) {
        return new ReportService.ReportMetric("DIRECT_COST", "CNY", BigDecimal.valueOf(47552), 81L,
                "manufacturing", "1.0.0", 31L, "2026-11", "2026-11-30", "ALL", null,
                "sum(cost)", MetricResultStatus.COMPUTED.name(), null, null,
                BigDecimal.valueOf(47552), BigDecimal.ONE, comparison);
    }

    private static MonthlySnapshot.Comparison comparison() {
        var previous = new MonthlySnapshot.ComparisonPoint("2026-10", "COMPUTED", null,
                BigDecimal.valueOf(45000), "CNY", 70L, 24L, "2026-10-v4", "2026-10-01",
                "1.0.0", "sum(cost)", "ALL", null, java.util.Map.of("cost", 9L),
                null, null, null, null, null, BigDecimal.valueOf(2552), BigDecimal.valueOf(0.0567), null, null);
        return new MonthlySnapshot.Comparison(previous, null, null, null, null);
    }

    private String content(com.fasterxml.jackson.databind.JsonNode citation) {
        var body = json.createObjectNode();
        body.set("citation", citation);
        body.put("analysis", "产品成本归集材料、人工及制造费用。");
        body.put("verification", "需核实费用科目归属。");
        body.put("recommendation", "建议核对成本与费用明细。");
        return body.toString();
    }

    @Test
    void sendsOnlyTheContractCitationFieldsEvenWhenAComparisonExists() {
        var input = chapter.input(List.of(metric(comparison())));
        var citations = json.valueToTree(input.citation());
        assertTrue(citations.isArray() && citations.size() == 1);
        var fields = new java.util.ArrayList<String>();
        citations.get(0).fieldNames().forEachRemaining(fields::add);
        assertEquals(List.of("section", "metricCode", "resultId", "metricVersion", "datasetVersionId",
                "period", "asOf", "scope", "status", "value", "unit"), fields);
        citations.get(0).forEach(value -> assertTrue(value.isTextual(), "citation values stay strings"));
        assertEquals("COST_RANKING", citations.get(0).path("section").asText());
        assertEquals("47552", citations.get(0).path("value").asText());
    }

    @Test
    void verifiesAVerbatimCopyOfTheContractCitation() {
        var input = chapter.input(List.of(metric(comparison())));
        var result = chapter.verify(input, content(json.valueToTree(input.citation())));
        assertEquals(MonthlySnapshot.ChapterStatus.VERIFIED, result.status());
    }

    @Test
    void rejectsACitationThatAddsTheComparisonBack() {
        var input = chapter.input(List.of(metric(comparison())));
        var citations = json.valueToTree(input.citation());
        ((ObjectNode) citations.get(0)).set("comparison", json.createObjectNode().put("previous", "invented"));
        var failure = assertThrows(ChapterFailure.class, () -> chapter.verify(input, content(citations)));
        assertEquals(ChapterFailure.Reason.AS_INVALID_CITATION.name(), failure.getMessage());
    }

    private MonthlySnapshot snapshot(MonthlySnapshot.Chapter chapterState) {
        var template = new MonthlySnapshot.Template(null, null, null, java.util.Map.of(), java.util.Map.of());
        return new MonthlySnapshot(java.util.UUID.randomUUID(), "2026-11", "ALL", "MANUFACTURING", "v1",
                "subject", template, List.of("COST_RANKING"), List.of(metric(comparison())), 1L,
                chapterState, List.of(), List.of(), List.of());
    }

    private static com.buukle.agent.insight.module.report.entity.Report report() {
        var report = new com.buukle.agent.insight.module.report.entity.Report();
        report.setDatasetVersionId(31L);
        report.setCreatedByName("Pan");
        report.setCreatedAt(java.time.LocalDateTime.of(2026, 12, 20, 9, 0));
        return report;
    }

    @Test
    void rendersTheSharedDocumentWithKpisAndHumanizedEvidence() {
        var verified = new MonthlySnapshot.Chapter(MonthlySnapshot.ChapterStatus.VERIFIED,
                "产品成本归集材料、人工及制造费用。", "需核实费用科目归属。", "建议核对成本与费用明细。", null);
        String html = chapter.html(snapshot(verified), report());
        assertTrue(html.contains("class=\"cover\""));
        assertTrue(html.contains("class=\"kpis\""));
        assertTrue(html.contains("class=\"view\""));
        assertTrue(html.contains("直接成本"));
        assertTrue(html.contains("47,552 元"));
        assertTrue(html.contains("data-metric-comparison=\"DIRECT_COST\""));
        assertTrue(html.contains("style-src 'sha256-"));
        assertTrue(!html.contains("unsafe-inline"));
    }

    @Test
    void failedChaptersRenderAGapBlockButKeepTheFrozenFacts() {
        var failed = MonthlySnapshot.Chapter.failed("AS_INVALID_BODY");
        String html = chapter.html(snapshot(failed), report());
        assertTrue(html.contains("class=\"gap\""));
        assertTrue(html.contains("内容缺口"));
        assertTrue(html.contains("AS_INVALID_BODY"));
        assertTrue(html.contains("data-metric-comparison=\"DIRECT_COST\""));
    }
}
