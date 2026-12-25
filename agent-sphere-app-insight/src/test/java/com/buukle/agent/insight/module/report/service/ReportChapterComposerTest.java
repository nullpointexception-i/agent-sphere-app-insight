package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.pack.PackManifest;
import com.buukle.agent.insight.pack.PackRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Deterministic composition anchors for D00 2026-10 (screenshot-verified numbers). */
class ReportChapterComposerTest {

    private ReportChapterComposer composer;
    private PackManifest manifest;
    private ReportChapterComposer.Context ctx;
    private FakeReader reader;

    @BeforeEach
    void setUp() {
        composer = new ReportChapterComposer();
        PackRegistry registry = new PackRegistry(new DefaultResourceLoader());
        registry.load();
        manifest = registry.require("operations-ledger");
        reader = new FakeReader();
        Map<String, ReportChapterComposer.FrozenMetric> metrics = new LinkedHashMap<>();
        metrics.put("REV", metric("REV", "净收入", "3031659.12", "元", "3078259.12"));
        metrics.put("GM", metric("GM", "毛利", "1641258.77", "元", "1702400.00"));
        metrics.put("OP", metric("OP", "经营利润", "1191658.77", "元", "1249254.44"));
        metrics.put("OP_RATE", metric("OP_RATE", "经营利润率", "0.393071", "比例", "0.405831"));
        metrics.put("COGS", metric("COGS", "销售成本", "1390400.35", "元", "1375800.00"));
        metrics.put("ADMIN", metric("ADMIN", "管理费用", "105000", "元", "105000"));
        metrics.put("RD", metric("RD", "研发费用", "58000", "元", "58000"));
        metrics.put("CASH", metric("CASH", "期末现金", "2000000", "元", null));
        Map<String, List<ReportChapterComposer.MonthPoint>> series = new LinkedHashMap<>();
        List<String> months = List.of("2026-06", "2026-07", "2026-08", "2026-09", "2026-10");
        List<String> opValues = List.of("1230553.60", "1228795.98", "1231637.21", "1249254.44", "1191658.77");
        List<ReportChapterComposer.MonthPoint> points = new ArrayList<>();
        for (int i = 0; i < months.size(); i++) {
            points.add(new ReportChapterComposer.MonthPoint(months.get(i), new BigDecimal(opValues.get(i)),
                    "COMPUTED"));
        }
        series.put("OP", points);
        ctx = new ReportChapterComposer.Context("dept_D00", "企业综合", "2026-10", months, metrics, series,
                reader, manifest.reportRules(), manifest.reportFacts());
    }

    private ReportChapterComposer.FrozenMetric metric(String code, String name, String value, String unit,
                                                      String previous) {
        return new ReportChapterComposer.FrozenMetric(code, name, new BigDecimal(value), unit, "COMPUTED",
                null, "formula-" + code, previous == null ? null : new BigDecimal(previous), null, null, "未设");
    }

    private ReportChapterComposer.FrozenMetric withGoal(ReportChapterComposer.FrozenMetric metric,
                                                        String target, String direction,
                                                        String status) {
        return new ReportChapterComposer.FrozenMetric(metric.code(), metric.name(), metric.value(),
                metric.unit(), metric.status(), metric.reason(), metric.formulaSnapshot(),
                metric.previousValue(), new BigDecimal(target), direction, status);
    }

    private PackManifest.ReportChapter chapter(String key) {
        return manifest.reportTemplates().stream()
                .filter(template -> "dept_D00".equals(template.code()))
                .findFirst().orElseThrow().chapters().stream()
                .filter(chapter -> key.equals(chapter.componentKey()))
                .findFirst().orElseThrow();
    }

