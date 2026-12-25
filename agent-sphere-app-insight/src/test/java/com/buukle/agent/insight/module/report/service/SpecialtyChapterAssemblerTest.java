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

/** D01 specialty chapter anchors recomputed from workbook-shaped fixtures (ticket 04). */
class SpecialtyChapterAssemblerTest {

    private SpecialtyChapterAssembler assembler;
    private PackManifest manifest;
    private FixtureReader reader;
    private ReportChapterComposer.Context ctx;

    @BeforeEach
    void setUp() {
        assembler = new SpecialtyChapterAssembler(new ReportChapterComposer());
        PackRegistry registry = new PackRegistry(new DefaultResourceLoader());
        registry.load();
        manifest = registry.require("operations-ledger");
        reader = new FixtureReader();
        List<String> months = List.of("2026-06", "2026-07", "2026-08", "2026-09", "2026-10");
        Map<String, ReportChapterComposer.FrozenMetric> metrics = new LinkedHashMap<>();
        metrics.put("REV", metric("REV", "净收入", "3031659.12", "3078232.5"));
        metrics.put("GM", metric("GM", "毛利", "1641258.77", "1702400.00"));
        metrics.put("COGS", metric("COGS", "销售成本", "1390400.35", "1375809.6"));
        metrics.put("OP", metric("OP", "经营利润", "1191658.77", "1249254.44"));
        Map<String, List<ReportChapterComposer.MonthPoint>> series = new LinkedHashMap<>();
        List<ReportChapterComposer.MonthPoint> rev = new ArrayList<>();
        String[] values = {"3008120.5", "3027402", "3060813", "3078232.5", "3031659.12"};
        for (int i = 0; i < months.size(); i++) {
            rev.add(new ReportChapterComposer.MonthPoint(months.get(i), new BigDecimal(values[i]), "COMPUTED"));
        }
        series.put("REV", rev);
        ctx = new ReportChapterComposer.Context("dept_D01", "销售部", "2026-10", months, metrics, series,
                reader, manifest.reportRules(), manifest.reportFacts());

        reader.put("营运资金指标", "2026-10", row("回款达成率", "57.620921355409834",
                "库存周转天数", "5.573897073207779", "本月回款", "1461082", "确认收入", "3031659.12",
                "期末应收", "5592472.62"));
        reader.put("营运资金指标", "2026-09", row("回款达成率", "64.97739954196047",
                "库存周转天数", "5.451335708080536", "本月回款", "1672930", "确认收入", "3078232.5",
                "期末应收", "4021895.5"));
        reader.put("销售费用归集", "2026-10", row("费用项目", "市场推广费", "实际", "320190.75",
                "预算", "329823.66", "同期", "310000"));
        reader.put("月末应收账龄", "2026-10", row("逾期余额_元", "2770631.5", "期末余额_元", "4021895.5",
                "客户编码", "C001", "应收记录编码", "AR-SO202608011", "订单行编码", "SO202608011-01",
                "逾期天数", "45"));
        reader.put("月末应收账龄", "2026-09", row("逾期余额_元", "1377831", "期末余额_元", "2616593"));
        reader.put("产品销售预算桥", "2026-10",
                row("产品编码", "P001", "产品线", "控制总成", "客户编码", "C001", "实际收入", "2000000",
                        "预算收入", "2200000", "收入缺口", "200000", "同期收入", "1900000", "基准", "2026-09",
                        "实际毛利", "1100000", "预算毛利", "660000", "数量影响", "-20000",
                        "价格影响", "-30000", "成本影响", "50000"),
                row("产品编码", "P002", "产品线", "驱动模块", "客户编码", "C002", "实际收入", "1031659.12",
                        "预算收入", "1000000", "收入缺口", "0", "同期收入", "1000000", "基准", "2026-09",
                        "实际毛利", "541258.77", "预算毛利", "300000", "数量影响", "10000",
                        "价格影响", "5000", "成本影响", "-8000"));
        reader.put("月末库存快照", "2026-10", row("结存金额_元", "250000"));
        reader.put("渠道归因台账", "2026-10",
                row("渠道", "数字投放", "投入", "71997.18", "归因新签合同", "360127.2", "ROI", "5.0",
                        "模拟红线", "4.5"),
                row("渠道", "行业展会", "投入", "59291.79", "归因新签合同", "205790.05", "ROI", "3.47",
                        "模拟红线", "4.5"));
        reader.put("回款承诺模拟", "2026-10", row("客户编码", "C001", "承诺金额", "500000"));
        reader.put("完整库存批次", "2026-10", row("批次编号", "LOT-1", "库龄天数", "70",
                "结存金额", "250000", "可变现净值", "240000", "跌价准备", "10000", "模拟清理目标", "50000"));
        reader.put("备货计划对照", "2026-10",
                row("产品编码", "P001", "计划备货量", "120", "实际需求量", "100"),
                row("产品编码", "P002", "计划备货量", "90", "实际需求量", "100"));
        reader.put("库存处置方案", "2026-10", row("路径", "折价清理", "处置金额", "50000",
                "预计让利", "5000", "预计回款", "45000", "状态", "模拟方案"));
        reader.put("三情景假设", "2026-10",
                row("情景", "乐观", "概率", "0.25", "全年收入", "36927218.15", "全年毛利", "20444888.39",
                        "全年回款", "33142522.2", "触发条件", "模拟机会落地", "联动预案", "追加渠道",
                        "状态", "演示假设"),
                row("情景", "基准", "概率", "0.5", "全年收入", "36462761.91", "全年毛利", "20129481.28",
                        "全年回款", "32733800.7", "触发条件", "按现有节奏", "联动预案", "维持预算",
                        "状态", "演示假设"),
                row("情景", "悲观", "概率", "0.25", "全年收入", "35875941.85", "全年毛利", "19742399.12",
                        "全年回款", "32217399.05", "触发条件", "订单流失", "联动预案", "压缩费用",
                        "状态", "演示假设"));
        reader.put("三情景假设", "2026-09", row("情景", "基准", "全年收入", "35000000"));
        reader.put("滚动预测与假设", "2026-11", row("预测版本", "RF2610", "预测月份", "2026-11",
                "预测收入_元", "3395458.21"));
        reader.put("滚动预测与假设", "2026-12", row("预测版本", "RF2610", "预测月份", "2026-12",
                "预测收入_元", "3183242.08"));
        reader.put("预测模型复算", "2026-10", row("报告", "D01", "指标", "REV", "名称", "确认净收入",
                "单位", "元", "实际", "3031659.12", "预测", "3034929.87", "经验下界", "", "经验上界", "",
                "入选方法", "客户产品量价", "预测月", "2026-11", "状态", "短样本", "回测MAE", "24762.22",
                "回测月数", "4", "连续月数", "5", "依据", "Excel 演示实绩"));
        reader.put("预测实绩依据", "2026-06", row("部门", "D01", "指标", "REV", "月份", "2026-06",
                "实际", "3008120.5", "分子或金额", "3008120.5", "分母", "1", "倍数", "1"));
        reader.put("预测回测明细", "2026-07", row("报告", "D01", "指标", "REV", "候选方法", "客户产品量价",
                "入选", "是", "训练截止", "2026-06", "验证月", "2026-07", "当时预测", "3008120.5",
                "实际", "3027402", "误差", "19281.5"));
        reader.put("模型选型评估", null, row("部门", "D01", "指标", "REV", "新版MAE", "24824.29",
                "延续MAE", "24226.04", "有效期数", "6"));
        reader.put("模拟改善事项", "2026-10",
                row("事项编号", "SIM-1", "主线", "稳收入", "指标", "确认净收入", "基准值", "2989441",
                        "本期值", "3008120", "目标", "3068282", "责任人", "E025", "截止日", "2026-10-31",
                        "执行状态", "模拟已实施", "效果状态", "已验证有效"),
                row("事项编号", "SIM-2", "主线", "保毛利", "指标", "毛利率", "基准值", "0.54",
                        "本期值", "0.5414", "目标", "0.55", "责任人", "E033", "截止日", "2026-10-31",
                        "执行状态", "进行中", "效果状态", "观察中"));
        reader.put("改善行动跟踪", null, row("行动编码", "ACT01", "主责部门编码", "D01",
                "问题描述", "报价复核", "截止日期", "2026-10-25", "状态", "进行中", "验收指标", "确认净收入"));
        reader.put("收入缺口模拟归因", "2026-10",
                row("原因", "模拟订单延迟", "缺口金额", "94989.3"),
                row("原因", "模拟竞品分流", "缺口金额", "39578.88"));
        reader.put("客户生命周期", "2026-10",
                row("客户编码", "C001", "本月收入", "1395030", "本年新签", "0", "本月复购", "1",
                        "首次成交日期", "2026-06-01"),
                row("客户编码", "C002", "本月收入", "1062250", "本年新签", "0", "本月复购", "1",
                        "首次成交日期", "2026-06-01"),
                row("客户编码", "C003", "本月收入", "574379.12", "本年新签", "1", "本月复购", "0",
                        "首次成交日期", "2026-10-01"));
        reader.groups("订单贡献核算", "产品编码", "净收入_元", "2026-10",
                new ReportChapterComposer.Group("P001", new BigDecimal("1500000")),
                new ReportChapterComposer.Group("P002", new BigDecimal("1031659.12")));
        reader.groups("订单贡献核算", "产品编码", "净收入_元", "2026-09",
                new ReportChapterComposer.Group("P001", new BigDecimal("1553114.88")),
                new ReportChapterComposer.Group("P002", new BigDecimal("1026853.12")));
    }

