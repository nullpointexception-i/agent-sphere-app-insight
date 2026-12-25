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

/** Sector board chapter anchors: metric composition, customer joins and cross-month review. */
class SectorChapterAssemblerTest {

    private SectorChapterAssembler assembler;
    private PackManifest manifest;
    private FixtureReader reader;

    @BeforeEach
    void setUp() {
        assembler = new SectorChapterAssembler(new ReportChapterComposer());
        PackRegistry registry = new PackRegistry(new DefaultResourceLoader());
        registry.load();
        manifest = registry.require("operations-ledger");
        reader = new FixtureReader();
        reader.put("订单贡献核算", "2026-10",
                row("订单行编码", "OL1", "产品编码", "P001", "净收入_元", "1395030",
                        "订单贡献_元", "710314.01", "销售成本_元", "600000", "平台费_元", "30000",
                        "推广费_元", "20000", "普通运费_元", "15000", "加急运费_元", "5000",
                        "售后费_元", "14685.99"),
                row("订单行编码", "OL2", "产品编码", "P002", "净收入_元", "1062250",
                        "订单贡献_元", "510107.51", "销售成本_元", "480000"),
                row("订单行编码", "OL3", "产品编码", "P003", "净收入_元", "574379.12",
                        "订单贡献_元", "134237.25", "销售成本_元", "400000"));
        reader.put("订单贡献核算", "2026-09",
                row("订单行编码", "OL9", "净收入_元", "3078232.5", "订单贡献_元", "1412254.44"));
        reader.put("销售订单明细", "2026-10",
                row("订单行编码", "OL1", "客户编码", "C001", "产品编码", "P001", "数量_台", "100",
                        "已确认净收入_元", "1395030"),
                row("订单行编码", "OL2", "客户编码", "C002", "产品编码", "P002", "数量_台", "80",
                        "已确认净收入_元", "1062250"),
                row("订单行编码", "OL3", "客户编码", "C003", "产品编码", "P003", "数量_台", "50",
                        "已确认净收入_元", "574379.12"));
        reader.put("现金收支流水", "2026-10",
                row("业务类型", "销售回款", "订单行编码", "OL2", "应收记录编码", "AR2",
                        "流入_元", "835450", "日期", "2026-10-10"),
                row("业务类型", "销售回款", "订单行编码", "OL3", "应收记录编码", "AR3",
                        "流入_元", "625632", "日期", "2026-10-15"),
                row("业务类型", "采购付款", "订单行编码", "OL1", "流入_元", "999999",
                        "日期", "2026-10-11"));
        reader.put("月末应收账龄", "2026-10",
                row("客户编码", "C001", "应收记录编码", "AR1", "订单行编码", "OL1",
                        "逾期余额_元", "2770631.5", "快照日期", "2026-10-31", "到期日期", "2026-09-30"),
                row("客户编码", "C002", "应收记录编码", "AR2", "逾期余额_元", "0"),
                row("客户编码", "C003", "应收记录编码", "AR3", "逾期余额_元", "0"));
        reader.put("月末应收账龄", "2026-09",
                row("客户编码", "C001", "应收记录编码", "AR1", "订单行编码", "OL1",
                        "逾期余额_元", "1377831"));
        reader.put("研发项目月度投入", "2026-10",
                row("研发项目编码", "RD-TV-B", "投入_元", "58000", "产品编码", "P001",
                        "工作内容", "试产", "会计处理", "费用化"));
        reader.put("研发项目月度投入", "2026-09", row("研发项目编码", "RD-TV-B", "投入_元", "58000"));
        reader.put("试产最终合格数量依据", "2026-10",
                row("研发项目编码", "RD-P001", "试产批次", "TB1", "产品编码", "P001",
                        "试产数量_台", "25", "最终合格数_台", "20", "结论", "放行"),
                row("研发项目编码", "RD-P002", "试产批次", "TB2", "试产数量_台", "25",
                        "最终合格数_台", "23", "结论", "放行"),
                row("研发项目编码", "RD-P003", "试产批次", "TB3", "试产数量_台", "15",
                        "最终合格数_台", "12", "结论", "放行"));
        reader.put("试产最终合格数量依据", "2026-09",
                row("研发项目编码", "RD-P001", "最终合格数_台", "56"));
        reader.put("生产工单与成本", "2026-10",
                row("产线编码", "L01", "生产工单号", "MO1", "最终合格产量_台", "348",
                        "实际总成本_元", "490285.6"),
                row("产线编码", "L02", "生产工单号", "MO2", "最终合格产量_台", "348",
                        "实际总成本_元", "500024"),
                row("产线编码", "L03", "生产工单号", "MO3", "最终合格产量_台", "804",
                        "实际总成本_元", "400100"));
        reader.put("生产工单与成本", "2026-09",
                row("产线编码", "L01", "最终合格产量_台", "1494", "实际总成本_元", "1375809.6"));
        reader.put("能源消耗", "2026-10",
                row("产线编码", "L01", "能源类型", "电", "用量_千瓦时", "14760", "费用_元", "11808"),
                row("产线编码", "L02", "能源类型", "电", "用量_千瓦时", "16560", "费用_元", "13248"),
                row("产线编码", "L03", "能源类型", "电", "用量_千瓦时", "26360", "费用_元", "21088"),
                row("产线编码", "L01", "能源类型", "水", "用量_千瓦时", "999"));
        reader.put("能源消耗", "2026-09",
                row("产线编码", "L01", "能源类型", "电", "用量_千瓦时", "49320"));
        reader.put("模拟改善事项", "2026-09",
                row("事项编号", "SIM-1", "部门编码", "D01", "主线", "稳收入", "责任人", "E025",
                        "截止日", "2026-09-30", "执行状态", "模拟已实施", "实施证据编号", "EV1"));
    }