    @Test
    void overviewMatchesScreenshotKpisRibbonAndBreakdown() {
        ReportChapterComposer.Composed composed = composer.compose(ctx, chapter("dept-1"));
        ChapterFacts facts = composed.facts();
        assertThat(facts.kpis()).hasSize(4);
        assertThat(facts.kpis().get(0).value()).isEqualByComparingTo("303.17");
        assertThat(facts.kpis().get(1).value()).isEqualByComparingTo("164.13");
        assertThat(facts.kpis().get(2).value()).isEqualByComparingTo("119.17");
        assertThat(facts.kpis().get(3).value()).isEqualByComparingTo("39.31");
        assertThat(facts.kpis().get(3).delta()).isEqualByComparingTo("-1.28");
        assertThat(facts.kpis().get(2).delta()).isEqualByComparingTo("-5.76");
        assertThat(facts.ribbon()).hasSize(4);
        assertThat(facts.ribbon().get(0).value()).isEqualByComparingTo("613.19");
        assertThat(facts.ribbon().get(1).value()).isEqualByComparingTo("124.93");
        assertThat(facts.ribbon().get(2).value()).isEqualByComparingTo("119.17");
        assertThat(facts.ribbon().get(3).value()).isEqualByComparingTo("-3.89");
        ChapterFacts.Table breakdown = facts.tables().getFirst();
        assertThat(breakdown.rows()).hasSize(6);
        assertThat(breakdown.rows().get(2)).containsExactly("渠道物流售后费", "28.66", "29.02", "-0.36");
        assertThat(breakdown.rows().get(5)).containsExactly("经营利润", "119.17", "124.93", "-5.76");
        assertThat(composed.headline()).contains("119.17").contains("减少").contains("5.76");
        assertThat(composed.analysis()).contains("净收入环比减少 4.66 万元。");
        assertThat(facts.series().getFirst().labels()).containsExactly("6月", "7月", "8月", "9月", "10月");
    }

    @Test
    void enterpriseProfitRevenueFollowsPrototypeContent() {
        ReportChapterComposer.Composed composed = composer.compose(ctx, chapter("dept-2"));
        ChapterFacts facts = composed.facts();

        assertThat(facts.kpis()).extracting(ChapterFacts.Kpi::code)
                .containsExactly("OP", "OP_RATE", "REV", "COGS");
        assertThat(facts.kpis().get(0).value()).isEqualByComparingTo("119.17");
        assertThat(facts.kpis().get(0).delta()).isEqualByComparingTo("-5.76");
        assertThat(facts.kpis().get(1).value()).isEqualByComparingTo("39.31");
        assertThat(facts.kpis().get(1).delta()).isEqualByComparingTo("-1.28");
        assertThat(facts.kpis().get(2).value()).isEqualByComparingTo("303.17");
        assertThat(facts.kpis().get(3).value()).isEqualByComparingTo("139.04");
        assertThat(facts.series()).isEmpty();
        assertThat(facts.issues()).isEmpty();

        ChapterFacts.Table costs = facts.tables().getFirst();
        assertThat(costs.title()).isEqualTo("成本及费用明细");
        assertThat(costs.note()).isEqualTo("万元");
        assertThat(costs.rows()).containsExactly(
                List.of("销售成本", "139.04"),
                List.of("渠道物流售后费", "28.66"),
                List.of("管理费用", "10.5"),
                List.of("研发费用", "5.8"));
        assertThat(composed.headline()).isEqualTo("净收入 303.17 万元，经营利润率 39.31%");
        assertThat(composed.analysis()).isEqualTo(
                "毛利 164.13 万元，扣除渠道物流售后、管理和研发费用后形成经营利润。");
        assertThat(composed.recommendation())
                .isEqualTo("按产品核对净收入和销售成本，再对照费用明细与银行回款。");
    }

    @Test
    void enterpriseTargetsWithoutGoalsShowTwoPeriodActualsAndGuidance() {
        ReportChapterComposer.Composed composed = composer.compose(ctx, chapter("dept-3"));
        ChapterFacts facts = composed.facts();

        assertThat(facts.kpis()).extracting(ChapterFacts.Kpi::code)
                .containsExactly("OP", "OP_RATE", "targets", "reviewed");
        assertThat(facts.kpis().get(0).value()).isEqualByComparingTo("119.17");
        assertThat(facts.kpis().get(1).value()).isEqualByComparingTo("39.31");
        assertThat(facts.kpis().get(2).value()).isEqualByComparingTo("0");
        assertThat(facts.kpis().get(3).value()).isEqualByComparingTo("0");

        ChapterFacts.Table actuals = facts.tables().get(0);
        assertThat(actuals.title()).isEqualTo("已登记指标 · 两期实绩");
        assertThat(actuals.rows()).containsExactly(
                List.of("经营利润（万元）", "119.17", "124.93", "-5.76"),
                List.of("经营利润率（%）", "39.31", "40.58", "-1.28 个百分点"));
        ChapterFacts.Table review = facts.tables().get(1);
        assertThat(review.title()).isEqualTo("目标与复核");
        assertThat(review.rows()).isEmpty();

        assertThat(composed.headline()).isEqualTo("本月未登记考核目标，暂不评分");
        assertThat(composed.analysis()).isEqualTo("当前无正式目标。月度变化仅供复盘，暂不评定达成率。");
        assertThat(composed.recommendation())
                .isEqualTo("确认目标值、方向、适用期间和权重，再提交复核。按产品核对净收入和销售成本，再对照费用明细与银行回款。");
    }

