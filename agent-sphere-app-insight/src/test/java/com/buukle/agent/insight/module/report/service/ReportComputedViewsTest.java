package com.buukle.agent.insight.module.report.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Deterministic computed-view anchors recomputed from workbook-shaped fixtures (ticket 03). */
class ReportComputedViewsTest {

    private static final List<String> MONTHS = List.of("2026-06", "2026-07", "2026-08", "2026-09", "2026-10");
    private FixtureReader reader;
    private Map<String, BigDecimal> metrics;

    @BeforeEach
    void setUp() {
        reader = new FixtureReader();
        metrics = new LinkedHashMap<>();
        metrics.put("REV", new BigDecimal("3008120.5"));
        metrics.put("GM", new BigDecimal("1677290.5"));
        metrics.put("COGS", new BigDecimal("1330830"));
        metrics.put("OP", new BigDecimal("1230553.6"));
        metrics.put("ADMIN", new BigDecimal("71400"));
        metrics.put("RD", new BigDecimal("58000"));

        reader.put("生产工单与成本", "2026-06", row("最终合格产量_台", "1460", "实际材料成本_元", "1152450",
                "实际人工成本_元", "69288", "实际制造费用_元", "109092"));
        reader.put("能源消耗", "2026-06", row("能源类型", "电", "费用_元", "38592"));
        reader.put("能源归集与预算", "2026-06",
                row("能源", "电", "本月费用", "38592"), row("能源", "水", "本月费用", "2727.3"),
                row("能源", "气", "本月费用", "4363.68"));
        reader.put("制造管理结算", "2026-06", row("内部结算收入", "2334850", "制造域毛利", "1004020"));
        reader.put("销售费用归集", "2026-06", row("实际", "317336.9"));
        reader.put("营运资金指标", "2026-06", row("本月回款", "2993389", "期末应收", "2580938.5",
                "确认收入", "3008120.5", "DSO", "25.666253230214682", "库存周转天数", "0", "年化周转率", "0"));
        reader.put("月末应收账龄", "2026-06", row("逾期余额_元", "0"));
        reader.put("月末库存快照", "2026-06", row("结存金额_元", "0"));
        reader.put("设备运行日志", "2026-06", row("理论合格产量时间", "84.98232650384658",
                "计划生产时间", "100"));
    }

    @Test
    void wideRowRecomputesJuneFromLedgerAndSupplement() {
        Map<String, BigDecimal> row = ReportComputedViews.wideRow(reader, metrics, "2026-06");
        assertThat(row.get("产量")).isEqualByComparingTo("1460");
        assertThat(row.get("材料")).isEqualByComparingTo("1152450");
        assertThat(row.get("单台材料")).isEqualByComparingTo("789.3493150685");
        assertThat(row.get("单台成本")).isEqualByComparingTo("911.5273972603");
        assertThat(row.get("电费")).isEqualByComparingTo("38592");
        assertThat(row.get("水费")).isEqualByComparingTo("2727.3");
        assertThat(row.get("气费")).isEqualByComparingTo("4363.68");
        assertThat(row.get("电费单台")).isEqualByComparingTo("26.4328767123");
        assertThat(row.get("制造域收入")).isEqualByComparingTo("2334850");
        assertThat(row.get("制造域毛利")).isEqualByComparingTo("1004020");
        assertThat(row.get("收入")).isEqualByComparingTo("3008120.5");
        assertThat(row.get("销售费用")).isEqualByComparingTo("317336.9");
        assertThat(row.get("回款")).isEqualByComparingTo("2993389");
        assertThat(row.get("应收")).isEqualByComparingTo("2580938.5");
        assertThat(row.get("库存")).isEqualByComparingTo("0");
        assertThat(row.get("OEE")).isEqualByComparingTo("84.9823265038");
    }

    @Test
    void missingInputsStayNullAndZeroDenominatorsUncomputable() {
        Map<String, BigDecimal> row = ReportComputedViews.wideRow(reader, metrics, "2026-07");
        assertThat(row.get("产量")).isNull();
        assertThat(row.get("单台材料")).isNull();
        assertThat(row.get("OEE")).isNull();
        assertThat(row.get("收入")).isEqualByComparingTo("3008120.5");
    }

