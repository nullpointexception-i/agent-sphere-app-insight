package com.buukle.agent.insight.module.metric;

import com.buukle.agent.insight.module.dataset.dto.LedgerAggregate;
import com.buukle.agent.insight.module.dataset.dto.LedgerGroup;
import com.buukle.agent.insight.module.dataset.dto.LedgerMilestoneRow;
import com.buukle.agent.insight.module.dataset.dto.LedgerReleaseVO;
import com.buukle.agent.insight.module.dataset.mapper.LedgerJoinMapper;
import com.buukle.agent.insight.module.dataset.mapper.LedgerRowMapper;
import com.buukle.agent.insight.module.dataset.service.LedgerReleaseService;
import com.buukle.agent.insight.module.metric.dto.LedgerSeriesVO;
import com.buukle.agent.insight.module.metric.dto.LedgerTopicVO;
import com.buukle.agent.insight.module.metric.mapper.MetricResultMapper;
import com.buukle.agent.insight.module.metric.service.LedgerDrillService;
import com.buukle.agent.insight.module.metric.service.LedgerOverviewService;
import com.buukle.agent.insight.module.metric.service.LedgerTopicService;
import com.buukle.agent.insight.module.metric.service.MetricDefinitionService;
import com.buukle.agent.insight.module.metric.service.MetricGoalService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Quality topic config: claim/FPY milestone rows, loss donut per-group drills, defect trend. */
class LedgerQualitySpecTest {

    private static final long TENANT = 1L;
    private static final String PERIOD = "2026-10";

    private final LedgerTopicRegistry topicRegistry = new LedgerTopicRegistry();
    private final LedgerDrillRegistry drillRegistry = new LedgerDrillRegistry();
    private final LedgerFilterRegistry filterRegistry = new LedgerFilterRegistry();

    private void loadRegistries() {
        topicRegistry.load();
        drillRegistry.load();
        filterRegistry.load();
    }

    @Test
    void qualityTopicDeclaresDesignChartsAndKpiBases() {
        loadRegistries();
        LedgerTopicSpec quality = topicRegistry.all().stream()
                .filter(t -> t.key().equals("quality")).findFirst().orElseThrow();
        assertThat(quality.charts()).extracting(LedgerTopicSpec.Chart::type)
                .containsExactly("claimshare", "donut", "defectbar", "fpyrank", "line");
        LedgerTopicSpec.Chart donut = quality.charts().get(1);
        assertThat(donut.unit()).isEqualTo("元");
        assertThat(donut.colors()).containsExactly("#1677ff", "#fa8c16");
        LedgerTopicSpec.Chart line = quality.charts().get(4);
        assertThat(line.complement()).isTrue();
        assertThat(line.unit()).isEqualTo("%");
        assertThat(line.code()).isEqualTo("FPY");
        assertThat(quality.kpis()).extracting(LedgerTopicSpec.Kpi::basis)
                .containsExactly("claimFee", "fpyBasis", "momDelta", "scrapRate", "failCost");
    }