    private ReportChapterComposer.FrozenMetric metric(String code, String name, String value, String prior) {
        return new ReportChapterComposer.FrozenMetric(code, name, new BigDecimal(value), "元", "COMPUTED",
                null, "formula-" + code, new BigDecimal(prior), null, null, "未设");
    }

    private PackManifest.ReportChapter chapter(String key) {
        return manifest.reportTemplates().stream()
                .filter(template -> "dept_D01".equals(template.code()))
                .findFirst().orElseThrow().chapters().stream()
                .filter(chapter -> key.equals(chapter.componentKey()))
                .findFirst().orElseThrow();
    }

    @Test
    void overviewMatchesD01Anchors() {
        assertThat(assembler.supports("sales-overview")).isTrue();
        ReportChapterComposer.Composed composed = assembler.compose(ctx, chapter("sales-overview"), List.of());
        ChapterFacts facts = composed.facts();
        assertThat(facts.pages()).hasSize(1);
        List<ChapterFacts.Kpi> kpis = facts.pages().getFirst().facts().kpis();
        assertThat(kpis).hasSize(6);
        assertThat(kpis.get(0).value()).isEqualByComparingTo("303.17");
        assertThat(kpis.get(1).value()).isEqualByComparingTo("54.14");
        assertThat(kpis.get(2).value()).isEqualByComparingTo("10.56");
        assertThat(kpis.get(3).value()).isEqualByComparingTo("57.62");
        assertThat(kpis.get(4).value()).isEqualByComparingTo("277.06");
        assertThat(kpis.get(5).value()).isEqualByComparingTo("5.57");
        assertThat(kpis.get(3).delta()).isEqualByComparingTo("-7.36");
        assertThat(composed.headline()).contains("3031659.12").contains("P001");
        assertThat(facts.pages().getFirst().facts().series()).hasSize(3);
        assertThat(facts.pages().getFirst().facts().tables()).hasSize(3);
    }

