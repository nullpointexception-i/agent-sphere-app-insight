package com.buukle.agent.insight.module.metric;

import com.buukle.agent.insight.module.dataset.dto.LedgerAggregate;
import com.buukle.agent.insight.module.dataset.dto.LedgerGroup;
import com.buukle.agent.insight.module.dataset.dto.LedgerMilestoneRow;
import com.buukle.agent.insight.module.dataset.dto.LedgerMonthStock;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Inventory topic config, monthly OTIF / stock bars and per-product sign rows. */
class LedgerInventorySpecTest {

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
    void inventoryTopicDeclaresDesignChartsAndKpiBases() {
        loadRegistries();
        LedgerTopicSpec inventory = topicRegistry.all().stream()
                .filter(t -> t.key().equals("inventory")).findFirst().orElseThrow();
        assertThat(inventory.charts()).extracting(LedgerTopicSpec.Chart::type)
                .containsExactly("otifmonth", "stockbar", "sign");
        assertThat(inventory.kpis()).extracting(LedgerTopicSpec.Kpi::basis)
                .containsExactly("deliveryOtif", "momDelta", "prior", "slowAmount");
        assertThat(drillRegistry.get("otif-0").monthOffset()).isEqualTo(-4);
        assertThat(drillRegistry.get("otif-4").monthColumn()).isEqualTo("承诺签收日期");
        assertThat(drillRegistry.get("stock-0").monthOffset()).isEqualTo(-4);
        assertThat(drillRegistry.get("stock-4").monthOffset()).isNull();
    }

    @Test
    void buildsMonthlyOtifStockBarsAndSignRows() {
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
        LedgerJoinMapper join = mock(LedgerJoinMapper.class);
        // Promise-month OTIF: full marks Jun-Sep, 15/18 in Oct.
        when(join.dueLineOtif(eq(TENANT), anyString())).thenAnswer(inv -> {
            String month = inv.getArgument(1);
            BigDecimal met = month.equals("2026-10") ? new BigDecimal("15") : new BigDecimal("18");
            return new LedgerAggregate(18, met, 0L);
        });
        when(join.monthlyStock(eq(TENANT), any())).thenReturn(List.of(
                new LedgerMonthStock("2026-06", new BigDecimal("76900"), BigDecimal.ZERO),
                new LedgerMonthStock("2026-07", new BigDecimal("130800"), BigDecimal.ZERO),
                new LedgerMonthStock("2026-08", new BigDecimal("250000"), BigDecimal.ZERO),
                new LedgerMonthStock("2026-09", new BigDecimal("250000"), BigDecimal.ZERO),
                new LedgerMonthStock("2026-10", new BigDecimal("250000"), new BigDecimal("250000"))));
        when(join.signRows(TENANT, PERIOD, "sign")).thenReturn(List.of(
                new LedgerMilestoneRow("sign-P002", "P002 · 蒸烤一体机S60",
                        new BigDecimal("174"), BigDecimal.ZERO, new BigDecimal("174"), BigDecimal.ZERO),
                new LedgerMilestoneRow("sign-P001", "P001 · 洗碗机D12",
                        new BigDecimal("174"), new BigDecimal("174"), BigDecimal.ZERO, BigDecimal.ONE)));
        LedgerOverviewService overview = mock(LedgerOverviewService.class);
        when(overview.series(anyLong(), anyString()))
                .thenReturn(new LedgerSeriesVO("OTHER", null, List.of()));
        MetricGoalService goals = mock(MetricGoalService.class);
        LedgerTopicService service = new LedgerTopicService(results, releases, definitions,
                topicRegistry, rows, join, overview, goals, drillRegistry, filterRegistry);

        LedgerTopicVO inventory = service.topics(TENANT, PERIOD).stream()
                .filter(t -> t.key().equals("inventory")).findFirst().orElseThrow();
        assertThat(inventory.charts()).hasSize(3);

        LedgerTopicVO.Chart otifmonth = inventory.charts().get(0);
        assertThat(otifmonth.milestones()).hasSize(5);
        assertThat(otifmonth.milestones().get(0).drill()).isEqualTo("otif-0");
        assertThat(otifmonth.milestones().get(4).detailA()).isEqualByComparingTo("15");
        assertThat(otifmonth.milestones().get(4).detailB()).isEqualByComparingTo("18");
        assertThat(otifmonth.milestones().get(4).value()).isEqualByComparingTo("0.833333");

        LedgerTopicVO.Chart stockbar = inventory.charts().get(1);
        assertThat(stockbar.groups()).extracting(LedgerGroup::name)
                .containsExactly("2026-06", "2026-07", "2026-08", "2026-09", "2026-10");
        assertThat(stockbar.groups().get(4).value()).isEqualByComparingTo("250000");
        assertThat(stockbar.priorGroups().get(4).value()).isEqualByComparingTo("250000");
        assertThat(stockbar.priorGroups().get(0).value()).isEqualByComparingTo("0");

        LedgerTopicVO.Chart sign = inventory.charts().get(2);
        assertThat(sign.milestones()).hasSize(2);
        assertThat(sign.milestones().get(0).drill()).isEqualTo("sign-P002");
        assertThat(sign.milestones().get(0).detailC()).isEqualByComparingTo("174");
    }
}
