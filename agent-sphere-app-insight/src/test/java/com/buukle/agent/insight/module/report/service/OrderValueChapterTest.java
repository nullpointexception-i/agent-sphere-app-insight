package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.metric.dto.MetricResultStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The sent citation follows the runbook contract; comparisons stay server-side for rendering only. */
class OrderValueChapterTest {

    private static final String ANALYSIS =
            "[[netGmv]]分摊至[[paidOrders]]，核算出[[orderValue]]。同一支付订单的多条商品行不重复计单。";
    private static final String CHECK = "需核实退款是否已归入原支付订单所属业务月。";
    private static final String ADVICE = "建议复核支付订单的去重范围与退款归属。";

    private final ObjectMapper json = new ObjectMapper();
    private final OrderValueChapter chapter = new OrderValueChapter(json);

    private ReportService.ReportMetric metric(MonthlySnapshot.Comparison comparison) {
        return new ReportService.ReportMetric("AOV", "CNY/ORDER", new BigDecimal("6939"), 126L,
                "manufacturing", "1.0.0", 26L, "2026-11", "2026-11-01", "ALL", null,
                "ratio((sumPaid(gross_gmv) - sumPaid(refund_amount)), countDistinctPaid(order_no))",
                MetricResultStatus.COMPUTED.name(), null, null,
                new BigDecimal("69390"), BigDecimal.TEN, comparison);
    }

    private static MonthlySnapshot.Comparison comparison() {
        var previous = new MonthlySnapshot.ComparisonPoint("2026-10", "COMPUTED", null,
                new BigDecimal("5865.666667"), "CNY/ORDER", 152L, 33L, "2026-10-v4", "2026-10-01",
                "1.0.0", "ratio((sumPaid(gross_gmv) - sumPaid(refund_amount)), countDistinctPaid(order_no))",
                "ALL", null, Map.of("sales", 32L), null, null, null, null, null,
                new BigDecimal("1073.333333"), new BigDecimal("0.18298574"), null, null);
        return new MonthlySnapshot.Comparison(previous, null, null, null, null);
    }

    private ObjectNode body(JsonNode citation, String analysis, String verification, String recommendation) {
        var body = json.createObjectNode();
        body.set("citation", citation);
        body.put("analysis", analysis);
        body.put("verification", verification);
        body.put("recommendation", recommendation);
        return body;
    }

    @Test
    void sendsOnlyTheContractCitationFieldsEvenWhenAComparisonExists() {
        var input = chapter.input(metric(comparison()));
        var citation = json.valueToTree(input.citation());
        var fields = new java.util.ArrayList<String>();
        citation.fieldNames().forEachRemaining(fields::add);
        assertEquals(List.of("section", "metricCode", "resultId", "metricVersion", "datasetVersionId",
                "period", "asOf", "scope", "status", "numerator", "denominator", "value", "unit"), fields);
        citation.forEach(value -> assertTrue(value.isTextual(), "citation values stay strings"));
        assertEquals("ORDER_VALUE", citation.path("section").asText());
        assertEquals("AOV", citation.path("metricCode").asText());
        assertEquals("126", citation.path("resultId").asText());
        assertEquals("26", citation.path("datasetVersionId").asText());
        assertEquals("69390", citation.path("numerator").asText());
        assertEquals("10", citation.path("denominator").asText());
        assertEquals("6939", citation.path("value").asText());
        assertEquals("CNY/ORDER", citation.path("unit").asText());
    }

    @Test
    void verifiesAVerbatimCopyOfTheContractCitation() {
        var input = chapter.input(metric(comparison()));
        var content = body(json.valueToTree(input.citation()), ANALYSIS, CHECK, ADVICE).toString();
        assertEquals(MonthlySnapshot.ChapterStatus.VERIFIED, chapter.verify(input, content).status());
    }