    @Test
    void enterpriseTargetsCountRegisteredAndReviewedGoals() {
        Map<String, ReportChapterComposer.FrozenMetric> metrics = new LinkedHashMap<>(ctx.metrics());
        metrics.put("REV", withGoal(metrics.get("REV"), "3324491.1", "LOWER", "APPROVED"));
        metrics.put("OP", withGoal(metrics.get("OP"), "1405649.12", "LOWER", "APPROVED"));
        metrics.put("COGS", withGoal(metrics.get("COGS"), "1430841.98", "UPPER", "DRAFT"));
        ReportChapterComposer.Context withGoals = new ReportChapterComposer.Context(
                ctx.perspective(), ctx.perspectiveName(), ctx.period(), ctx.months(), metrics,
                ctx.series(), ctx.reader(), ctx.rules(), ctx.facts());

        ReportChapterComposer.Composed composed = composer.compose(withGoals, chapter("dept-3"));
        ChapterFacts facts = composed.facts();

        assertThat(facts.kpis().get(2).value()).isEqualByComparingTo("3");
        assertThat(facts.kpis().get(3).value()).isEqualByComparingTo("2");
        assertThat(facts.tables().get(1).rows()).containsExactly(
                List.of("净收入", "332.45 万元", "已复核"),
                List.of("经营利润", "140.56 万元", "已复核"),
                List.of("销售成本", "143.08 万元", "待复核"));
        assertThat(composed.headline()).isEqualTo("已登记 3 项目标，按复核状态检查偏差");
        assertThat(composed.analysis()).isEqualTo("按指标方向和正式版本核对目标差异。");
        assertThat(composed.recommendation()).startsWith("确认目标值、方向、适用期间和权重，再提交复核。");
    }

    @Test
    void enterpriseEvidenceGroupsCluesAndKeepsLinkedDeliveryBranches() {
        ReportChapterComposer.Composed composed = composer.compose(ctx, chapter("dept-4"));
        List<String> codes = composed.facts().issues().stream().map(ChapterFacts.Issue::ruleCode).toList();
        assertThat(codes).containsExactly("D01", "D08", "D06", "D02");
        assertThat(composed.facts().kpis()).extracting(ChapterFacts.Kpi::code)
                .containsExactly("pending", "categories", "objects", "OP");
        assertThat(composed.facts().kpis().get(0).value()).isEqualByComparingTo("4");
        assertThat(composed.facts().kpis().get(1).value()).isEqualByComparingTo("4");
        assertThat(composed.facts().kpis().get(2).value()).isEqualByComparingTo("3");
        assertThat(composed.facts().kpis().get(3).value()).isEqualByComparingTo("119.17");
        assertThat(composed.facts().series().getFirst().title()).isEqualTo("线索分布");
        assertThat(composed.headline()).isEqualTo("本月有 4 条线索待核实，涉及 4 类问题");
        assertThat(composed.analysis()).isEqualTo("优先核查 OL1 的负贡献订单。线索尚待业务确认。");
        assertThat(composed.recommendation()).isEqualTo("复核报价审批及成本假设，测算同量调价方案");
    }