    private ReportChapterComposer.Context ctx(String perspective, String name) {
        return new ReportChapterComposer.Context(perspective, name, "2026-10",
                List.of("2026-06", "2026-07", "2026-08", "2026-09", "2026-10"), Map.of(), Map.of(),
                reader, manifest.reportRules(), manifest.reportFacts());
    }

    private PackManifest.ReportChapter chapter(String perspective, String key) {
        return manifest.reportTemplates().stream()
                .filter(template -> perspective.equals(template.code()))
                .findFirst().orElseThrow().chapters().stream()
                .filter(chapter -> key.equals(chapter.componentKey()))
                .findFirst().orElseThrow();
    }

    @Test
    void salesMetricChaptersJoinCustomerDimension() {
        var revenue = assembler.compose(ctx("sector_sales", "业务 · 销售"),
                chapter("sector_sales", "sector-revenue"), List.of());
        ChapterFacts revenueFacts = revenue.facts().pages().getFirst().facts();
        assertThat(revenueFacts.kpis()).hasSize(4);
        assertThat(revenueFacts.kpis().getFirst().value()).isEqualByComparingTo("303.17");
        assertThat(revenueFacts.kpis().getFirst().unit()).isEqualTo("万元");
        assertThat(revenueFacts.kpis().getFirst().delta()).isEqualByComparingTo("-4.66");
        assertThat(revenueFacts.series().getFirst().labels()).containsExactly("6月", "7月", "8月", "9月", "10月");
        assertThat(revenueFacts.series().get(1).labels())
                .containsExactly("C001", "C002", "C003");
        assertThat(revenueFacts.series().get(1).chartType()).isEqualTo("ring");
        assertThat(revenueFacts.tables().getFirst().rows()).hasSize(3);
        var contribution = assembler.compose(ctx("sector_sales", "业务 · 销售"),
                chapter("sector_sales", "sector-contribution"), List.of());
        assertThat(contribution.facts().pages().getFirst().facts().kpis().get(1).value())
                .isEqualByComparingTo("135.47");
        var cash = assembler.compose(ctx("sector_sales", "业务 · 销售"),
                chapter("sector_sales", "sector-cash"), List.of());
        assertThat(cash.facts().pages().getFirst().facts().kpis().get(2).value())
                .isEqualByComparingTo("146.11");
        var overdue = assembler.compose(ctx("sector_sales", "业务 · 销售"),
                chapter("sector_sales", "sector-overdue"), List.of());
        assertThat(overdue.facts().pages().getFirst().facts().kpis().get(3).value())
                .isEqualByComparingTo("277.06");
    }

    @Test
    void contributionUsesPrototypeBusinessBoardFactsAndNarrative() {
        var composed = assembler.compose(ctx("sector_sales", "业务 · 销售"),
                chapter("sector_sales", "sector-contribution"), List.of());
        ChapterFacts facts = composed.facts().pages().getFirst().facts();

        assertThat(composed.headline()).isEqualTo("订单贡献 135.47 万元，环比减少 5.76 万元");
        assertThat(facts.series().get(1).title()).isEqualTo("订单贡献");
        assertThat(facts.series().get(1).series().getFirst().values())
                .containsExactly(new BigDecimal("71.03"), new BigDecimal("51.01"),
                        new BigDecimal("13.42"));
        assertThat(composed.analysis()).isEqualTo(
                "C001 为 71.03 万元，占本月合计的 52.43%。按订单净收入扣减销售成本及渠道履约费用。");
        assertThat(composed.recommendation()).isEqualTo(
                "逐单核对售价、直接成本与渠道履约费用，优先复查低贡献订单。");
        assertThat(facts.ribbon()).extracting(ChapterFacts.RibbonItem::key)
                .containsExactly("cumulative", "max", "min", "vsFirst");
        assertThat(facts.ribbon().getFirst().value()).isEqualByComparingTo("276.69");
        assertThat(facts.ribbon().get(1).value()).isEqualByComparingTo("141.23");
        assertThat(facts.ribbon().get(2).value()).isEqualByComparingTo("135.47");
        assertThat(facts.ribbon().get(3).value()).isEqualByComparingTo("-5.76");
        assertThat(facts.series().getFirst().chartType()).isEqualTo("line");
        assertThat(facts.series().get(1).chartType()).isEqualTo("rank");
    }