    @Test
    void productsChapterStacksThreePages() {
        ReportChapterComposer.Composed composed = assembler.compose(ctx, chapter("sales-products"), List.of());
        ChapterFacts facts = composed.facts();
        assertThat(facts.pages()).hasSize(3);
        assertThat(facts.pages().get(0).pageKey()).isEqualTo("sales-products");
        assertThat(facts.pages().get(1).pageKey()).isEqualTo("sales-gap");
        assertThat(facts.pages().get(2).pageKey()).isEqualTo("sales-customers");
        ChapterFacts products = facts.pages().get(0).facts();
        assertThat(products.kpis().get(0).value()).isEqualByComparingTo("303.17");
        assertThat(products.kpis().get(3).value()).isEqualByComparingTo("20");
        assertThat(products.tables().getFirst().rows()).hasSize(2);
        ChapterFacts gap = facts.pages().get(1).facts();
        assertThat(gap.kpis().get(0).value()).isEqualByComparingTo("20");
        assertThat(gap.kpis().get(1).value()).isEqualByComparingTo("9.5");
        assertThat(gap.kpis().get(3).status()).isEqualTo("MISSING_INPUT");
        ChapterFacts customers = facts.pages().get(2).facts();
        assertThat(customers.kpis().get(0).value()).isEqualByComparingTo("100");
        assertThat(customers.kpis().get(2).value()).isEqualByComparingTo("1");
        assertThat(customers.kpis().get(3).value()).isEqualByComparingTo("66.67");
    }


