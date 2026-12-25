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
import com.buukle.agent.insight.module.metric.service.LedgerOverviewService;
import com.buukle.agent.insight.module.metric.service.LedgerTopicService;
import com.buukle.agent.insight.module.metric.service.MetricDefinitionService;
import com.buukle.agent.insight.module.metric.service.MetricGoalService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** R&D topic config: batch-count donut with relabeled groups, release-plan rows, input month-bars. */
class LedgerRdSpecTest {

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
    void rdTopicDeclaresDesignChartsAndKpiBases() {
        loadRegistries();
        LedgerTopicSpec rd = topicRegistry.all().stream()
                .filter(t -> t.key().equals("rd")).findFirst().orElseThrow();
        assertThat(rd.charts()).extracting(LedgerTopicSpec.Chart::type)
                .containsExactly("donut", "rdplan", "monthbar");
        LedgerTopicSpec.Chart donut = rd.charts().get(0);
        assertThat(donut.countRows()).isTrue();
        assertThat(donut.unit()).isEqualTo("批");
        assertThat(donut.groupLabels()).containsEntry("1", "已转量产").containsEntry("0", "试产中");
        LedgerTopicSpec.Chart monthbar = rd.charts().get(2);
        assertThat(monthbar.code()).isEqualTo("RD_COST");
        assertThat(monthbar.unit()).isEqualTo("元");
        assertThat(monthbar.wide()).isTrue();
        assertThat(rd.kpis()).extracting(LedgerTopicSpec.Kpi::basis)
                .containsExactly("trialConv", "momDelta", "rdProjects", "rdQtd", "rdOtime");
        assertThat(rd.kpis().get(1).name()).isEqualTo("研发投入");
    }

    @Test
    void trialDrillsPinConvertedFlagAndInputDrillsOffsetThePeriod() {
        loadRegistries();
        assertThat(drillRegistry.get("trial-conv").filterColumn()).isEqualTo("已转量产");
        assertThat(drillRegistry.get("trial-conv").filterValue()).isEqualTo("1");
        assertThat(drillRegistry.get("trial-ing").filterValue()).isEqualTo("0");
        assertThat(drillRegistry.get("rdplan-all")).isNotNull();
        assertThat(drillRegistry.get("rd-0").monthOffset()).isEqualTo(-4);
        assertThat(drillRegistry.get("rd-3").monthOffset()).isEqualTo(-1);
        assertThat(drillRegistry.get("rd-4").monthOffset()).isNull();
    }

    @Test
    void rdChartsRelabelBatchCountsAndResolvePlanMilestones() {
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
        when(rows.aggregate(TENANT, "研发项目月度投入", "研发项目编码", "期间", PERIOD,
                null, null, null)).thenReturn(new LedgerAggregate(1, new BigDecimal("58000"), 1L));
        when(rows.groupCount(TENANT, "试产最终合格数量依据", "已转量产", "业务月", PERIOD))
                .thenReturn(List.of(
                        new LedgerGroup("1", new BigDecimal("2")),
                        new LedgerGroup("0", new BigDecimal("1"))));
        LedgerJoinMapper join = mock(LedgerJoinMapper.class);
        // Inventory otifmonth chart probes dueLineOtif per trailing month for every topic load.
        when(join.dueLineOtif(anyLong(), anyString()))
                .thenReturn(new LedgerAggregate(0, BigDecimal.ZERO, 0L));
        when(join.rdPlanRows(TENANT, PERIOD, "rdplan")).thenReturn(List.of(
                new LedgerMilestoneRow("rdplan-0", "洗碗机D12",
                        new BigDecimal("20261006"), new BigDecimal("20261003"), null, BigDecimal.ONE),
                new LedgerMilestoneRow("rdplan-2", "65寸电视T65",
                        new BigDecimal("20261031"), null, null, BigDecimal.ZERO)));
        LedgerOverviewService overview = mock(LedgerOverviewService.class);
        when(overview.series(anyLong(), anyString()))
                .thenReturn(new LedgerSeriesVO("OTHER", null, List.of()));
        when(overview.series(TENANT, "RD_COST")).thenReturn(new LedgerSeriesVO("RD_COST", "元",
                List.of(
                        new LedgerSeriesVO.Point("2026-06", new BigDecimal("58000"), "OK", 1L),
                        new LedgerSeriesVO.Point("2026-07", new BigDecimal("58000"), "OK", 2L),
                        new LedgerSeriesVO.Point("2026-08", new BigDecimal("70000"), "OK", 3L),
                        new LedgerSeriesVO.Point("2026-09", new BigDecimal("58000"), "OK", 4L),
                        new LedgerSeriesVO.Point("2026-10", new BigDecimal("58000"), "OK", 5L))));
        MetricGoalService goals = mock(MetricGoalService.class);
        LedgerTopicService service = new LedgerTopicService(results, releases, definitions,
                topicRegistry, rows, join, overview, goals, drillRegistry, filterRegistry);

        LedgerTopicVO rd = service.topics(TENANT, PERIOD).stream()
                .filter(t -> t.key().equals("rd")).findFirst().orElseThrow();
        assertThat(rd.charts()).hasSize(3);
        LedgerTopicVO.Chart donut = rd.charts().get(0);
        assertThat(donut.groups()).extracting(LedgerGroup::name)
                .containsExactly("已转量产", "试产中");
        assertThat(donut.groups()).extracting(LedgerGroup::value)
                .containsExactly(new BigDecimal("2"), new BigDecimal("1"));
        assertThat(donut.groupDrills()).containsExactly("trial-conv", "trial-ing");
        LedgerTopicVO.Chart plan = rd.charts().get(1);
        assertThat(plan.milestones()).hasSize(2);
        assertThat(plan.milestones().get(1).detailB()).isNull();
        LedgerTopicVO.Chart monthbar = rd.charts().get(2);
        assertThat(monthbar.groups()).extracting(LedgerGroup::name)
                .containsExactly("2026-06", "2026-07", "2026-08", "2026-09", "2026-10");
        LedgerTopicVO.Kpi projects = rd.kpis().stream()
                .filter(k -> k.code().equals("RD_PROJECTS")).findFirst().orElseThrow();
        assertThat(projects.value()).isEqualByComparingTo("1");
        assertThat(projects.unit()).isEqualTo("个");
    }
}
