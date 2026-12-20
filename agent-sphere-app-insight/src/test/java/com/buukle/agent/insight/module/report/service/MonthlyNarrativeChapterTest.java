package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.metric.dto.MetricResultStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MonthlyNarrativeChapterTest {

    private final ObjectMapper json = new ObjectMapper();
    private final MonthlyNarrativeChapter chapter = new MonthlyNarrativeChapter(json, registry());

    private static com.buukle.agent.insight.pack.PackRegistry registry() {
        var registry = new com.buukle.agent.insight.pack.PackRegistry(
                new org.springframework.core.io.DefaultResourceLoader());
        registry.reload();
        return registry;
    }

    @Test
    void verifiesOnlyThePinnedMetricMarkersAndCitationArray() throws Exception {
        var metric = new ReportService.ReportMetric("SALES_REVENUE", "CNY", BigDecimal.valueOf(61407),
                72L, "manufacturing", "v1", 31L, "2026-11", "2026-11-30", "ALL", null,
                "round(sumPaid(gross_gmv), 0)", MetricResultStatus.COMPUTED.name(), null, null,
                BigDecimal.valueOf(61407), BigDecimal.ONE);
        var input = chapter.input("REVENUE_AND_BUDGET", List.of(metric));
        var body = json.createObjectNode();
        body.set("citations", json.valueToTree(input.citations()));
        body.put("analysis", "本期营业收入为[[SALES_REVENUE]]，口径已核验。");
        body.put("verification", "需核实来源表是否按本期发布版本归集。");
        body.put("recommendation", "建议按已确认口径复核本期数据。");

        assertTrue(chapter.verify(input, body.toString()).analysis().contains("[[SALES_REVENUE]]"));
    }

    private static MonthlySnapshot.Comparison comparison() {
        var previous = new MonthlySnapshot.ComparisonPoint("2026-10", "COMPUTED", null,
                BigDecimal.valueOf(58000), "CNY", 150L, 30L, "2026-10-v4", "2026-10-01",
                "v1", "round(sumPaid(gross_gmv), 0)", "ALL", null, java.util.Map.of("sales", 32L),
                null, null, null, null, null, BigDecimal.valueOf(3407), BigDecimal.valueOf(0.0587), null, null);
        return new MonthlySnapshot.Comparison(previous, null, null, null, null);
    }

    @Test
    void citationsCarryOnlyTheContractFieldsWithoutComparison() {
        var metric = new ReportService.ReportMetric("SALES_REVENUE", "CNY", BigDecimal.valueOf(61407),
                72L, "manufacturing", "v1", 31L, "2026-11", "2026-11-30", "ALL", null,
                "round(sumPaid(gross_gmv), 0)", MetricResultStatus.COMPUTED.name(), null, null,
                BigDecimal.valueOf(61407), BigDecimal.ONE, comparison());
        var input = chapter.input("REVENUE_AND_BUDGET", List.of(metric));
        var citations = json.valueToTree(input.citations());
        assertTrue(citations.isArray() && citations.size() == 1);
        var fields = new java.util.ArrayList<String>();
        citations.get(0).fieldNames().forEachRemaining(fields::add);
        assertTrue(fields.stream().noneMatch("comparison"::equals),
                "comparison stays server-side; the model copies only the contract fields");
        assertTrue(fields.containsAll(List.of("metricCode", "resultId", "metricVersion", "datasetVersionId",
                "period", "asOf", "scope", "status", "reason", "value", "unit")));
        assertTrue(citations.get(0).path("value").isTextual());
    }

    @Test
    void rejectsCitationsThatAddTheComparisonBack() {
        var metric = new ReportService.ReportMetric("SALES_REVENUE", "CNY", BigDecimal.valueOf(61407),
                72L, "manufacturing", "v1", 31L, "2026-11", "2026-11-30", "ALL", null,
                "round(sumPaid(gross_gmv), 0)", MetricResultStatus.COMPUTED.name(), null, null,
                BigDecimal.valueOf(61407), BigDecimal.ONE, comparison());
        var input = chapter.input("REVENUE_AND_BUDGET", List.of(metric));
        var citations = json.valueToTree(input.citations());
        ((com.fasterxml.jackson.databind.node.ObjectNode) citations.get(0))
                .set("comparison", json.createObjectNode().put("previous", "invented"));
        var body = json.createObjectNode();
        body.set("citations", citations);
        body.put("analysis", "本期营业收入为[[SALES_REVENUE]]，口径已核验。");
        body.put("verification", "需核实来源表是否按本期发布版本归集。");
        body.put("recommendation", "建议按已确认口径复核本期数据。");
        var failure = assertThrows(ChapterFailure.class, () -> chapter.verify(input, body.toString()));
        assertTrue(failure.getMessage().equals(ChapterFailure.Reason.AS_INVALID_CITATION.name()));
    }

    @Test
    void acceptsTheTwoCountedOperandsVocabulary() {
        var revenue = new ReportService.ReportMetric("SALES_REVENUE", "CNY", BigDecimal.valueOf(61407),
                72L, "manufacturing", "v1", 31L, "2026-11", "2026-11-30", "ALL", null,
                "round(sumPaid(gross_gmv), 0)", MetricResultStatus.COMPUTED.name(), null, null,
                BigDecimal.valueOf(61407), BigDecimal.ONE);
        var cost = new ReportService.ReportMetric("DIRECT_COST", "CNY", BigDecimal.valueOf(47552),
                73L, "manufacturing", "v1", 31L, "2026-11", "2026-11-30", "ALL", null,
                "sum(cost)", MetricResultStatus.COMPUTED.name(), null, null,
                BigDecimal.valueOf(47552), BigDecimal.ONE);
        var input = chapter.input("COST_AND_MARGIN", List.of(revenue, cost));
        var body = json.createObjectNode();
        body.set("citations", json.valueToTree(input.citations()));
        body.put("analysis", "本期营业收入[[SALES_REVENUE]]与直接成本[[DIRECT_COST]]两者均按企业口径核算。");
        body.put("verification", "需核实本期指标来源与口径。");
        body.put("recommendation", "建议复核本期指标事实。");
        assertEquals(MonthlySnapshot.ChapterStatus.VERIFIED, chapter.verify(input, body.toString()).status());
    }

    @Test
    void acceptsALogicalConnectiveThatDerivesFromTheStatedMetrics() {
        var metric = new ReportService.ReportMetric("SALES_REVENUE", "CNY", BigDecimal.valueOf(61407),
                72L, "manufacturing", "v1", 31L, "2026-11", "2026-11-30", "ALL", null,
                "round(sumPaid(gross_gmv), 0)", MetricResultStatus.COMPUTED.name(), null, null,
                BigDecimal.valueOf(61407), BigDecimal.ONE);
        var input = chapter.input("REVENUE_AND_BUDGET", List.of(metric));
        var body = json.createObjectNode();
        body.set("citations", json.valueToTree(input.citations()));
        // "因此" derives a conclusion from the already-cited fact; it asserts no new number or comparison.
        body.put("analysis", "本期营业收入为[[SALES_REVENUE]]，口径已核验，因此该收入事实可用于本期经营分析。");
        body.put("verification", "需核实本期营业收入来源与口径。");
        body.put("recommendation", "建议复核本期收入事实。");
        assertEquals(MonthlySnapshot.ChapterStatus.VERIFIED, chapter.verify(input, body.toString()).status());

        // The connective cannot smuggle an invented trend or comparison.
        var invented = json.createObjectNode();
        invented.set("citations", json.valueToTree(input.citations()));
        invented.put("analysis", "本期营业收入为[[SALES_REVENUE]]，因此环比上升。");
        invented.put("verification", "需核实本期营业收入来源与口径。");
        invented.put("recommendation", "建议复核本期收入事实。");
        var failure = assertThrows(ChapterFailure.class, () -> chapter.verify(input, invented.toString()));
        assertEquals(ChapterFailure.Reason.AS_INVALID_BODY.name(), failure.getMessage());
    }

    @Test
    void stillRejectsInventedCountsAndComparisons() {
        var metric = new ReportService.ReportMetric("SALES_REVENUE", "CNY", BigDecimal.valueOf(61407),
                72L, "manufacturing", "v1", 31L, "2026-11", "2026-11-30", "ALL", null,
                "round(sumPaid(gross_gmv), 0)", MetricResultStatus.COMPUTED.name(), null, null,
                BigDecimal.valueOf(61407), BigDecimal.ONE);
        var input = chapter.input("REVENUE_AND_BUDGET", List.of(metric));
        for (var analysis : new String[]{
                "本期营业收入[[SALES_REVENUE]]按两笔订单核算。",
                "本期营业收入[[SALES_REVENUE]]环比上升。",
                "本期营业收入[[SALES_REVENUE]]来自促销活动。"}) {
            var body = json.createObjectNode();
            body.set("citations", json.valueToTree(input.citations()));
            body.put("analysis", analysis);
            body.put("verification", "需核实本期指标来源与口径。");
            body.put("recommendation", "建议复核本期指标事实。");
            var failure = assertThrows(ChapterFailure.class, () -> chapter.verify(input, body.toString()));
            assertTrue(failure.getMessage().equals(ChapterFailure.Reason.AS_INVALID_BODY.name()));
        }
    }

    private static ReportService.ReportMetric metric(String code, String unit, BigDecimal value) {
        return new ReportService.ReportMetric(code, unit, value, 1L, "manufacturing", "1.0.0", 26L,
                "2026-11", "2026-11-01", "ALL", null, "formula", MetricResultStatus.COMPUTED.name(),
                null, null, value, BigDecimal.ONE);
    }

    private com.fasterxml.jackson.databind.node.ObjectNode body(MonthlyNarrativeChapter.Input input,
            String analysis, String verification, String recommendation) {
        var body = json.createObjectNode();
        body.set("citations", json.valueToTree(input.citations()));
        body.put("analysis", analysis);
        body.put("verification", verification);
        body.put("recommendation", recommendation);
        return body;
    }

    // Round-4 F13: the real model names the registered ratio metrics (毛利率/费用率) whose Han
    // characters trip the UNGROUNDED ban even though citation and markers are verbatim-correct.
    @Test
    void acceptsRegisteredRatioMetricNamesInTheOperationsOverviewChapter() {
        var input = chapter.input("OPERATIONS_OVERVIEW", List.of(
                metric("SALES_REVENUE", "CNY", BigDecimal.valueOf(61407)),
                metric("OPERATING_PROFIT", "CNY", BigDecimal.valueOf(3684)),
                metric("GROSS_MARGIN", "RATIO", BigDecimal.valueOf(0.225626)),
                metric("EXPENSE_RATE", "RATIO", BigDecimal.valueOf(0.122136))));
        var body = body(input,
                "本期企业口径下，营业收入为[[SALES_REVENUE]]，营业利润为[[OPERATING_PROFIT]]，毛利率为[[GROSS_MARGIN]]，费用率为[[EXPENSE_RATE]]，上述指标均已核验计算完成。",
                "需核实上述指标的口径范围与数据来源是否与经营分析要求一致，并确认是否存在待取数或不可计算的指标需要补充。",
                "建议结合已核验指标开展经营分析，并对未纳入本次核验的指标补充取数后再行评估。");
        assertEquals(MonthlySnapshot.ChapterStatus.VERIFIED, chapter.verify(input, body.toString()).status());
    }

    // Round-4 F13: VARIABLE_COST is written 变动成本 by the model; 变动 is a banned trend word
    // inside the registered metric name, not an invented trend assertion.
    @Test
    void acceptsTheVariableCostNameInTheProfitBreakdownChapter() {
        var input = chapter.input("PROFIT_BREAKDOWN", List.of(
                metric("SALES_REVENUE", "CNY", BigDecimal.valueOf(61407)),
                metric("DIRECT_COST", "CNY", BigDecimal.valueOf(47552)),
                metric("VARIABLE_COST", "CNY", BigDecimal.valueOf(7500)),
                metric("OPERATING_PROFIT", "CNY", BigDecimal.valueOf(3684))));
        var body = body(input,
                "本期企业口径下，销售相关收入为[[SALES_REVENUE]]，直接成本为[[DIRECT_COST]]，变动成本为[[VARIABLE_COST]]，营业利润为[[OPERATING_PROFIT]]。上述指标均为已核验的计算结果，反映本期收入与成本费用及利润的构成情况。",
                "需核实直接成本与变动成本的归集口径是否一致、是否存在重复计入，并核实营业利润的计算是否已完整覆盖各项成本费用。",
                "建议结合成本明细复核直接成本与变动成本的构成，确认利润口径后据此开展后续利润结构分析。");
        assertEquals(MonthlySnapshot.ChapterStatus.VERIFIED, chapter.verify(input, body.toString()).status());
    }

    // Round-4 F13: 「两项」 counts the two cited metric operands the instructions introduce,
    // exactly like 「两者」; the verbatim round-4 COST_AND_MARGIN sample must verify.
    @Test
    void acceptsTheCountedOperandTwoItemsInTheCostAndMarginChapter() {
        var input = chapter.input("COST_AND_MARGIN", List.of(
                metric("DIRECT_COST", "CNY", BigDecimal.valueOf(47552)),
                metric("GROSS_MARGIN", "RATIO", BigDecimal.valueOf(0.225626))));
        var body = body(input,
                "本期企业口径下，直接成本为[[DIRECT_COST]]，毛利率为[[GROSS_MARGIN]]，两项指标均已计算完成，可作为成本与毛利章节的事实依据。",
                "需核实直接成本与毛利率的取数范围、口径定义及数据完整性，确认两项指标是否覆盖全部业务范围并与财务账务一致。",
                "建议在核实口径与数据完整性后，结合成本构成与毛利水平开展进一步分析，并持续跟踪两项指标的后续变化。");
        assertEquals(MonthlySnapshot.ChapterStatus.VERIFIED, chapter.verify(input, body.toString()).status());
    }

    // Round-4 F13: verbatim round-4 INVENTORY_AND_PICKING analysis and verification. The round-4
    // recommendation also contained the trend word 波动, which stays rejected (see the negative test);
    // here it is replaced by the same recommendation without that trend clause.
    @Test
    void acceptsRegisteredInventoryAndPickingMetricNamesWithTheCountedOperand() {
        var input = chapter.input("INVENTORY_AND_PICKING", List.of(
                metric("INVENTORY_TURNOVER_DAYS", "DAY", BigDecimal.valueOf(24.6)),
                metric("PICKING_ACCURACY", "RATIO", BigDecimal.valueOf(0.991139))));
        var body = body(input,
                "本期库存周转天数为[[INVENTORY_TURNOVER_DAYS]]，拣货准确率为[[PICKING_ACCURACY]]，两项指标均已按企业口径计算完成，反映库存周转与拣货作业质量的基本情况。",
                "需核实库存周转天数与拣货准确率的取数范围及统计口径是否与业务实际一致，并确认相关基础数据是否完整、准确。",
                "建议结合库存周转天数与拣货准确率开展库存与拣货环节的专项分析，并持续跟踪两项指标的后续变化。");
        assertEquals(MonthlySnapshot.ChapterStatus.VERIFIED, chapter.verify(input, body.toString()).status());
    }

    // Round-5 F14: verbatim r5 BUDGET_ATTAINMENT diagnose sample i=4 analysis. The model faithfully
    // paraphrased the attainment names (销售收入达成率/营业利润达成率) because the prompt never conveyed
    // the registered names; the paraphrase residue 率 tripped the unchanged ban. The guidance now
    // introduces 达成率 as the attainment category noun, so the guard strips it like any registered
    // name; the verification/recommendation here are the sample's 目标-free wording.
    @Test
    void acceptsFaithfulAttainmentParaphrasesInTheBudgetAttainmentChapter() {
        var input = chapter.input("BUDGET_ATTAINMENT", List.of(
                metric("SALES_REVENUE_ATTAINMENT", "RATIO", BigDecimal.valueOf(0.944723)),
                metric("OPERATING_PROFIT_ATTAINMENT", "RATIO", BigDecimal.valueOf(0.921))));
        var body = body(input,
                "本期企业口径预算达成情况显示，销售收入达成率为[[SALES_REVENUE_ATTAINMENT]]，营业利润达成率为[[OPERATING_PROFIT_ATTAINMENT]]，两项指标均已核验并处于可计算状态。",
                "需核实两项指标的口径与统计范围是否与经营分析口径一致，并确认相关数据是否已完整归集。",
                "建议结合已核验的达成率指标开展预算执行差异分析，并明确后续改进与跟踪措施。");
        assertEquals(MonthlySnapshot.ChapterStatus.VERIFIED, chapter.verify(input, body.toString()).status());
    }

    // Round-5 F14b: the model naturally writes 两项预算达成指标 (counted operand + domain modifiers +
    // head noun) and 两项达成率结果; the narrow operand lookahead only accepted an immediately adjacent
    // operand word, so the residue 两 tripped the ban (10/10 BUDGET_ATTAINMENT verification samples).
    // The verification is the verbatim r5 i=0 sample minus its fabricated 预算目标 clause; the
    // recommendation is the verbatim r5 i=4 sample, which carries no genuine violation.
    @Test
    void acceptsTheCountedOperandWithInterveningDomainNouns() {
        var input = chapter.input("BUDGET_ATTAINMENT", List.of(
                metric("SALES_REVENUE_ATTAINMENT", "RATIO", BigDecimal.valueOf(0.944723)),
                metric("OPERATING_PROFIT_ATTAINMENT", "RATIO", BigDecimal.valueOf(0.921))));
        var body = body(input,
                "本期企业口径下，销售业绩达成率为[[SALES_REVENUE_ATTAINMENT]]，经营利润达成率为[[OPERATING_PROFIT_ATTAINMENT]]，两项指标均已核验并处于可计算状态。",
                "需核实两项预算达成指标的口径与统计范围是否与经营分析口径一致，并核实指标数据来源及计算逻辑是否经过确认。",
                "建议结合两项达成率结果，对预算执行偏差开展原因分析，并明确后续改进与跟踪措施。");
        assertEquals(MonthlySnapshot.ChapterStatus.VERIFIED, chapter.verify(input, body.toString()).status());
    }

    // Round-5 F14: verbatim r5 KEY_CHANGES diagnose sample i=0 analysis (all 14 registered metrics).
    // Its only ban residue was the 率 of the faithful attainment paraphrases; every other name is a
    // registered term. The sample's verification/recommendation fabricated 目标值 and stay rejected
    // (see the round-five negatives), so they are replaced by the standard clean wording here.
    @Test
    void acceptsFaithfulAttainmentParaphrasesInTheKeyChangesChapter() {
        var input = chapter.input("KEY_CHANGES", List.of(
                metric("SALES_REVENUE", "CNY", BigDecimal.valueOf(61407)),
                metric("OPERATING_PROFIT", "CNY", BigDecimal.valueOf(3684)),
                metric("GROSS_MARGIN", "RATIO", BigDecimal.valueOf(0.225626)),
                metric("EXPENSE_RATE", "RATIO", BigDecimal.valueOf(0.122136)),
                metric("DIRECT_COST", "CNY", BigDecimal.valueOf(47552)),
                metric("VARIABLE_COST", "CNY", BigDecimal.valueOf(7500)),
                metric("SALES_REVENUE_ATTAINMENT", "RATIO", BigDecimal.valueOf(0.944723)),
                metric("OPERATING_PROFIT_ATTAINMENT", "RATIO", BigDecimal.valueOf(0.921)),
                metric("AOV", "CNY/ORDER", BigDecimal.valueOf(6939)),
                metric("REFUND_RATE", "RATIO", BigDecimal.valueOf(0.034775)),
                metric("REPURCHASE_RATE", "RATIO", BigDecimal.valueOf(0.25)),
                metric("SKU_AVG_CONTRIBUTION", "CNY/SKU", BigDecimal.valueOf(9912.86)),
                metric("INVENTORY_TURNOVER_DAYS", "DAY", BigDecimal.valueOf(24.6)),
                metric("PICKING_ACCURACY", "RATIO", BigDecimal.valueOf(0.991139))));
        var body = body(input,
                "本期企业口径下，销售收入为[[SALES_REVENUE]]，营业利润为[[OPERATING_PROFIT]]，毛利率为[[GROSS_MARGIN]]，费用率为[[EXPENSE_RATE]]，直接成本为[[DIRECT_COST]]，变动成本为[[VARIABLE_COST]]，销售收入达成率为[[SALES_REVENUE_ATTAINMENT]]，营业利润达成率为[[OPERATING_PROFIT_ATTAINMENT]]，客单价为[[AOV]]，退款率为[[REFUND_RATE]]，复购率为[[REPURCHASE_RATE]]，单均贡献为[[SKU_AVG_CONTRIBUTION]]，库存周转天数为[[INVENTORY_TURNOVER_DAYS]]，拣货准确率为[[PICKING_ACCURACY]]。",
                "需核实本期指标来源与口径。",
                "建议复核本期指标事实。");
        assertEquals(MonthlySnapshot.ChapterStatus.VERIFIED, chapter.verify(input, body.toString()).status());
    }

    // Round-5 F14: verbatim r5 REVENUE_AND_BUDGET diagnose sample i=1 analysis; its only ban residue
    // was the 率 of 销售收入达成率. The sample's verification/recommendation fabricated 预算目标 and stay
    // rejected (see the round-five negatives), so they are replaced by the standard clean wording here.
    @Test
    void acceptsFaithfulAttainmentParaphrasesInTheRevenueAndBudgetChapter() {
        var input = chapter.input("REVENUE_AND_BUDGET", List.of(
                metric("SALES_REVENUE", "CNY", BigDecimal.valueOf(61407)),
                metric("SALES_REVENUE_ATTAINMENT", "RATIO", BigDecimal.valueOf(0.944723))));
        var body = body(input,
                "本期企业口径销售收入为[[SALES_REVENUE]]，销售收入达成率为[[SALES_REVENUE_ATTAINMENT]]，两项指标均已核验并可计算。",
                "需核实本期指标来源与口径。",
                "建议复核本期指标事实。");
        assertEquals(MonthlySnapshot.ChapterStatus.VERIFIED, chapter.verify(input, body.toString()).status());
    }

    private void assertRejected(List<ReportService.ReportMetric> metrics, String analysis) {
        assertRejected("OPERATIONS_OVERVIEW", metrics, analysis,
                "需核实本期指标来源与口径。", "建议复核本期指标事实。");
    }

    private void assertRejected(String section, List<ReportService.ReportMetric> metrics,
            String analysis, String verification, String recommendation) {
        var input = chapter.input(section, metrics);
        var body = body(input, analysis, verification, recommendation);
        var failure = assertThrows(ChapterFailure.class, () -> chapter.verify(input, body.toString()));
        assertEquals(ChapterFailure.Reason.AS_INVALID_BODY.name(), failure.getMessage());
    }

    private static List<ReportService.ReportMetric> attainment() {
        return List.of(metric("SALES_REVENUE_ATTAINMENT", "RATIO", BigDecimal.valueOf(0.944723)),
                metric("OPERATING_PROFIT_ATTAINMENT", "RATIO", BigDecimal.valueOf(0.921)));
    }

    // F14 guardrail: whitelisting 达成率 and the widened counted operand must not launder an invented
    // attainment number, comparison, trend, cause or target concept, whether the model writes the
    // registered name or a faithful paraphrase.
    @Test
    void stillRejectsInventedAttainmentClaimsAroundTheWhitelistedVocabulary() {
        var attainment = attainment();
        var salesAttainment = List.of(metric("SALES_REVENUE_ATTAINMENT", "RATIO", BigDecimal.valueOf(0.944723)));
        var cleanV = "需核实本期指标来源与口径。";
        var cleanR = "建议复核本期指标事实。";
        // Registered attainment name followed by an invented comparison/target.
        assertRejected("BUDGET_ATTAINMENT", salesAttainment,
                "本期销售业绩达成率[[SALES_REVENUE_ATTAINMENT]]高于预算目标。", cleanV, cleanR);
        // Faithful paraphrase followed by an invented assessment.
        assertRejected("BUDGET_ATTAINMENT", salesAttainment,
                "本期销售收入达成率为[[SALES_REVENUE_ATTAINMENT]]，达成率偏低。", cleanV, cleanR);
        // Faithful paraphrase followed by an invented trend.
        assertRejected("REVENUE_AND_BUDGET",
                List.of(metric("SALES_REVENUE", "CNY", BigDecimal.valueOf(61407)),
                        metric("SALES_REVENUE_ATTAINMENT", "RATIO", BigDecimal.valueOf(0.944723))),
                "本期企业口径销售收入为[[SALES_REVENUE]]，销售收入达成率为[[SALES_REVENUE_ATTAINMENT]]，环比上升。",
                cleanV, cleanR);
        // A paraphrase that smuggles the banned 目标 concept is not a registered name and stays rejected.
        assertRejected("SALES_REVIEW", salesAttainment,
                "本期销售目标达成率为[[SALES_REVENUE_ATTAINMENT]]，口径已核验。", cleanV, cleanR);
        // An invented attainment number written in Han numerals.
        assertRejected("BUDGET_ATTAINMENT", salesAttainment,
                "本期销售业绩达成率[[SALES_REVENUE_ATTAINMENT]]为百分之九十四。", cleanV, cleanR);
        // An invented cause/attribution around the registered name.
        assertRejected("BUDGET_ATTAINMENT", salesAttainment,
                "本期销售业绩达成率[[SALES_REVENUE_ATTAINMENT]]的提升来自促销推动。", cleanV, cleanR);
        // The widened operand cannot count business entities, even with a domain modifier.
        assertRejected(List.of(metric("SALES_REVENUE", "CNY", BigDecimal.valueOf(61407)),
                metric("DIRECT_COST", "CNY", BigDecimal.valueOf(47552))),
                "本期营业收入[[SALES_REVENUE]]与直接成本[[DIRECT_COST]]按两项预算订单核算。");
        // The widened operand cannot smuggle an invented trend either.
        assertRejected("BUDGET_ATTAINMENT", attainment,
                "本期销售业绩达成率[[SALES_REVENUE_ATTAINMENT]]与经营利润达成率[[OPERATING_PROFIT_ATTAINMENT]]两项预算达成指标环比上升。",
                cleanV, cleanR);
    }

    // F14/F14b guardrail: the verbatim round-5 samples that fabricated targets, assessments or causal
    // attribution are genuine model violations and must stay fail-closed after the structural fixes.
    @Test
    void stillRejectsTheGenuineViolationsInTheRoundFiveSamples() {
        var attainment = attainment();
        var cleanV = "需核实本期指标来源与口径。";
        var cleanR = "建议复核本期指标事实。";
        // r5 BUDGET_ATTAINMENT i=0 analysis: fabricated 预算目标与实际完成 gap.
        assertRejected("BUDGET_ATTAINMENT", attainment,
                "本期企业口径下，销售收入预算达成情况为[[SALES_REVENUE_ATTAINMENT]]，营业利润预算达成情况为[[OPERATING_PROFIT_ATTAINMENT]]，两项指标均处于已计算状态，反映预算目标与实际完成之间的差距情况。",
                cleanV, cleanR);
        // r5 BUDGET_ATTAINMENT i=0 verification: 两项预算达成指标 is now grounded, but the fabricated
        // 预算目标口径 it carries keeps tripping the unchanged ban.
        assertRejected("BUDGET_ATTAINMENT", attainment,
                "本期销售业绩达成率为[[SALES_REVENUE_ATTAINMENT]]，经营利润达成率为[[OPERATING_PROFIT_ATTAINMENT]]，两项指标均已核验。",
                "需核实两项预算达成指标的预算目标口径与统计范围是否与经营分析口径一致，并核实指标数据来源及计算逻辑是否经过确认。",
                cleanR);
        // r5 REVENUE_AND_BUDGET i=0 verification: fabricated 预算目标值.
        assertRejected("REVENUE_AND_BUDGET",
                List.of(metric("SALES_REVENUE", "CNY", BigDecimal.valueOf(61407)),
                        metric("SALES_REVENUE_ATTAINMENT", "RATIO", BigDecimal.valueOf(0.944723))),
                "本期企业口径销售收入为[[SALES_REVENUE]]，销售预算达成率为[[SALES_REVENUE_ATTAINMENT]]，两项指标均已核验。",
                "需核实两项指标的统计范围与口径是否与预算目标一致，并核实预算目标值及达成率计算方式是否经业务确认。",
                cleanR);
        // r5 SALES_REVIEW i=0 analysis: 销售目标达成率 paraphrase plus standalone 目标完成情况.
        assertRejected("SALES_REVIEW", List.of(
                metric("SALES_REVENUE", "CNY", BigDecimal.valueOf(61407)),
                metric("SALES_REVENUE_ATTAINMENT", "RATIO", BigDecimal.valueOf(0.944723)),
                metric("AOV", "CNY/ORDER", BigDecimal.valueOf(6939)),
                metric("REFUND_RATE", "RATIO", BigDecimal.valueOf(0.034775)),
                metric("REPURCHASE_RATE", "RATIO", BigDecimal.valueOf(0.25)),
                metric("SKU_AVG_CONTRIBUTION", "CNY/SKU", BigDecimal.valueOf(9912.86))),
                "本期销售回顾显示，销售金额为[[SALES_REVENUE]]，销售目标达成率为[[SALES_REVENUE_ATTAINMENT]]，客单价为[[AOV]]，退款率为[[REFUND_RATE]]，复购率为[[REPURCHASE_RATE]]，单均贡献为[[SKU_AVG_CONTRIBUTION]]。以上指标均按企业口径计算，反映本期销售规模、目标完成情况、订单价值、退款与复购表现以及商品贡献水平。",
                cleanV, cleanR);
    }

    // r5 KEY_CHANGES batch1 i=0 recommendation: the attainment paraphrase is grounded now, but the
    // invented assessment 偏低 and the trend word 变动 keep tripping the unchanged ban.
    @Test
    void stillRejectsTheInventedAssessmentInTheRoundFiveKeyChangesRecommendation() {
        var input = chapter.input("KEY_CHANGES", List.of(
                metric("SALES_REVENUE_ATTAINMENT", "RATIO", BigDecimal.valueOf(0.944723)),
                metric("OPERATING_PROFIT_ATTAINMENT", "RATIO", BigDecimal.valueOf(0.921)),
                metric("INVENTORY_TURNOVER_DAYS", "DAY", BigDecimal.valueOf(24.6)),
                metric("PICKING_ACCURACY", "RATIO", BigDecimal.valueOf(0.991139))));
        var body = body(input,
                "本期企业口径下，销售业绩达成率为[[SALES_REVENUE_ATTAINMENT]]，经营利润达成率为[[OPERATING_PROFIT_ATTAINMENT]]，库存周转天数为[[INVENTORY_TURNOVER_DAYS]]，拣货准确率为[[PICKING_ACCURACY]]。",
                "需核实本期指标来源与口径。",
                "建议结合上述指标开展结构分析，对达成率偏低及成本费用占比较高的环节安排专项复核，并持续跟踪库存周转与拣货准确率的变动情况。");
        var failure = assertThrows(ChapterFailure.class, () -> chapter.verify(input, body.toString()));
        assertEquals(ChapterFailure.Reason.AS_INVALID_BODY.name(), failure.getMessage());
    }

    // F13 guardrail: whitelisting the registered names must not launder an invented number, comparison,
    // trend, cause or attribution that sits next to or outside the whitelisted term.
    @Test
    void stillRejectsInventedClaimsAroundTheWhitelistedVocabulary() {
        var revenue = metric("SALES_REVENUE", "CNY", BigDecimal.valueOf(61407));
        var cost = metric("DIRECT_COST", "CNY", BigDecimal.valueOf(47552));
        // Invented growth-rate claim outside the whitelist (增长率 is not a registered name).
        assertRejected(List.of(revenue), "本期营业收入[[SALES_REVENUE]]的增长率提升。");
        // A registered ratio name followed by an invented trend.
        assertRejected(List.of(metric("GROSS_MARGIN", "RATIO", BigDecimal.valueOf(0.225626))),
                "本期毛利率[[GROSS_MARGIN]]上升。");
        // A registered ratio name followed by an invented comparison/target.
        assertRejected(List.of(metric("EXPENSE_RATE", "RATIO", BigDecimal.valueOf(0.122136))),
                "本期费用率[[EXPENSE_RATE]]高于预算目标。");
        // The 变动成本 alias followed by an invented cause.
        assertRejected(List.of(metric("VARIABLE_COST", "CNY", BigDecimal.valueOf(7500))),
                "本期变动成本[[VARIABLE_COST]]来自促销。");
        // 两项 counting business entities (orders) is a fabricated count, not the cited operands.
        assertRejected(List.of(revenue, cost),
                "本期营业收入[[SALES_REVENUE]]与直接成本[[DIRECT_COST]]按两项订单核算。");
        // The counted operand cannot smuggle an invented comparison either.
        assertRejected(List.of(revenue, cost),
                "本期营业收入[[SALES_REVENUE]]与直接成本[[DIRECT_COST]]两项指标环比上升。");
    }

    // The verbatim round-4 INVENTORY_AND_PICKING recommendation carried the trend word 波动; the
    // vocabulary fix must keep rejecting it even though the metric names and 两项 are now grounded.
    @Test
    void stillRejectsTheTrendWordInTheRoundFourInventoryRecommendation() {
        var input = chapter.input("INVENTORY_AND_PICKING", List.of(
                metric("INVENTORY_TURNOVER_DAYS", "DAY", BigDecimal.valueOf(24.6)),
                metric("PICKING_ACCURACY", "RATIO", BigDecimal.valueOf(0.991139))));
        var body = body(input,
                "本期库存周转天数为[[INVENTORY_TURNOVER_DAYS]]，拣货准确率为[[PICKING_ACCURACY]]，两项指标均处于已计算状态，反映企业口径下的库存周转与拣货作业质量情况。",
                "需核实库存周转天数与拣货准确率的取数口径、统计范围及数据来源是否与业务实际一致，并确认两项指标的计算结果是否已通过业务复核。",
                "建议结合库存周转天数与拣货准确率开展库存与拣货环节的专项分析，对异常波动进行原因排查，并持续跟踪两项指标的后续变化。");
        var failure = assertThrows(ChapterFailure.class, () -> chapter.verify(input, body.toString()));
        assertEquals(ChapterFailure.Reason.AS_INVALID_BODY.name(), failure.getMessage());
    }

    // The whitelist must cover exactly the closed vocabulary: every registered metric name in the
    // manufacturing manifest and every registered chapter title in the outline bundle is grounded.
    @Test
    void theWhitelistCoversEveryRegisteredMetricNameAndChapterTitle() throws Exception {
        var yaml = new ObjectMapper(new com.fasterxml.jackson.dataformat.yaml.YAMLFactory());
        yaml.configure(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        com.buukle.agent.insight.pack.PackManifest manifest;
        try (var in = getClass().getResourceAsStream("/packs/manufacturing/manifest.yaml")) {
            manifest = yaml.readValue(in, com.buukle.agent.insight.pack.PackManifest.class);
        }
        assertEquals(14, manifest.metrics().size(), "the manufacturing pack registers a closed set of 14 metrics");
        for (var m : manifest.metrics()) {
            String hanCore = m.name().replaceAll("[A-Za-z0-9 ]", "").replaceAll("（[^）]*）", "");
            var input = chapter.input("OPERATIONS_OVERVIEW", List.of(metric(m.code(), m.unit(), BigDecimal.ONE)));
            var body = body(input, "本期" + hanCore + "为[[" + m.code() + "]]，口径已核验。",
                    "需核实本期指标来源与口径。", "建议复核本期指标事实。");
            assertEquals(MonthlySnapshot.ChapterStatus.VERIFIED, chapter.verify(input, body.toString()).status(),
                    "registered metric name must be grounded: " + m.name());
        }
        var outline = java.util.ResourceBundle.getBundle("outline", java.util.Locale.SIMPLIFIED_CHINESE);
        var revenue = metric("SALES_REVENUE", "CNY", BigDecimal.valueOf(61407));
        for (var key : outline.keySet()) {
            if ("instructions".equals(key)) continue;
            String title = outline.getString(key);
            var input = chapter.input("OPERATIONS_OVERVIEW", List.of(revenue));
            var body = body(input, "本期" + title + "章节说明营业收入为[[SALES_REVENUE]]，口径已核验。",
                    "需核实本期指标来源与口径。", "建议复核本期指标事实。");
            assertEquals(MonthlySnapshot.ChapterStatus.VERIFIED, chapter.verify(input, body.toString()).status(),
                    "registered chapter title must be grounded: " + title);
        }
    }

    // Round-5 F14: the chapter prompt conveyed only the English metricCode, so the model translated
    // the attainment names itself and every faithful paraphrase tripped the unchanged 率 ban. The
    // instructions must list the registered Chinese name of every cited metric and pin its use.
    @Test
    void instructionsConveyTheRegisteredChineseNamesOfTheCitedAttainmentMetrics() {
        var input = chapter.input("BUDGET_ATTAINMENT", List.of(
                metric("SALES_REVENUE_ATTAINMENT", "RATIO", BigDecimal.valueOf(0.944723)),
                metric("OPERATING_PROFIT_ATTAINMENT", "RATIO", BigDecimal.valueOf(0.921))));
        assertTrue(input.instructions().contains("销售业绩达成率"),
                "the registered name of SALES_REVENUE_ATTAINMENT must reach the model");
        assertTrue(input.instructions().contains("经营利润达成率"),
                "the registered name of OPERATING_PROFIT_ATTAINMENT must reach the model");
        assertTrue(input.instructions().contains("SALES_REVENUE_ATTAINMENT"));
        assertTrue(input.instructions().contains("OPERATING_PROFIT_ATTAINMENT"));
        assertTrue(input.instructions().contains(java.util.ResourceBundle
                .getBundle("monthly", java.util.Locale.SIMPLIFIED_CHINESE)
                .getString("multiInstructions")), "the base chapter instructions stay in place");
    }

    // The name guidance is a closed mapping from the manufacturing manifest: every cited metric's
    // registered Han core reaches the model, and the citation contract gains no name field.
    @Test
    void instructionsConveyEveryCitedMetricNameWithoutChangingTheCitationContract() throws Exception {
        var yaml = new ObjectMapper(new com.fasterxml.jackson.dataformat.yaml.YAMLFactory());
        yaml.configure(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        com.buukle.agent.insight.pack.PackManifest manifest;
        try (var in = getClass().getResourceAsStream("/packs/manufacturing/manifest.yaml")) {
            manifest = yaml.readValue(in, com.buukle.agent.insight.pack.PackManifest.class);
        }
        var metrics = manifest.metrics().stream()
                .map(m -> metric(m.code(), m.unit(), BigDecimal.ONE)).toList();
        var input = chapter.input("KEY_CHANGES", metrics);
        for (var m : manifest.metrics()) {
            String hanCore = m.name().replaceAll("[A-Za-z0-9 ]", "").replaceAll("（[^）]*）", "");
            assertTrue(input.instructions().contains(hanCore),
                    "the registered name must reach the model: " + m.name());
            assertTrue(input.instructions().contains(m.code()),
                    "the name must be pinned to its metricCode: " + m.code());
        }
        var citations = json.valueToTree(input.citations());
        assertEquals(manifest.metrics().size(), citations.size());
        for (var citation : citations) {
            var fields = new java.util.ArrayList<String>();
            citation.fieldNames().forEachRemaining(fields::add);
            assertEquals(java.util.List.of("metricCode", "resultId", "metricVersion", "datasetVersionId",
                    "period", "asOf", "scope", "status", "reason", "value", "unit"), fields,
                    "the runbook citation contract stays frozen; names travel in instructions only");
        }
    }

    @Test
    void rejectsAResponseThatChangesThePinnedCitation() throws Exception {
        var metric = new ReportService.ReportMetric("DIRECT_COST", "CNY", BigDecimal.TEN,
                73L, "manufacturing", "v1", 31L, "2026-11", "2026-11-30", "ALL", null,
                "sum(cost)", MetricResultStatus.COMPUTED.name(), null, null, BigDecimal.TEN, BigDecimal.ONE);
        var input = chapter.input("COST_OVERVIEW", List.of(metric));
        var body = json.createObjectNode();
        body.set("citations", json.createArrayNode());
        body.put("analysis", "本期直接成本为[[DIRECT_COST]]，口径已核验。");
        body.put("verification", "需核实来源表是否按本期发布版本归集。");
        body.put("recommendation", "建议按已确认口径复核本期数据。");

        assertThrows(ChapterFailure.class, () -> chapter.verify(input, body.toString()));
    }
}