    @Test
    void monthlyBasisHasAllColumnsAndPeriodSourcesMelt() {
        List<Map<String, String>> basis = ReportComputedViews.monthlyBasis(reader, metrics, "2026-06");
        assertThat(basis).hasSize(1);
        assertThat(basis.get(0).keySet()).containsExactlyElementsOf(ReportComputedViews.BASIS_COLUMNS);
        assertThat(basis.get(0).get("月份")).isEqualTo("2026-06");
        assertThat(basis.get(0).get("产量")).isEqualTo("1460");
        List<Map<String, String>> sources = ReportComputedViews.periodSources(reader, metrics, "2026-06",
                List.of("收入", "成本", "毛利", "经营利润"));
        assertThat(sources).hasSize(4);
        assertThat(sources.get(0)).containsEntry("期间", "2026-06").containsEntry("字段", "收入")
                .containsEntry("数值", "3008120.5");
    }

    @Test
    void forecastLedgerAppliesScenarioMultipliersToTheRollingBaseline() {
        metrics.put("REV", new BigDecimal("3031659.12"));
        metrics.put("COGS", new BigDecimal("1390400.35"));
        reader.put("滚动预测与假设", "2026-11", row("预测版本", "RF2610", "预测月份", "2026-11",
                "预测收入_元", "3395458.21", "依据", "10月实际收入乘1.12"));
        reader.put("三情景假设", "2026-10",
                row("情景", "乐观", "销量乘数", "1.06", "价格乘数", "1.01", "成本乘数", "0.99"),
                row("情景", "基准", "销量乘数", "1", "价格乘数", "1", "成本乘数", "1"),
                row("情景", "悲观", "销量乘数", "0.92", "价格乘数", "0.99", "成本乘数", "1.015"));
        for (String month : List.of("2026-08", "2026-09", "2026-10")) {
            reader.put("营运资金指标", month, row("本月回款", "100", "确认收入", "100"));
        }
        List<Map<String, String>> rows = ReportComputedViews.forecastLedger(reader, metrics,
                "2026-10", "2026-11", MONTHS);
        assertThat(rows).hasSize(3);
        Map<String, String> base = rows.get(1);
        assertThat(base.get("基准收入")).isEqualTo("3395458.21");
        // Workbook COGS/REV is authoritative (ADR 0003); the prototype demo ratio used demo21 COGS.
        assertThat(base.get("当前成本率")).isEqualTo("0.4586268756");
        assertThat(base.get("收入")).isEqualTo("3395458.21");
        assertThat(base.get("成本")).isEqualTo("1557248.39");
        assertThat(base.get("毛利")).isEqualTo("1838209.82");
        assertThat(base.get("回款")).isEqualTo("3395458.21");
        assertThat(base.get("来源预测编号")).isEqualTo("RF2610-2026-11");
        assertThat(rows.get(0).get("收入")).isEqualTo("3635177.56");
    }

    @Test
    void forecastModelViewsReshapeLandedVerificationTables() {
        reader.put("预测实绩依据", "2026-06", row("部门", "D01", "指标", "REV", "月份", "2026-06",
                "实际", "3008120.5", "分子或金额", "3008120.5", "分母", "1", "倍数", "1"));
        reader.put("预测回测明细", "2026-07",
                row("报告", "D01", "指标", "REV", "候选方法", "本月延续", "入选", "是",
                        "训练截止", "2026-06", "验证月", "2026-07", "当时预测", "3008120.5",
                        "实际", "3027402", "误差", "19281.5"),
                row("报告", "D01", "指标", "REV", "候选方法", "本月延续", "入选", "是",
                        "训练截止", "2026-05", "验证月", "2026-07", "当时预测", "2999999",
                        "实际", "3027402", "误差", "27403"));
        reader.put("模型选型评估", null, row("部门", "D01", "指标", "REV", "新版MAE", "24824.29",
                "延续MAE", "24226.04", "有效期数", "6"));
        reader.put("次月偏差验证", "2026-07", row("部门", "D01", "指标", "REV", "验证月", "2026-07",
                "原预测", "2947659.17", "新预测", "3008120.5", "延续法", "3008120.5",
                "次月实际", "3027402", "原绝对偏差", "79742.83", "绝对偏差", "19281.5"));

        List<Map<String, String>> history = ReportComputedViews.historyBasis(reader, "D01", "REV", MONTHS);
        assertThat(history).hasSize(1);
        assertThat(history.get(0)).containsEntry("业务月", "2026-06").containsEntry("实绩", "3008120.5");

        List<Map<String, String>> backtest = ReportComputedViews.backtest(reader, "D01", "REV", MONTHS);
        assertThat(backtest).hasSize(1);
        assertThat(backtest.get(0)).containsEntry("方法", "本月延续").containsEntry("预测", "3008120.5")
                .containsEntry("实际减预测", "19281.5");

        List<Map<String, String>> candidates = ReportComputedViews.candidates(reader, "D01", "REV");
        assertThat(candidates).hasSize(2);
        assertThat(candidates.get(0)).containsEntry("候选方法", "新版（入选）")
                .containsEntry("平均绝对误差", "24824.29").containsEntry("验证月数", "6");
        assertThat(candidates.get(1)).containsEntry("候选方法", "延续法");

        List<Map<String, String>> deviation = ReportComputedViews.deviation(reader, "D01", "REV", MONTHS);
        assertThat(deviation).hasSize(1);
        assertThat(deviation.get(0)).containsEntry("优化前", "2947659.17").containsEntry("优化后", "3008120.5")
                .containsEntry("实际", "3027402").containsEntry("后绝对偏差", "19281.5");
    }