    @Test
    void acceptsThePerspectiveAndOperandVocabularyThePromptIntroduces() {
        var input = chapter.input(metric(comparison()));
        // Recorded real-model prose from the round-2 acceptance diagnosis: the instructions ask for the
        // sales perspective and the two counted operands, so these words are grounded, not invented.
        var analysis = "本期客单价按企业口径核算，含税净额[[netGmv]]与去重支付订单数[[paidOrders]]两者相除得到客单价[[orderValue]]。"
                + "同一支付订单多条商品行只计一次，全额退款仍计一次支付。";
        var verification = "需核实含税净额与去重支付订单数的取数范围是否与销售板块口径一致，"
                + "并确认同一支付订单多条商品行只计一次、全额退款仍计一次支付的规则在数据加工中已正确执行。";
        var recommendation = "建议在销售板块月报中沿用该客单价口径进行展示，"
                + "并同步核对含税净额与去重支付订单数的明细来源，确保后续期间口径一致。";
        var content = body(json.valueToTree(input.citation()), analysis, verification, recommendation).toString();
        assertEquals(MonthlySnapshot.ChapterStatus.VERIFIED, chapter.verify(input, content).status());
    }

    @Test
    void acceptsLogicalConnectivesThatDeriveFromTheStatedFacts() {
        var input = chapter.input(metric(comparison()));
        var citation = json.valueToTree(input.citation());
        // Recorded real-model prose from the round-3 acceptance diagnosis (r3-diagnose-samples 3 and 4).
        // "因此" is an arithmetic connective deriving the AOV meaning from the already-stated operands;
        // it asserts no new number, comparison, trend, cause or attribution, so it must verify.
        var sample3Analysis = "本期订单价值按企业口径以含税净额除以去重支付订单数计算，含税净额为[[netGmv]]，"
                + "去重支付订单数为[[paidOrders]]，两者相除得到客单价[[orderValue]]。口径上，同一支付订单包含多条商品行时"
                + "只计一次支付订单，全额退款订单仍计一次支付，因此客单价反映的是每笔去重支付订单对应的含税净额水平。";
        var sample3Verification = "需核实含税净额与去重支付订单数的取数范围是否与销售板块口径一致，"
                + "并确认全额退款订单在去重支付订单数中已按规则计入、同一支付订单的多条商品行未重复计数。";
        var sample3Recommendation = "建议在销售板块经营分析中沿用该客单价口径，并结合含税净额与去重支付订单数的构成，"
                + "对订单价值变化进行拆解跟踪，同时保留取数口径说明以便复核。";
        var sample4Analysis = "本期订单价值按企业口径计算，客单价为含税净额除以去重支付订单数。其中，含税净额为[[netGmv]]，"
                + "去重支付订单数为[[paidOrders]]，两者相除得到客单价[[orderValue]]。口径上，同一支付订单包含多条商品行时"
                + "只计一次支付订单，全额退款的支付订单仍计一次支付，因此客单价反映的是每笔去重支付订单对应的含税净额水平。";
        var sample4Verification = "需核实本期含税净额与去重支付订单数的取数范围是否与销售板块口径一致，"
                + "并确认全额退款订单在去重支付订单数中的计入方式是否符合既定规则。";
        var sample4Recommendation = "建议在销售板块月报中沿用该客单价口径进行展示，"
                + "并同步留存含税净额与去重支付订单数的取数说明，便于后续复核与口径追溯。";
        var sample3 = body(citation, sample3Analysis, sample3Verification, sample3Recommendation).toString();
        var sample4 = body(citation, sample4Analysis, sample4Verification, sample4Recommendation).toString();
        assertEquals(MonthlySnapshot.ChapterStatus.VERIFIED, chapter.verify(input, sample3).status());
        assertEquals(MonthlySnapshot.ChapterStatus.VERIFIED, chapter.verify(input, sample4).status());
    }