    @Test
    void measuresFreezeForecastsAndThirteenWeekCash() {
        ReportChapterComposer.Composed composed = composer.compose(ctx, chapter("dept-5"));
        assertThat(composed.facts().forecasts()).hasSize(1);
        assertThat(composed.facts().forecasts().getFirst().forecast()).isEqualByComparingTo("1193527.92");
        assertThat(composed.facts().kpis()).extracting(ChapterFacts.Kpi::code)
                .containsExactly("OP", "OP_FORECAST");
        assertThat(composed.facts().kpis().get(1).value()).isEqualByComparingTo("119.35");
        assertThat(composed.facts().cashWeeks()).hasSize(13);
        assertThat(composed.facts().tables()).hasSize(1);
        assertThat(composed.headline()).isEqualTo("2026-11 预测 · 经营利润 119.35 万元");
        assertThat(composed.analysis()).isEqualTo("仅按已登记的存量到期收付款测算，未包括未来新增交易。");
    }

    @Test
    void followupCountsRegisteredRecordsOnly() {
        ReportChapterComposer.Composed composed = composer.compose(ctx, chapter("dept-6"));
        assertThat(composed.facts().kpis()).hasSize(4);
        assertThat(composed.facts().kpis().get(0).value()).isEqualByComparingTo("2");
        assertThat(composed.facts().kpis().get(1).value()).isEqualByComparingTo("1");
        assertThat(composed.facts().kpis().get(2).value()).isEqualByComparingTo("1");
        assertThat(composed.facts().kpis().get(3).value()).isEqualByComparingTo("1");
        assertThat(composed.facts().kpis().get(0).delta()).isEqualByComparingTo("1");
        assertThat(composed.facts().kpis().get(3).delta()).isEqualByComparingTo("-1");
        assertThat(composed.facts().tables()).hasSize(4);
        assertThat(composed.headline()).isEqualTo("上期 2 项措施进入本月复盘");
        assertThat(composed.analysis()).isEqualTo("已登记完成 1 项，已登记效果复核 1 项。");
        assertThat(composed.recommendation())
                .isEqualTo("对照责任人、截止日和验收依据，记录措施实施前后的同口径指标。");
    }

    @Test
    void departmentFactKpiResolvesObjectTypeAndSumsGroups() {
        ReportChapterComposer.Context d09 = departmentContext("dept_D09", "仓储物流部");
        ReportChapterComposer.Composed composed = composer.compose(d09, chapterOf("dept_D09", "dept-1"));
        ChapterFacts.Kpi first = composed.facts().kpis().get(0);
        assertThat(first.value()).isEqualByComparingTo("25");
        assertThat(first.status()).isEqualTo("COMPUTED");
    }

    @Test
    void declaredFactFilterIsPushedToTheReader() {
        ReportChapterComposer.Context d08 = departmentContext("dept_D08", "设备能源部");
        ReportChapterComposer.Composed composed = composer.compose(d08, chapterOf("dept_D08", "dept-1"));
        assertThat(reader.lastFilter).isNotNull();
        assertThat(reader.lastFilter.field()).isEqualTo("能源类型");
        assertThat(reader.lastFilter.value()).isEqualTo("电");
        ChapterFacts.Kpi first = composed.facts().kpis().get(0);
        assertThat(first.value()).isEqualByComparingTo("32");
        assertThat(first.status()).isEqualTo("COMPUTED");
    }

    @Test
    void emptyFactGroupsRemainMissingInsteadOfZero() {
        reader.emptyFacts = true;
        ReportChapterComposer.Context d09 = departmentContext("dept_D09", "仓储物流部");
        ReportChapterComposer.Composed composed = composer.compose(d09, chapterOf("dept_D09", "dept-1"));
        ChapterFacts.Kpi first = composed.facts().kpis().get(0);
        assertThat(first.value()).isNull();
        assertThat(first.status()).isEqualTo("MISSING_INPUT");
    }

    @Test
    void departmentOverviewUsesOwnFactsAndBusinessUnits() {
        ReportChapterComposer.Context d02 = departmentContext("dept_D02", "市场电商部");
        ChapterFacts facts = composer.compose(d02, chapterOf("dept_D02", "dept-1")).facts();

        assertThat(facts.kpis()).extracting(ChapterFacts.Kpi::code)
                .containsExactly("d02_ad_cost", "d02_leads", "d02_ad_cost_count", "d02_ad_cost_extreme");
        assertThat(facts.kpis().get(0).unit()).isEqualTo("万元");
        assertThat(facts.kpis().get(1).unit()).isEqualTo("条");
        assertThat(facts.kpis().get(2).unit()).isEqualTo("个");
    }