    @Test
    void salesReviewReconcilesRecoveryAndTwoPeriods() {
        var review = assembler.compose(ctx("sector_sales", "业务 · 销售"),
                chapter("sector_sales", "sector-review"), List.of());
        ChapterFacts page = review.facts().pages().getFirst().facts();
        assertThat(review.headline()).isEqualTo("跨月复盘 · 4 项指标对照");
        assertThat(review.analysis()).isEqualTo(
                "月末逾期 1,377,831 元，2026-10 到账中有 0 元可逐笔匹配这批旧欠。");
        assertThat(review.recommendation())
                .isEqualTo("按客户核对签收、折让与退款，定位净收入变化的订单。");
        assertThat(page.kpis()).extracting(ChapterFacts.Kpi::code).containsExactly(
                "sector-revenue", "sector-contribution", "sector-cash", "sector-overdue");
        assertThat(page.kpis().getFirst().value()).isEqualByComparingTo("303.17");
        assertThat(page.kpis().getFirst().delta()).isEqualByComparingTo("-4.66");
        assertThat(page.series().getFirst().title()).isEqualTo("上月逾期账款，本月收回多少");
        assertThat(page.series().getFirst().series().getFirst().values().get(0))
                .isEqualByComparingTo("0");
        assertThat(page.series()).hasSize(5);
        assertThat(page.tables().getFirst().title()).isEqualTo("上月末账龄与本月到账逐笔匹配");
        assertThat(page.tables().get(1).rows()).hasSize(1);
    }

    @Test
    void rdAndProductionMetricChapters() {
        var investment = assembler.compose(ctx("sector_rd", "业务 · 研发"),
                chapter("sector_rd", "sector-investment"), List.of());
        assertThat(investment.facts().pages().getFirst().facts().kpis().get(0).value())
                .isEqualByComparingTo("5.8");
        var trial = assembler.compose(ctx("sector_rd", "业务 · 研发"),
                chapter("sector_rd", "sector-trial"), List.of());
        assertThat(trial.facts().pages().getFirst().facts().kpis().get(1).value())
                .isEqualByComparingTo("55");
        var output = assembler.compose(ctx("sector_production", "业务 · 生产"),
                chapter("sector_production", "sector-output"), List.of());
        assertThat(output.facts().pages().getFirst().facts().kpis().get(0).value())
                .isEqualByComparingTo("1500");
        var cost = assembler.compose(ctx("sector_production", "业务 · 生产"),
                chapter("sector_production", "sector-cost"), List.of());
        assertThat(cost.facts().pages().getFirst().facts().kpis().get(0).value())
                .isEqualByComparingTo("1500");
        assertThat(cost.facts().pages().getFirst().facts().kpis().get(1).value())
                .isEqualByComparingTo("139.04");
        var power = assembler.compose(ctx("sector_production", "业务 · 生产"),
                chapter("sector_production", "sector-power"), List.of());
        assertThat(power.facts().pages().getFirst().facts().kpis().get(2).value())
                .isEqualByComparingTo("57680");
        var review = assembler.compose(ctx("sector_production", "业务 · 生产"),
                chapter("sector_production", "sector-review"), List.of());
        assertThat(review.facts().pages().getFirst().facts().series()).hasSize(3);
        assertThat(review.headline()).isEqualTo("跨月复盘 · 3 项指标对照");
        assertThat(review.facts().pages().getFirst().facts().kpis()).hasSize(3);
    }

    private static Map<String, String> row(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return map;
    }

    private static class FixtureReader implements ReportChapterComposer.FactReader {
        private final Map<String, List<Map<String, String>>> rows = new LinkedHashMap<>();

        void put(String sheet, String month, Map<String, String>... entries) {
            rows.computeIfAbsent(sheet + "|" + month, ignored -> new ArrayList<>(List.of(entries)));
        }

        @Override
        public BigDecimal sum(String sheet, String field, String month,
                              ReportChapterComposer.FactFilter filter) {
            return null;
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
            List<Map<String, String>> found = rows.getOrDefault(sheet + "|" + month, List.of());
            if (filter == null) return found;
            return found.stream().filter(row -> filter.value().equals(row.get(filter.field()))).toList();
        }
    }
}