    @Test
    void lossDrillsPinTheCategoryAndTrendDrillsOffsetThePeriod() {
        loadRegistries();
        assertThat(drillRegistry.get("loss-in").filterColumn()).isEqualTo("类别");
        assertThat(drillRegistry.get("loss-in").filterValue()).isEqualTo("内部失败");
        assertThat(drillRegistry.get("loss-out").filterValue()).isEqualTo("外部失败");
        assertThat(drillRegistry.get("qctrend-0").monthOffset()).isEqualTo(-4);
        assertThat(drillRegistry.get("qctrend-4").monthOffset()).isEqualTo(0);

        LedgerRowMapper rows = mock(LedgerRowMapper.class);
        when(rows.drillRows(anyLong(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn(List.of());
        LedgerDrillService service = new LedgerDrillService(rows, drillRegistry, filterRegistry,
                new ObjectMapper());
        service.drill(TENANT, "qctrend-0", PERIOD);
        verify(rows).drillRows(eq(TENANT), eq("制程与成品检验"), eq("检验日期"), eq("2026-06"),
                eq(null), eq(null), eq(null));
        service.drill(TENANT, "loss-in", PERIOD);
        verify(rows).drillRows(eq(TENANT), eq("质量损失率依据"), eq("业务月"), eq("2026-10"),
                eq("类别"), eq("EQ"), eq("内部失败"));
    }

    @Test
    void qualityChartsResolveMilestonesGroupDrillsAndComplementTrend() {
        loadRegistries();
        MetricResultMapper results = mock(MetricResultMapper.class);
        LedgerReleaseService releases = mock(LedgerReleaseService.class);
        when(releases.review(anyLong(), anyString())).thenReturn(
                new LedgerReleaseVO.Review(PERIOD, List.of(), List.of(), null, List.of()));
        MetricDefinitionService definitions = mock(MetricDefinitionService.class);
        when(definitions.definitions(anyLong(), anyString())).thenReturn(List.of());
        LedgerRowMapper rows = mock(LedgerRowMapper.class);
        when(rows.aggregate(anyLong(), anyString(), anyString(), anyString(), anyString(),
                any(), any(), any())).thenReturn(new LedgerAggregate(0, BigDecimal.ZERO, 0L));
        when(rows.groupSum(TENANT, "质量损失率依据", "类别", "金额", "业务月", PERIOD))
                .thenReturn(List.of(
                        new LedgerGroup("内部失败", new BigDecimal("1579.39")),
                        new LedgerGroup("外部失败", new BigDecimal("1620"))));
        when(rows.groupSum(TENANT, "制程与成品检验", "产品编码", "首次不良数量_台", "检验日期", PERIOD))
                .thenReturn(List.of(
                        new LedgerGroup("P003", new BigDecimal("20")),
                        new LedgerGroup("P005", new BigDecimal("6"))));
        LedgerJoinMapper join = mock(LedgerJoinMapper.class);
        // Inventory otifmonth chart probes dueLineOtif per trailing month for every topic load.
        when(join.dueLineOtif(anyLong(), anyString()))
                .thenReturn(new LedgerAggregate(0, BigDecimal.ZERO, 0L));
        when(join.customerClaimShare(TENANT, PERIOD, "claim")).thenReturn(List.of(
                new LedgerMilestoneRow("claim-C001", "华东经销商",
                        new BigDecimal("108"), new BigDecimal("720"), null, new BigDecimal("0.15"))));
        when(join.productFpyRows(TENANT, PERIOD, "fpy")).thenReturn(List.of(
                new LedgerMilestoneRow("fpy-P003", "P003 · 65寸电视T65",
                        new BigDecimal("154"), new BigDecimal("174"), null, new BigDecimal("0.8851"))));
        LedgerOverviewService overview = mock(LedgerOverviewService.class);
        when(overview.series(anyLong(), anyString()))
                .thenReturn(new LedgerSeriesVO("OTHER", null, List.of()));
        when(overview.series(TENANT, "FPY")).thenReturn(new LedgerSeriesVO("FPY", "比例",
                List.of(
                        new LedgerSeriesVO.Point("2026-06", new BigDecimal("0.9836"), "OK", 1L),
                        new LedgerSeriesVO.Point("2026-07", new BigDecimal("0.9837"), "OK", 2L),
                        new LedgerSeriesVO.Point("2026-08", new BigDecimal("0.9838"), "OK", 3L),
                        new LedgerSeriesVO.Point("2026-09", new BigDecimal("0.9839"), "OK", 4L),
                        new LedgerSeriesVO.Point("2026-10", new BigDecimal("0.9727"), "OK", 5L))));
        MetricGoalService goals = mock(MetricGoalService.class);
        LedgerTopicService service = new LedgerTopicService(results, releases, definitions,
                topicRegistry, rows, join, overview, goals, drillRegistry, filterRegistry);

        LedgerTopicVO quality = service.topics(TENANT, PERIOD).stream()
                .filter(t -> t.key().equals("quality")).findFirst().orElseThrow();
        assertThat(quality.charts()).hasSize(5);
        LedgerTopicVO.Chart claim = quality.charts().get(0);
        assertThat(claim.milestones().get(0).drill()).isEqualTo("claim-C001");
        LedgerTopicVO.Chart donut = quality.charts().get(1);
        assertThat(donut.groups()).extracting(LedgerGroup::name)
                .containsExactly("内部失败", "外部失败");
        assertThat(donut.groupDrills()).containsExactly("loss-in", "loss-out");
        assertThat(donut.colors()).containsExactly("#1677ff", "#fa8c16");
        LedgerTopicVO.Chart defect = quality.charts().get(2);
        assertThat(defect.groups().get(0).name()).isEqualTo("P003");
        assertThat(defect.drillPrefix()).isEqualTo("def");
        LedgerTopicVO.Chart fpy = quality.charts().get(3);
        assertThat(fpy.milestones().get(0).drill()).isEqualTo("fpy-P003");
        LedgerTopicVO.Chart line = quality.charts().get(4);
        assertThat(line.groups()).extracting(LedgerGroup::name)
                .containsExactly("2026-06", "2026-07", "2026-08", "2026-09", "2026-10");
        assertThat(line.groups().get(0).value()).isEqualByComparingTo("0.0164");
        assertThat(line.groups().get(4).value()).isEqualByComparingTo("0.0273");
    }
}
