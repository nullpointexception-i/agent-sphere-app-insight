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

/** D06 manufacturing chapter anchors recomputed from workbook-shaped fixtures (ticket 05). */
class ManufacturingChapterAssemblerTest {

    private ManufacturingChapterAssembler assembler;
    private PackManifest manifest;
    private FixtureReader reader;
    private ReportChapterComposer.Context ctx;

    @BeforeEach
    void setUp() {
        assembler = new ManufacturingChapterAssembler(new ReportChapterComposer());
        PackRegistry registry = new PackRegistry(new DefaultResourceLoader());
        registry.load();
        manifest = registry.require("operations-ledger");
        reader = new FixtureReader();
        List<String> months = List.of("2026-06", "2026-07", "2026-08", "2026-09", "2026-10");
        Map<String, ReportChapterComposer.FrozenMetric> metrics = new LinkedHashMap<>();
        metrics.put("GM", metric("GM", "毛利", "1641258.77"));
        ctx = new ReportChapterComposer.Context("dept_D06", "制造部", "2026-10", months, metrics,
                Map.of(), reader, manifest.reportRules(), manifest.reportFacts());

        reader.put("生产工单与成本", "2026-10",
                row("生产工单号", "MO1", "产线编码", "L01", "最终合格产量_台", "760",
                        "实际材料成本_元", "600000", "实际人工成本_元", "30000",
                        "实际制造费用_元", "70000", "实际总成本_元", "700000"),
                row("生产工单号", "MO2", "产线编码", "L02", "最终合格产量_台", "740",
                        "实际材料成本_元", "552450", "实际人工成本_元", "39288",
                        "实际制造费用_元", "98672", "实际总成本_元", "690410"));
        reader.put("生产工单与成本", "2026-09",
                row("生产工单号", "MO0", "产线编码", "L01", "最终合格产量_台", "750",
                        "实际总成本_元", "690000"),
                row("生产工单号", "MO9", "产线编码", "L02", "最终合格产量_台", "710",
                        "实际总成本_元", "660000"));
        reader.groups("生产工单与成本", "产线编码", "最终合格产量_台", "2026-10",
                new ReportChapterComposer.Group("L01", new BigDecimal("760")),
                new ReportChapterComposer.Group("L02", new BigDecimal("740")));
        reader.groups("生产工单与成本", "产线编码", "最终合格产量_台", "2026-09",
                new ReportChapterComposer.Group("L01", new BigDecimal("750")),
                new ReportChapterComposer.Group("L02", new BigDecimal("710")));
        reader.put("制程与成品检验", "2026-10", row("投检数量_台", "1500", "首次合格数量_台", "1459"));
        reader.put("设备运行日志", "2026-10",
                row("产线编码", "L01", "计划生产时间", "600", "运行时间", "550",
                        "理论总产量时间", "540", "理论合格产量时间", "502.7248313355603",
                        "换模次数", "3", "换模总分钟", "90"),
                row("产线编码", "L02", "计划生产时间", "400", "运行时间", "360",
                        "理论总产量时间", "350", "理论合格产量时间", "335.1498875570402",
                        "换模次数", "2", "换模总分钟", "60"));
        reader.groups("设备运行日志", "产线编码", "理论合格产量时间", "2026-10",
                new ReportChapterComposer.Group("L01", new BigDecimal("502.7248313355603")),
                new ReportChapterComposer.Group("L02", new BigDecimal("335.1498875570402")));
        reader.groups("设备运行日志", "产线编码", "计划生产时间", "2026-10",
                new ReportChapterComposer.Group("L01", new BigDecimal("600")),
                new ReportChapterComposer.Group("L02", new BigDecimal("400")));
        reader.groups("设备运行日志", "产线编码", "运行时间", "2026-10",
                new ReportChapterComposer.Group("L01", new BigDecimal("550")),
                new ReportChapterComposer.Group("L02", new BigDecimal("360")));
        reader.groups("设备运行日志", "产线编码", "理论总产量时间", "2026-10",
                new ReportChapterComposer.Group("L01", new BigDecimal("540")),
                new ReportChapterComposer.Group("L02", new BigDecimal("350")));
        reader.groups("设备运行日志", "产线编码", "换模总分钟", "2026-10",
                new ReportChapterComposer.Group("L01", new BigDecimal("90")),
                new ReportChapterComposer.Group("L02", new BigDecimal("60")));
        reader.put("生产排产计划", "2026-10",
                row("产线编码", "L01", "计划数量_台", "800"), row("产线编码", "L02", "计划数量_台", "700"));
        reader.groups("生产排产计划", "产线编码", "计划数量_台", "2026-10",
                new ReportChapterComposer.Group("L01", new BigDecimal("800")),
                new ReportChapterComposer.Group("L02", new BigDecimal("700")));
        reader.put("成品库存流水", "2026-10",
                row("收发类型", "完工入库", "关联业务单号", "MO1", "带符号数量_台", "760"),
                row("收发类型", "完工入库", "关联业务单号", "MO2", "带符号数量_台", "740"));
        List<Map<String, String>> delivery = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            delivery.add(row("订单行编码", "OL-ON-" + i, "客户编码", "C001", "本期计划", "100",
                    "状态", "COMPLETE_ONTIME", "延期天数", "0", "订单数量", "100"));
        }
        delivery.add(row("订单行编码", "OL-LATE-1", "客户编码", "C001", "产品编码", "P001",
                "本期计划", "100", "状态", "COMPLETE_LATE", "延期天数", "5", "订单数量", "100",
                "原因", "缺料"));
        delivery.add(row("订单行编码", "OL-LATE-2", "客户编码", "C002", "产品编码", "P002",
                "本期计划", "74", "状态", "COMPLETE_LATE", "延期天数", "5", "订单数量", "74",
                "原因", "缺料"));
        reader.put("交付完成台账", "2026-10", delivery.toArray(new Map[0]));
        reader.put("试产生命周期", "2026-10",
                row("试产批次", "T1", "产品编码", "P001", "状态", "已放行",
                        "实际放行日期", "2026-10-15", "计划周期", "30", "实际周期", "28",
                        "首月投检", "100", "首月合格", "97"),
                row("试产批次", "T2", "产品编码", "P002", "状态", "已放行",
                        "实际放行日期", "2026-10-20", "计划周期", "35", "实际周期", "36",
                        "首月投检", "50", "首月合格", "48"),
                row("试产批次", "T3", "产品编码", "P003", "状态", "在试", "实际放行日期", "",
                        "计划周期", "40", "实际周期", ""));
        reader.put("制造管理结算", "2026-10",
                row("产品编码", "P001", "产量", "760", "内部结算收入", "1702400",
                        "制造成本", "700000", "制造域毛利", "1002400"),
                row("产品编码", "P002", "产量", "740", "内部结算收入", "1657600",
                        "制造成本", "690410", "制造域毛利", "967190"));
        reader.put("制造管理结算", "2026-09",
                row("产品编码", "P001", "产量", "750", "内部结算收入", "1680000",
                        "制造成本", "690000", "制造域毛利", "990000"),
                row("产品编码", "P002", "产量", "710", "内部结算收入", "1590400",
                        "制造成本", "660000", "制造域毛利", "930400"));
        reader.put("单台成本因素", "2026-10",
                row("因素", "市场涨价", "影响_元每台", "5.2"), row("因素", "采购降本", "影响_元每台", "-3.1"),
                row("因素", "用量降本", "影响_元每台", "-1.0"), row("因素", "效率改善", "影响_元每台", "-2.0"),
                row("因素", "加班费影响", "影响_元每台", "1.5"), row("因素", "新员工影响", "影响_元每台", "0.8"));
        reader.put("签收材料因素", "2026-10",
                row("产品编码", "P001", "签收量", "760", "单台材料", "768.3", "同期单台材料", "760",
                        "同比变动", "8.3", "用量结构因素", "3", "价格因素", "5.3"),
                row("产品编码", "P002", "签收量", "740", "单台材料", "746.55", "同期单台材料", "740",
                        "同比变动", "6.55", "用量结构因素", "2", "价格因素", "4.55"));
        reader.put("材料降本方式", "2026-10",
                row("方式", "采购谈判", "单台贡献", "1.2", "本月节约", "1800", "验证状态", "模拟已验证"),
                row("方式", "VAVE", "单台贡献", "0.8", "本月节约", "1200", "验证状态", "模拟已验证"),
                row("方式", "材料替代", "单台贡献", "0.5", "本月节约", "750", "验证状态", "模拟已验证"),
                row("方式", "国产化", "单台贡献", "0.3", "本月节约", "450", "验证状态", "模拟已验证"));
        reader.put("降本项目台账", "2026-10",
                row("项目编号", "PR1", "项目类型", "采购", "项目名称", "采购谈判项目",
                        "年度目标", "100000", "累计效益", "60000", "模拟验收状态", "模拟已验证"),
                row("项目编号", "PR2", "项目类型", "VAVE", "项目名称", "VAVE项目",
                        "年度目标", "50000", "累计效益", "20000", "模拟验收状态", "模拟已验证"));
        reader.put("项目效益月账", null,
                row("项目编号", "PR1", "效益月份", "2026-09", "效益金额", "30000"),
                row("项目编号", "PR1", "效益月份", "2026-10", "效益金额", "30000"),
                row("项目编号", "PR2", "效益月份", "2026-10", "效益金额", "20000"));
        reader.put("质量费用明细", "2026-10",
                row("类别", "预防", "子项目", "质量培训", "金额", "10000", "来源", "模拟"),
                row("类别", "鉴定", "子项目", "检验", "金额", "8000", "来源", "模拟"),
                row("类别", "内部失败", "子项目", "返工", "金额", "12000", "来源", "模拟"),
                row("类别", "外部失败", "子项目", "索赔", "金额", "5000", "来源", "模拟"));
        reader.put("来料检验", "2026-10", row("检验数量_件", "1000", "接收数量_件", "980"));
        reader.put("六大损失", "2026-10",
                row("损失类型", "待料", "损失小时", "20"), row("损失类型", "故障", "损失小时", "15"),
                row("损失类型", "换模", "损失小时", "10"));
        reader.put("OEE模拟目标对照", "2026-10",
                row("要素", "时间开动率", "本月", "91", "目标", "92", "同期模拟基准", "90", "假设", "模拟"),
                row("要素", "性能开动率", "本月", "97.8", "目标", "98", "同期模拟基准", "97", "假设", "模拟"),
                row("要素", "合格率", "本月", "94.14", "目标", "95", "同期模拟基准", "94", "假设", "模拟"));
        reader.put("异常工时补充", "2026-10",
                row("类型", "待料", "工时", "20", "时薪", "50", "成本", "1000", "上月工时", "18"),
                row("类型", "返工", "工时", "10", "时薪", "50", "成本", "500", "上月工时", "8"),
                row("类型", "其他", "工时", "5", "时薪", "50", "成本", "250", "上月工时", "4"));
        reader.put("工单异常分类", "2026-10",
                row("生产工单号", "MO1", "类型", "插单", "说明", "紧急插单", "责任部门", "D05"),
                row("生产工单号", "MO1", "类型", "插单", "说明", "重复登记", "责任部门", "D05"),
                row("生产工单号", "MO2", "类型", "物料不齐", "说明", "缺料", "责任部门", "D04"),
                row("生产工单号", "MO3", "类型", "计划变更", "说明", "改型", "责任部门", "D05"));
        reader.put("完整库存批次", "2026-10",
                row("批次编号", "LOT1", "库龄天数", "70", "结存金额", "250000",
                        "订单取消影响金额", "0"),
                row("批次编号", "LOT2", "库龄天数", "100", "结存金额", "50000",
                        "订单取消影响金额", "10000"));
        reader.put("能源消耗", "2026-10", row("能源类型", "电", "费用_元", "38592"));
        reader.put("能源归集与预算", "2026-10",
                row("能源", "电", "本月费用", "38592", "年内费用", "227232", "年度预算", "459198.72",
                        "预算完成率", "49.48", "单台费用", "26.43", "单台同比", "-0.06", "口径", "模拟"),
                row("能源", "水", "本月费用", "2727.3", "年内费用", "16255.8", "年度预算", "33264.47",
                        "预算完成率", "48.87", "单台费用", "1.87", "单台同比", "-0.12", "口径", "模拟"),
                row("能源", "气", "本月费用", "4363.68", "年内费用", "26009.28", "年度预算", "53223.15",
                        "预算完成率", "48.87", "单台费用", "2.99", "单台同比", "-0.20", "口径", "模拟"));
        reader.put("月末库存快照", "2026-10", row("结存金额_元", "250000"));
        reader.put("改善行动跟踪", null, row("行动编码", "ACT06", "主责部门编码", "D06",
                "问题描述", "缺料等待", "截止日期", "2026-10-25", "状态", "进行中", "验收指标", "OEE"));
        reader.put("预测模型复算", "2026-10",
                row("报告", "D06", "指标", "OUTPUT", "名称", "产量", "单位", "台", "实际", "1500",
                        "预测", "1503", "入选方法", "产量增量折半", "状态", "短样本", "回测MAE", "12",
                        "回测月数", "4", "连续月数", "5", "依据", "Excel 演示实绩"),
                row("报告", "D06", "指标", "UNIT_COST", "名称", "单台成本", "单位", "元/台",
                        "实际", "926.94", "预测", "926.7021", "入选方法", "产品组合成本联算",
                        "状态", "短样本"),
                row("报告", "D06", "指标", "OTIF", "名称", "按时交付率", "单位", "%",
                        "实际", "83.3333", "预测", "91.6667", "入选方法", "欠交与补交风险", "状态", "短样本"),
                row("报告", "D06", "指标", "OEE", "名称", "OEE", "单位", "%", "实际", "83.7875",
                        "预测", "83.7843", "入选方法", "分线排产与风险加权法", "状态", "短样本"),
                row("报告", "D06", "指标", "FPY", "名称", "一次良率", "单位", "%", "实际", "97.2667",
                        "预测", "97.2721", "入选方法", "首检损失台数法", "状态", "短样本"),
                row("报告", "D06", "指标", "OH_RATE", "名称", "制造费用率", "单位", "%",
                        "实际", "4.8711", "预测", "4.9116", "入选方法", "净费率增量折半", "状态", "短样本"));
        reader.put("预测实绩依据", "2026-06", row("部门", "D06", "指标", "OUTPUT", "月份", "2026-06",
                "实际", "1460", "分子或金额", "1460", "分母", "1", "倍数", "1"));
    }

    private ReportChapterComposer.FrozenMetric metric(String code, String name, String value) {
        return new ReportChapterComposer.FrozenMetric(code, name, new BigDecimal(value), "元",
                "COMPUTED", null, "formula-" + code, null, null, null, "未设");
    }

    private PackManifest.ReportChapter chapter(String key) {
        return manifest.reportTemplates().stream()
                .filter(template -> "dept_D06".equals(template.code()))
                .findFirst().orElseThrow().chapters().stream()
                .filter(chapter -> key.equals(chapter.componentKey()))
                .findFirst().orElseThrow();
    }

    @Test
    void overviewMatchesManufacturingAnchors() {
        assertThat(assembler.supports("mfg-overview")).isTrue();
        ReportChapterComposer.Composed composed = assembler.compose(ctx, chapter("mfg-overview"), List.of());
        assertThat(composed.facts().pages()).hasSize(1);
        List<ChapterFacts.Kpi> kpis = composed.facts().pages().getFirst().facts().kpis();
        assertThat(kpis).hasSize(6);
        assertThat(kpis.get(0).value()).isEqualByComparingTo("1500");
        assertThat(kpis.get(1).value()).isEqualByComparingTo("83.33");
        assertThat(kpis.get(2).value()).isEqualByComparingTo("926.94");
        assertThat(kpis.get(3).value()).isEqualByComparingTo("97.27");
        assertThat(kpis.get(4).value()).isEqualByComparingTo("83.7875");
        assertThat(kpis.get(5).value()).isEqualByComparingTo("1969590");
    }

    @Test
    void productionChapterStacksThreePages() {
        ReportChapterComposer.Composed composed = assembler.compose(ctx, chapter("mfg-production"), List.of());
        assertThat(composed.facts().pages()).hasSize(3);
        ChapterFacts production = composed.facts().pages().get(0).facts();
        assertThat(production.kpis().get(0).value()).isEqualByComparingTo("100");
        assertThat(production.kpis().get(2).value()).isEqualByComparingTo("40");
        ChapterFacts delivery = composed.facts().pages().get(1).facts();
        assertThat(delivery.kpis().get(0).value()).isEqualByComparingTo("83.33");
        assertThat(delivery.kpis().get(1).value()).isEqualByComparingTo("2");
        assertThat(delivery.kpis().get(2).value()).isEqualByComparingTo("5");
        assertThat(delivery.kpis().get(3).value()).isEqualByComparingTo("100");
        ChapterFacts trial = composed.facts().pages().get(2).facts();
        assertThat(trial.kpis().get(0).value()).isEqualByComparingTo("1");
        assertThat(trial.kpis().get(1).value()).isEqualByComparingTo("2");
        assertThat(trial.kpis().get(2).value()).isEqualByComparingTo("32");
        assertThat(trial.kpis().get(3).value()).isEqualByComparingTo("96.67");
    }

    @Test
    void costChapterStacksSixPages() {
        ReportChapterComposer.Composed composed = assembler.compose(ctx, chapter("mfg-margin"), List.of());
        assertThat(composed.facts().pages()).hasSize(6);
        ChapterFacts margin = composed.facts().pages().get(0).facts();
        assertThat(margin.kpis().get(0).value()).isNotNull();
        assertThat(margin.kpis().get(3).value()).isEqualByComparingTo("164.13");
        assertThat(margin.series().getFirst().labels()).hasSize(5);
        ChapterFacts material = composed.facts().pages().get(1).facts();
        assertThat(material.kpis().get(0).value()).isEqualByComparingTo("768.3");
        assertThat(material.kpis().get(1).value()).isEqualByComparingTo("5.2");
        ChapterFacts savings = composed.facts().pages().get(2).facts();
        assertThat(savings.kpis().get(0).value()).isEqualByComparingTo("2.8");
        assertThat(savings.kpis().get(2).value()).isEqualByComparingTo("2");
        assertThat(savings.kpis().get(3).value()).isEqualByComparingTo("53.33");
        ChapterFacts projects = composed.facts().pages().get(5).facts();
        assertThat(projects.kpis().get(0).value()).isEqualByComparingTo("150000");
        assertThat(projects.kpis().get(1).value()).isEqualByComparingTo("80000");
        assertThat(projects.kpis().get(2).value()).isEqualByComparingTo("50000");
        assertThat(projects.kpis().get(3).value()).isEqualByComparingTo("2");
    }

    @Test
    void qualityChapterStacksFivePages() {
        ReportChapterComposer.Composed composed = assembler.compose(ctx, chapter("mfg-quality"), List.of());
        assertThat(composed.facts().pages()).hasSize(5);
        ChapterFacts quality = composed.facts().pages().get(0).facts();
        assertThat(quality.kpis().get(0).value()).isEqualByComparingTo("35000");
        assertThat(quality.kpis().get(1).value()).isEqualByComparingTo("34.29");
        assertThat(quality.kpis().get(3).value()).isEqualByComparingTo("98");
        ChapterFacts efficiency = composed.facts().pages().get(1).facts();
        assertThat(efficiency.kpis().get(0).value()).isEqualByComparingTo("83.7875");
        assertThat(efficiency.tables()).hasSize(3);
        ChapterFacts hours = composed.facts().pages().get(2).facts();
        assertThat(hours.kpis().get(0).value()).isEqualByComparingTo("35");
        assertThat(hours.kpis().get(1).value()).isEqualByComparingTo("57.14");
        assertThat(hours.kpis().get(3).value()).isEqualByComparingTo("16.67");
        ChapterFacts orders = composed.facts().pages().get(3).facts();
        assertThat(orders.kpis().get(0).value()).isEqualByComparingTo("3");
        assertThat(orders.kpis().get(1).value()).isEqualByComparingTo("33.33");
        ChapterFacts inventory = composed.facts().pages().get(4).facts();
        assertThat(inventory.kpis().get(0).value()).isEqualByComparingTo("300000");
        assertThat(inventory.kpis().get(2).value()).isEqualByComparingTo("50000");
        assertThat(inventory.kpis().get(3).value()).isEqualByComparingTo("10000");
    }

    @Test
    void actionsChapterForecastsSixModelsAndReusesFollowup() {
        ReportChapterComposer.Composed composed = assembler.compose(ctx, chapter("mfg-actions"), List.of());
        assertThat(composed.facts().pages()).hasSize(4);
        assertThat(composed.facts().pages().get(2).pageKey()).isEqualTo("forecast");
        assertThat(composed.facts().pages().get(3).pageKey()).isEqualTo("template-followup");
        ChapterFacts forecast = composed.facts().pages().get(2).facts();
        assertThat(forecast.kpis()).hasSize(6);
        assertThat(forecast.kpis().get(0).value()).isEqualByComparingTo("1503");
        assertThat(forecast.kpis().get(1).value()).isEqualByComparingTo("926.7021");
        assertThat(forecast.series()).hasSize(6);
        assertThat(forecast.tables().getFirst().rows()).hasSize(6);
        assertThat(composed.facts().pages().get(3).conclusion()).contains("尚未登记上月改善事项");
        ChapterFacts actions = composed.facts().pages().get(0).facts();
        assertThat(actions.kpis().get(0).value()).isEqualByComparingTo("1");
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