    @Test
    void marginChapterStacksTwoPagesWithWaterfall() {
        ReportChapterComposer.Composed composed = assembler.compose(ctx, chapter("sales-margin"), List.of());
        assertThat(composed.facts().pages()).hasSize(2);
        ChapterFacts margin = composed.facts().pages().get(0).facts();
        assertThat(margin.kpis().get(0).value()).isEqualByComparingTo("164.13");
        assertThat(margin.kpis().get(1).value()).isEqualByComparingTo("54.14");
        assertThat(margin.kpis().get(2).status()).isEqualTo("MISSING_INPUT");
        ChapterFacts bridge = composed.facts().pages().get(1).facts();
        assertThat(bridge.series().getFirst().labels()).hasSize(5);
        assertThat(bridge.tables().getFirst().rows()).hasSize(3);
    }

    @Test
    void expenseChapterComputesRedlineDiagnostics() {
        ReportChapterComposer.Composed composed = assembler.compose(ctx, chapter("sales-expense"), List.of());
        assertThat(composed.facts().pages()).hasSize(2);
        ChapterFacts expense = composed.facts().pages().get(0).facts();
        assertThat(expense.kpis().get(0).value()).isEqualByComparingTo("320190.75");
        assertThat(expense.kpis().get(1).value()).isEqualByComparingTo("10.56");
        ChapterFacts roi = composed.facts().pages().get(1).facts();
        assertThat(roi.kpis().get(1).value()).isEqualByComparingTo("1");
        assertThat(roi.kpis().get(2).value()).isEqualByComparingTo("5.0");
        assertThat(roi.tables().getFirst().rows()).hasSize(2);
    }

    @Test
    void arChapterGroupsOverdueByCustomer() {
        ReportChapterComposer.Composed composed = assembler.compose(ctx, chapter("sales-ar"), List.of());
        ChapterFacts page = composed.facts().pages().getFirst().facts();
        assertThat(page.kpis().get(0).value()).isEqualByComparingTo("146.11");
        assertThat(page.kpis().get(2).value()).isEqualByComparingTo("559.25");
        assertThat(page.tables().getFirst().rows()).hasSize(1);
        assertThat(page.tables().getFirst().rows().get(0).get(0)).isEqualTo("C001");
    }

    @Test
    void inventoryChapterComputesImpairmentAndCleanup() {
        ReportChapterComposer.Composed composed = assembler.compose(ctx, chapter("sales-inventory"), List.of());
        assertThat(composed.facts().pages()).hasSize(2);
        ChapterFacts inventory = composed.facts().pages().get(0).facts();
        assertThat(inventory.kpis().get(0).value()).isEqualByComparingTo("25");
        ChapterFacts slow = composed.facts().pages().get(1).facts();
        assertThat(slow.kpis().get(0).value()).isEqualByComparingTo("25");
        assertThat(slow.kpis().get(1).value()).isEqualByComparingTo("5");
        assertThat(slow.kpis().get(2).value()).isEqualByComparingTo("1");
        assertThat(slow.kpis().get(3).value()).isEqualByComparingTo("5");
    }