    @Test
    void aConnectiveStillCannotSmuggleAnInventedFact() {
        var input = chapter.input(metric(comparison()));
        var citation = json.valueToTree(input.citation());
        // The connective allowance is for the connective only: any invented number, comparison, trend,
        // cause or attribution in the same prose stays rejected.
        var analyses = new String[]{
                ANALYSIS + "因此客单价环比上升。",
                ANALYSIS + "因此客单价高于上月。",
                ANALYSIS + "因此客单价约七千元。",
                ANALYSIS + "因此促销活动导致客单价下降。",
        };
        for (var analysis : analyses) {
            var content = body(citation, analysis, CHECK, ADVICE).toString();
            var failure = assertThrows(ChapterFailure.class, () -> chapter.verify(input, content));
            assertEquals(ChapterFailure.Reason.AS_INVALID_BODY.name(), failure.getMessage());
        }
        // A negated comparison still names a comparison the model must not introduce (r3 sample 1),
        // and a trend word in the recommendation stays rejected (r3 sample 2).
        var negatedComparison = body(citation, ANALYSIS + "该口径不涉及其他指标或对比。", CHECK, ADVICE).toString();
        assertEquals(ChapterFailure.Reason.AS_INVALID_BODY.name(),
                assertThrows(ChapterFailure.class, () -> chapter.verify(input, negatedComparison)).getMessage());
        var trendAdvice = body(citation, ANALYSIS, CHECK,
                "建议结合含税净额与去重支付订单数的变动分别观察客单价变化来源，以便跨期比较。").toString();
        assertEquals(ChapterFailure.Reason.AS_INVALID_BODY.name(),
                assertThrows(ChapterFailure.class, () -> chapter.verify(input, trendAdvice)).getMessage());
    }

    @Test
    void stillRejectsInventedNumbersComparisonsCausesAndAttribution() {
        var input = chapter.input(metric(comparison()));
        var citation = json.valueToTree(input.citation());
        var analyses = new String[]{
                ANALYSIS + "客单价约七千元。",
                ANALYSIS + "两个渠道的订单不同。",
                ANALYSIS + "客单价环比上升。",
                ANALYSIS + "促销活动导致客单价下降。",
                ANALYSIS + "两者相比去年更高。",
        };
        for (var analysis : analyses) {
            var content = body(citation, analysis, CHECK, ADVICE).toString();
            var failure = assertThrows(ChapterFailure.class, () -> chapter.verify(input, content));
            assertEquals(ChapterFailure.Reason.AS_INVALID_BODY.name(), failure.getMessage());
        }
        var attribution = body(citation, ANALYSIS, "需核实销售板块业绩提升的原因。", ADVICE).toString();
        var failure = assertThrows(ChapterFailure.class, () -> chapter.verify(input, attribution));
        assertEquals(ChapterFailure.Reason.AS_INVALID_BODY.name(), failure.getMessage());
    }

    @Test
    void rendersTheSharedDocumentWithResolvedMarkersAndKpis() {
        var template = new MonthlySnapshot.Template(null, null, null, Map.of(), Map.of());
        var verified = new MonthlySnapshot.Chapter(MonthlySnapshot.ChapterStatus.VERIFIED, ANALYSIS, CHECK, ADVICE, null);
        var snapshot = new MonthlySnapshot(java.util.UUID.randomUUID(), "2026-11", "ALL", "SALES", "v1",
                "subject", template, List.of("ORDER_VALUE"), List.of(metric(comparison())), 1L,
                verified, List.of());
        var report = new com.buukle.agent.insight.module.report.entity.Report();
        report.setDatasetVersionId(26L);
        report.setCreatedByName("Pan");
        report.setCreatedAt(java.time.LocalDateTime.of(2026, 12, 20, 9, 0));
        String html = chapter.html(snapshot, report);
        assertTrue(html.contains("class=\"cover\""));
        assertTrue(html.contains("class=\"kpis\""));
        assertTrue(html.contains("class=\"view\""));
        assertTrue(html.contains("6,939 元/单"));
        assertTrue(html.contains("data-metric-comparison=\"AOV\""));
        assertTrue(html.contains("style-src 'sha256-"));
        assertTrue(!html.contains("unsafe-inline"));
    }

    @Test
    void rejectsACitationThatAddsTheComparisonBackOrChangesAValue() {
        var input = chapter.input(metric(comparison()));
        var added = json.valueToTree(input.citation());
        ((ObjectNode) added).set("comparison", json.createObjectNode().put("previous", "invented"));
        var changed = json.valueToTree(input.citation());
        ((ObjectNode) changed).put("value", "7000");
        for (var citation : new JsonNode[]{added, changed}) {
            var content = body(citation, ANALYSIS, CHECK, ADVICE).toString();
            var failure = assertThrows(ChapterFailure.class, () -> chapter.verify(input, content));
            assertEquals(ChapterFailure.Reason.AS_INVALID_CITATION.name(), failure.getMessage());
        }
    }
}