    @Test
    void overdueRecoveryMatchesPriorOverdueAgainstCurrentCollectionsWithCap() {
        reader.put("月末应收账龄", "2026-09",
                row("应收记录编码", "AR-A", "订单行编码", "OL-A", "客户编码", "C001", "逾期余额_元", "1000000"),
                row("应收记录编码", "AR-B", "订单行编码", "OL-B", "客户编码", "C001", "逾期余额_元", "1770631.5"),
                row("应收记录编码", "AR-C", "订单行编码", "OL-C", "客户编码", "C002", "逾期余额_元", "0"));
        reader.put("现金收支流水", "2026-10",
                row("业务类型", "销售回款", "应收记录编码", "AR-A", "流入_元", "1200000", "日期", "2026-10-10"),
                row("业务类型", "采购付款", "应收记录编码", "AR-B", "流入_元", "999999", "日期", "2026-10-11"));
        ReportComputedViews.Recovery october = ReportComputedViews.overdueRecovery(reader, "2026-10");
        assertThat(october.total()).isEqualByComparingTo("1000000");
        assertThat(october.byCustomer().get("C001")).isEqualByComparingTo("1000000");
        assertThat(october.rows()).hasSize(2);
        assertThat(october.rows().get(0)).containsEntry("计入旧欠回收_元", "1000000")
                .containsEntry("实际回款日", "2026-10-10");
        assertThat(october.rows().get(1)).containsEntry("计入旧欠回收_元", "0")
                .containsEntry("实际回款日", "本期无匹配到账");

        reader.put("现金收支流水", "2026-11",
                row("业务类型", "销售回款", "应收记录编码", "AR-A", "流入_元", "1000000", "日期", "2026-11-05"),
                row("业务类型", "销售回款", "应收记录编码", "AR-B", "流入_元", "1770631.5", "日期", "2026-11-06"));
        reader.put("月末应收账龄", "2026-10",
                row("应收记录编码", "AR-A", "订单行编码", "OL-A", "客户编码", "C001", "逾期余额_元", "1000000"),
                row("应收记录编码", "AR-B", "订单行编码", "OL-B", "客户编码", "C001", "逾期余额_元", "1770631.5"));
        ReportComputedViews.Recovery november = ReportComputedViews.overdueRecovery(reader, "2026-11");
        assertThat(november.total()).isEqualByComparingTo("2770631.5");
    }

    private static Map<String, String> row(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return map;
    }

    /** Canned ledger rows keyed by sheet and month; sums respect the declared equality filter. */
    private static class FixtureReader implements ReportChapterComposer.FactReader {
        private final Map<String, List<Map<String, String>>> rows = new LinkedHashMap<>();

        void put(String sheet, String month, Map<String, String>... entries) {
            rows.computeIfAbsent(sheet + "|" + month, ignored -> new ArrayList<>(List.of(entries)));
        }

        private List<Map<String, String>> find(String sheet, String month,
                                               ReportChapterComposer.FactFilter filter) {
            List<Map<String, String>> found = rows.getOrDefault(sheet + "|" + month, List.of());
            if (filter == null) return found;
            return found.stream().filter(row -> filter.value().equals(row.get(filter.field()))).toList();
        }

        @Override
        public BigDecimal sum(String sheet, String field, String month,
                              ReportChapterComposer.FactFilter filter) {
            List<Map<String, String>> found = find(sheet, month, filter);
            if (found.isEmpty()) return null;
            BigDecimal total = BigDecimal.ZERO;
            boolean any = false;
            for (Map<String, String> row : found) {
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
            return List.of();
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
            return find(sheet, month, filter);
        }
    }
}
