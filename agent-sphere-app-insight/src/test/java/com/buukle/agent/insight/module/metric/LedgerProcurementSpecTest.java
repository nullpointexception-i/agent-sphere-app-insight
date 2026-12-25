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

/** Procurement topic config, per-group donut drills and trailing-month drill offsets. */
class LedgerProcurementSpecTest {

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
    void procurementTopicDeclaresDesignChartsAndKpiBases() {
        loadRegistries();
        LedgerTopicSpec procurement = topicRegistry.all().stream()
                .filter(t -> t.key().equals("procurement")).findFirst().orElseThrow();
        assertThat(procurement.charts()).extracting(LedgerTopicSpec.Chart::type)
                .containsExactly("otif", "pricediff", "monthbar", "donut");
        LedgerTopicSpec.Chart donut = procurement.charts().get(3);
        assertThat(donut.groupField()).isEqualTo("订单行编码");
        assertThat(donut.unit()).isEqualTo("件");
        assertThat(procurement.kpis()).extracting(LedgerTopicSpec.Kpi::basis)
                .containsExactly("supplierOtif", "momDelta", "limitation", "priceTone");
        assertThat(procurement.kpis().get(1).name()).isEqualTo("缺料等待");
    }

    @Test
    void supplierDrillsPinTheSupplierAndMonthDrillsOffsetThePeriod() {
        loadRegistries();
        assertThat(drillRegistry.get("otif-V002").filterValue()).isEqualTo("V002");
        assertThat(drillRegistry.get("otif-V001").filterValue()).isEqualTo("V001");
        assertThat(drillRegistry.get("price-V001").filterValue()).isEqualTo("V001");
        assertThat(drillRegistry.get("wait-0").monthOffset()).isEqualTo(-4);
        assertThat(drillRegistry.get("wait-3").monthOffset()).isEqualTo(-1);
        assertThat(drillRegistry.get("wait-4").monthOffset()).isNull();

        LedgerRowMapper rows = mock(LedgerRowMapper.class);
        when(rows.drillRows(anyLong(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn(List.of());
        LedgerDrillService service = new LedgerDrillService(rows, drillRegistry, filterRegistry,
                new ObjectMapper());
        service.drill(TENANT, "wait-0", PERIOD);
        verify(rows).drillRows(eq(TENANT), eq("异常工时"), eq("发生日期"), eq("2026-06"),
                eq("工时类型"), eq("EQ"), eq("缺料等待"));
        service.drill(TENANT, "wait-4", PERIOD);
        verify(rows).drillRows(eq(TENANT), eq("异常工时"), eq("发生日期"), eq("2026-10"),
                eq("工时类型"), eq("EQ"), eq("缺料等待"));
    }

    @Test
    void donutGroupsResolvePerGroupDrillsAndMonthBarsUseTrailingSeries() {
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
        when(rows.groupSum(TENANT, "缺料齐套跟踪", "订单行编码", "缺口数量_件", "要求到料日期", PERIOD))
                .thenReturn(List.of(
                        new LedgerGroup("SO202610021-01", new BigDecimal("78")),
                        new LedgerGroup("SO202610022-01", new BigDecimal("54")),
                        new LedgerGroup("SO202610023-01", new BigDecimal("42"))));
        LedgerJoinMapper join = mock(LedgerJoinMapper.class);
        // Inventory otifmonth chart probes dueLineOtif per trailing month for every topic load.
        when(join.dueLineOtif(anyLong(), anyString()))
                .thenReturn(new LedgerAggregate(0, BigDecimal.ZERO, 0L));
        when(join.supplierOtifRows(TENANT, PERIOD, "otif")).thenReturn(List.of(
                new LedgerMilestoneRow("otif-V002", "电子件供应商",
                        new BigDecimal("15"), new BigDecimal("18"), null, new BigDecimal("0.8333"))));
        when(join.supplierPriceDiffRows(TENANT, PERIOD, "price")).thenReturn(List.of(
                new LedgerMilestoneRow("price-V001", "结构件供应商 · V001",
                        new BigDecimal("3"), new BigDecimal("18"), null, new BigDecimal("11901.60"))));
        LedgerOverviewService overview = mock(LedgerOverviewService.class);
        when(overview.series(anyLong(), anyString()))
                .thenReturn(new LedgerSeriesVO("OTHER", null, List.of()));
        when(overview.series(TENANT, "WAIT_HOURS")).thenReturn(new LedgerSeriesVO("WAIT_HOURS", "小时",
                List.of(
                        new LedgerSeriesVO.Point("2026-06", BigDecimal.ZERO, "OK", 1L),
                        new LedgerSeriesVO.Point("2026-07", BigDecimal.ZERO, "OK", 2L),
                        new LedgerSeriesVO.Point("2026-08", BigDecimal.ZERO, "OK", 3L),
                        new LedgerSeriesVO.Point("2026-09", BigDecimal.ZERO, "OK", 4L),
                        new LedgerSeriesVO.Point("2026-10", new BigDecimal("113.1"), "OK", 5L))));
        MetricGoalService goals = mock(MetricGoalService.class);
        LedgerTopicService service = new LedgerTopicService(results, releases, definitions,
                topicRegistry, rows, join, overview, goals, drillRegistry, filterRegistry);

        LedgerTopicVO procurement = service.topics(TENANT, PERIOD).stream()
                .filter(t -> t.key().equals("procurement")).findFirst().orElseThrow();
        assertThat(procurement.charts()).hasSize(4);
        LedgerTopicVO.Chart otif = procurement.charts().get(0);
        assertThat(otif.milestones()).hasSize(1);
        assertThat(otif.milestones().get(0).drill()).isEqualTo("otif-V002");
        LedgerTopicVO.Chart pricediff = procurement.charts().get(1);
        assertThat(pricediff.milestones().get(0).value()).isEqualByComparingTo("11901.60");
        LedgerTopicVO.Chart monthbar = procurement.charts().get(2);
        assertThat(monthbar.groups()).extracting(LedgerGroup::name)
                .containsExactly("2026-06", "2026-07", "2026-08", "2026-09", "2026-10");
        LedgerTopicVO.Chart donut = procurement.charts().get(3);
        assertThat(donut.groupDrills()).containsExactly("short-21", "short-22", "short-23");
        assertThat(donut.unit()).isEqualTo("件");
    }
}