    @Test
    void rowRatioComesFromEveryBusinessBatch() {
        ReportChapterComposer.Context d04 = departmentContext("dept_D04", "采购部");
        ChapterFacts facts = composer.compose(d04, chapterOf("dept_D04", "dept-1")).facts();

        assertThat(facts.kpis().get(0).value()).isEqualByComparingTo("66.67");
        assertThat(facts.kpis().get(0).unit()).isEqualTo("%");
        assertThat(facts.kpis().get(1).value()).isEqualByComparingTo("3");
        assertThat(facts.kpis().get(1).unit()).isEqualTo("批");
        assertThat(facts.kpis().get(2).value()).isEqualByComparingTo("2");
        assertThat(facts.kpis().get(3).label()).endsWith("V002");
        assertThat(facts.kpis().get(3).value()).isEqualByComparingTo("0");
        assertThat(facts.ribbon().getFirst().key()).isEqualTo("weightedRatio");
        assertThat(facts.tables().getFirst().rows()).containsExactly(
                List.of("V001", "100", "%"), List.of("V002", "0", "%"));
    }

    @Test
    void complementRatioUsesServiceTimeMinusUnavailableTime() {
        ReportChapterComposer.Context d12 = departmentContext("dept_D12", "信息部");
        ChapterFacts facts = composer.compose(d12, chapterOf("dept_D12", "dept-1")).facts();

        assertThat(facts.kpis().get(0).value()).isEqualByComparingTo("96.33");
        assertThat(facts.ribbon().getFirst().key()).isEqualTo("simpleAverage");
        assertThat(facts.tables().getFirst().rows()).containsExactly(
                List.of("ERP", "99", "%"), List.of("MES", "95", "%"));
    }

    private ReportChapterComposer.Context departmentContext(String perspective, String name) {
        return new ReportChapterComposer.Context(perspective, name, "2026-10", ctx.months(),
                ctx.metrics(), ctx.series(), reader, manifest.reportRules(), manifest.reportFacts());
    }

    private PackManifest.ReportChapter chapterOf(String perspective, String key) {
        return manifest.reportTemplates().stream()
                .filter(template -> perspective.equals(template.code()))
                .findFirst().orElseThrow().chapters().stream()
                .filter(chapter -> key.equals(chapter.componentKey()))
                .findFirst().orElseThrow();
    }

    /** Canned frozen rows for the anchor month; sums are month-scoped like the real reader. */
    private static class FakeReader implements ReportChapterComposer.FactReader {
        private ReportChapterComposer.FactFilter lastFilter;
        private boolean emptyFacts;

        @Override
        public BigDecimal sum(String sheet, String field, String month,
                              ReportChapterComposer.FactFilter filter) {
            if ("system_uptime_log".equals(sheet)) {
                if ("服务分钟".equals(field)) return new BigDecimal("300");
                if ("不可用分钟".equals(field)) return new BigDecimal("11");
            }
            if (!"订单贡献核算".equals(sheet)) return BigDecimal.ZERO;
            boolean current = "2026-10".equals(month);
            return switch (field) {
                case "平台费_元" -> new BigDecimal(current ? "100000" : "102000");
                case "推广费_元" -> new BigDecimal(current ? "80000" : "81000");
                case "普通运费_元" -> new BigDecimal(current ? "60000" : "60200");
                case "加急运费_元" -> new BigDecimal(current ? "26600" : "27000");
                case "售后费_元" -> new BigDecimal(current ? "20000" : "20000");
                default -> BigDecimal.ZERO;
            };
        }