    @Test
    void forecastChapterReadsScenariosAndRollingVersion() {
        ReportChapterComposer.Composed composed = assembler.compose(ctx, chapter("sales-forecast"), List.of());
        assertThat(composed.facts().pages()).hasSize(2);
        ChapterFacts forecast = composed.facts().pages().get(0).facts();
        assertThat(forecast.kpis().get(0).value()).isEqualByComparingTo("3646.28");
        assertThat(forecast.kpis().get(3).value()).isEqualByComparingTo("4.18");
        assertThat(forecast.series().getFirst().labels()).hasSize(12);
        ChapterFacts scenarios = composed.facts().pages().get(1).facts();
        assertThat(scenarios.kpis()).hasSize(3);
        assertThat(scenarios.tables().getFirst().rows()).hasSize(3);
    }

    @Test
    void planChapterReusesForecastBlockAndFollowup() {
        ReportChapterComposer.Composed composed = assembler.compose(ctx, chapter("sales-plan"), List.of());
        assertThat(composed.facts().pages()).hasSize(3);
        assertThat(composed.facts().pages().get(0).pageKey()).isEqualTo("sales-plan");
        assertThat(composed.facts().pages().get(2).pageKey()).isEqualTo("template-followup");
        ChapterFacts plan = composed.facts().pages().get(0).facts();
        assertThat(plan.kpis().get(0).value()).isEqualByComparingTo("3034929.87");
        assertThat(plan.tables().size()).isGreaterThanOrEqualTo(8);
        assertThat(plan.series().getFirst().labels()).hasSize(6);
        assertThat(composed.facts().pages().get(2).conclusion()).contains("尚未登记上月改善事项");
        ChapterFacts closure = composed.facts().pages().get(1).facts();
        assertThat(closure.tables().getFirst().rows()).hasSize(2);
    }

    private static Map<String, String> row(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return map;
    }

    /** Canned rows and grouped aggregates keyed by sheet/month. */
    private static class FixtureReader implements ReportChapterComposer.FactReader {
        private final Map<String, List<Map<String, String>>> rows = new LinkedHashMap<>();
        private final Map<String, List<ReportChapterComposer.Group>> groups = new LinkedHashMap<>();

        void put(String sheet, String month, Map<String, String>... entries) {
            rows.computeIfAbsent(sheet + "|" + month, ignored -> new ArrayList<>(List.of(entries)));
        }

        void groups(String sheet, String groupField, String valueField, String month,
                    ReportChapterComposer.Group... entries) {
            groups.put(sheet + "|" + groupField + "|" + valueField + "|" + month, List.of(entries));
        }

        @Override
        public BigDecimal sum(String sheet, String field, String month,
                              ReportChapterComposer.FactFilter filter) {
            List<Map<String, String>> found = rows.getOrDefault(sheet + "|" + month, List.of());
            BigDecimal total = BigDecimal.ZERO;
            boolean any = false;
            for (Map<String, String> row : found) {
                if (filter != null && !filter.value().equals(row.get(filter.field()))) continue;
                String raw = row.get(field);
                if (raw == null || raw.isBlank()) continue;
                total = total.add(new BigDecimal(raw));
                any = true;
            }
            return any ? total : null;
        }

        @Override
        public List<ReportChapterComposer.Group> groupSum(String sheet, String groupField,
                                                          String valueField, String month,
                                                          ReportChapterComposer.FactFilter filter) {
            return groups.getOrDefault(sheet + "|" + groupField + "|" + valueField + "|" + month, List.of());
        }

        @Override
        public List<ReportChapterComposer.Group> groupAbsDiff(String sheet, String groupField,
                                                              String leftField, String rightField,
                                                              String month,
                                                              ReportChapterComposer.FactFilter filter) {
            return List.of();
        }

        @Override
        public List<Map<String, String>> rows(String sheet, String month,
                                              ReportChapterComposer.FactFilter filter) {
            return rows.getOrDefault(sheet + "|" + month, List.of());
        }
    }
}
