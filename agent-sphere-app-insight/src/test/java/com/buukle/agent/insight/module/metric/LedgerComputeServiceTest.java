package com.buukle.agent.insight.module.metric;

import com.buukle.agent.insight.module.dataset.dto.LedgerAggregate;
import com.buukle.agent.insight.module.dataset.dto.LedgerReleaseVO;
import com.buukle.agent.insight.module.dataset.mapper.LedgerJoinMapper;
import com.buukle.agent.insight.module.dataset.mapper.LedgerRowMapper;
import com.buukle.agent.insight.module.dataset.service.LedgerReleaseService;
import com.buukle.agent.insight.module.metric.entity.MetricResult;
import com.buukle.agent.insight.module.metric.mapper.MetricResultMapper;
import com.buukle.agent.insight.module.metric.service.LedgerComputeService;
import com.buukle.agent.insight.module.metric.service.MetricDefinitionService;
import com.buukle.agent.insight.module.metric.service.MetricGoalService;
import com.buukle.agent.insight.pack.PackManifest;
import com.buukle.agent.insight.pack.PackRegistry;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LedgerComputeServiceTest {

    private final PackRegistry packs = mock(PackRegistry.class);
    private final MetricDefinitionService definitions = mock(MetricDefinitionService.class);
    private final MetricResultMapper results = mock(MetricResultMapper.class);
    private final LedgerReleaseService releases = mock(LedgerReleaseService.class);
    private final LedgerFilterRegistry filters = mock(LedgerFilterRegistry.class);
    private final LedgerRowMapper rows = mock(LedgerRowMapper.class);
    private final LedgerJoinMapper join = mock(LedgerJoinMapper.class);
    private final MetricGoalService goals = mock(MetricGoalService.class);
    private final LedgerComputeService service = new LedgerComputeService(
            packs, definitions, results, releases, filters, rows, join, goals);

    private static PackManifest.Metric metric(String code, String formula) {
        return new PackManifest.Metric(code, code, "元", "FORMULA", formula, "enterprise_month",
                "business_month", "DERIVED", "D10", code, null, List.of());
    }

    @Test
    void computesInDependencyOrderAndPersistsSnapshots() {
        PackManifest manifest = new PackManifest("operations-ledger", "Ledger", "1.0.0", "1.0",
                "ACTIVE", List.of(), List.of(),
                List.of(metric("GM", "metric(REV) - metric(COGS)"),
                        metric("REV", "sum(order_contribution.净收入_元)"),
                        metric("COGS", "sum(order_contribution.销售成本_元)")),
                List.of(), List.of(), List.of(), List.of(),
                List.of(new PackManifest.DatasetBinding("order_contribution", "订单贡献核算",
                        "order_contribution", "期间", null)));
        when(packs.require("operations-ledger")).thenReturn(manifest);
        when(releases.review(1L, "2026-10")).thenReturn(new LedgerReleaseVO.Review(
                "2026-10", List.of("2026-10"), List.of(),
                new LedgerReleaseVO(50L, "2026-10-v1", "2026-10", 0L,
                        List.of(new LedgerReleaseVO.Source("order_contribution", 10L, "v10", 18))),
                List.of(50L)));
        when(rows.aggregate(anyLong(), anyString(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenAnswer(invocation -> {
                    String field = invocation.getArgument(2);
                    BigDecimal sum = "净收入_元".equals(field) ? new BigDecimal("3031659.12")
                            : new BigDecimal("1390409.60");
                    return new LedgerAggregate(18, sum, 6L);
                });

        List<MetricResult> saved = service.compute(1L, "2026-10", 9L, "tester");

        assertThat(saved).hasSize(3);
        ArgumentCaptor<MetricResult> captor = ArgumentCaptor.forClass(MetricResult.class);
        verify(results, org.mockito.Mockito.times(3)).insert(captor.capture());
        MetricResult gm = captor.getAllValues().stream()
                .filter(r -> r.getMetricCode().equals("GM")).findFirst().orElseThrow();
        assertThat(gm.getValue()).isEqualByComparingTo("1641249.52");
        assertThat(gm.getStatus()).isEqualTo("COMPUTED");
        assertThat(gm.getFormulaSnapshot()).isEqualTo("metric(REV) - metric(COGS)");
        assertThat(gm.getDatasetVersionId()).isEqualTo(50L);
        verify(definitions).sync(1L, "operations-ledger", manifest);
    }

    @Test
    void missingInputWhenNoRows() {
        PackManifest manifest = new PackManifest("operations-ledger", "Ledger", "1.0.0", "1.0",
                "ACTIVE", List.of(), List.of(),
                List.of(metric("REV", "sum(order_contribution.净收入_元)")),
                List.of(), List.of(), List.of(), List.of(),
                List.of(new PackManifest.DatasetBinding("order_contribution", "订单贡献核算",
                        "order_contribution", "期间", null)));
        when(packs.require("operations-ledger")).thenReturn(manifest);
        when(releases.review(1L, "2026-10")).thenReturn(new LedgerReleaseVO.Review(
                "2026-10", List.of("2026-10"), List.of(),
                new LedgerReleaseVO(50L, "2026-10-v1", "2026-10", 0L,
                        List.of(new LedgerReleaseVO.Source("order_contribution", 10L, "v10", 0))),
                List.of(50L)));
        when(rows.aggregate(anyLong(), anyString(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn(new LedgerAggregate(0, BigDecimal.ZERO, 0L));

        List<MetricResult> saved = service.compute(1L, "2026-10", 9L, "tester");

        assertThat(saved).singleElement().satisfies(r -> {
            assertThat(r.getValue()).isNull();
            assertThat(r.getStatus()).isEqualTo("MISSING_INPUT");
        });
    }
}