        @Override
        public List<ReportChapterComposer.Group> groupSum(String sheet, String groupField,
                                                          String valueField, String month,
                                                          ReportChapterComposer.FactFilter filter) {
            this.lastFilter = filter;
            if ("inventory_snapshot".equals(sheet)) {
                return emptyFacts ? List.of() : List.of(
                        new ReportChapterComposer.Group("原料", new BigDecimal("150000")),
                        new ReportChapterComposer.Group("成品", new BigDecimal("100000")));
            }
            if ("energy_consumption".equals(sheet)) {
                if (filter == null || !"能源类型".equals(filter.field()) || !"电".equals(filter.value())) {
                    return List.of();
                }
                return List.of(new ReportChapterComposer.Group("L1", new BigDecimal("320000")));
            }
            if ("system_uptime_log".equals(sheet)) {
                if ("服务分钟".equals(valueField)) {
                    return List.of(new ReportChapterComposer.Group("ERP", new BigDecimal("100")),
                            new ReportChapterComposer.Group("MES", new BigDecimal("200")));
                }
                if ("不可用分钟".equals(valueField)) {
                    return List.of(new ReportChapterComposer.Group("ERP", new BigDecimal("1")),
                            new ReportChapterComposer.Group("MES", new BigDecimal("10")));
                }
            }
            return List.of(new ReportChapterComposer.Group("G1", BigDecimal.TEN));
        }

        @Override
        public List<ReportChapterComposer.Group> groupAbsDiff(String sheet, String groupField,
                                                              String leftField, String rightField,
                                                              String month,
                                                              ReportChapterComposer.FactFilter filter) {
            return List.of(new ReportChapterComposer.Group("G1", BigDecimal.ONE));
        }

        @Override
        public List<Map<String, String>> rows(String sheet, String month,
                                              ReportChapterComposer.FactFilter filter) {
            return switch (sheet) {
                case "月末应收账龄" -> List.of(Map.of("客户编码", "C002", "逾期余额_元", "50000",
                        "期末余额_元", "80000", "到期日期", "2026-11-05"));
                case "订单贡献核算" -> List.of(Map.of("订单行编码", "OL1", "订单贡献_元", "-1000"));
                case "supplier_otd_basis" -> List.of(
                        Map.of("供应商编码", "V001", "准交", "1"),
                        Map.of("供应商编码", "V001", "准交", "1"),
                        Map.of("供应商编码", "V002", "准交", "0"));
                case "发货签收与物流费" -> List.of(Map.of("订单行编码", "OL9", "承诺签收日期", "2026-10-01",
                        "实际签收日期", "2026-10-06", "异常记录", "缺料等待"));
                case "预测模型复算" -> List.of(row("报告", "dept_D00", "指标", "OP", "名称", "经营利润",
                        "单位", "元", "实际", "1191658.77", "预测", "1193527.92", "经验下界", "1100000",
                        "经验上界", "1280000", "入选方法", "成本分项推演", "预测月", "2026-11", "状态", "短样本"));
                case "改善行动跟踪" -> List.of(
                        row("行动编码", "ACT01", "主责部门编码", "D10", "措施", "催收", "截止日期", "2026-10-20",
                                "状态", "已完成", "实际验证值", "50000"),
                        row("行动编码", "ACT02", "主责部门编码", "D01", "措施", "报价复核", "截止日期", "2026-10-25",
                                "状态", "进行中", "实际验证值", ""));
                case "模拟改善事项" -> "2026-09".equals(month) ? List.of(
                        row("事项编号", "SIM-1", "责任人", "E025", "主线", "稳收入", "截止日", "2026-10-31",
                                "指标", "确认净收入", "基准值", "2989441", "目标", "3068282", "本期值", "3008120",
                                "变化", "18679", "执行状态", "模拟已实施", "效果状态", "已验证有效",
                                "实施证据编号", "EV1"),
                        row("事项编号", "SIM-2", "责任人", "E033", "主线", "保毛利", "截止日", "2026-10-31",
                                "指标", "单台人工", "基准值", "47.45", "目标", "46.5", "本期值", "47.46",
                                "变化", "0.01", "执行状态", "进行中", "效果状态", "模拟指标观察",
                                "实施证据编号", "EV2"))
                        : List.of(row("事项编号", "SIM-3", "主线", "稳收入", "责任人", "E025",
                                "执行状态", "进行中", "效果状态", "观察中"));
                case "月末应付余额" -> List.of(Map.of("期末余额_元", "30000", "到期日期", "2026-11-06"));
                case "三情景假设" -> List.of(Map.of("情景", "基准", "概率", "0.6", "销量乘数", "1",
                        "价格乘数", "1", "成本乘数", "1", "状态", "生效"));
                default -> List.of();
            };
        }
    }

    private static Map<String, String> row(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return map;
    }}
