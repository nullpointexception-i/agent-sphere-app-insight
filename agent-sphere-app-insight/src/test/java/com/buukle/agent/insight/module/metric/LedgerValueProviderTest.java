package com.buukle.agent.insight.module.metric;

import com.buukle.agent.insight.module.dataset.dto.LedgerAggregate;
import com.buukle.agent.insight.module.dataset.mapper.LedgerJoinMapper;
import com.buukle.agent.insight.module.dataset.mapper.LedgerRowMapper;
import com.buukle.agent.insight.module.metric.dto.MetricGoalVO;
import com.buukle.agent.insight.module.metric.service.LedgerValueProvider;
import com.buukle.agent.insight.module.metric.service.MetricGoalService;
import com.buukle.agent.insight.pack.PackManifest;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LedgerValueProviderTest {

    private final LedgerRowMapper rows = mock(LedgerRowMapper.class);
    private final LedgerJoinMapper join = mock(LedgerJoinMapper.class);
    private final MetricGoalService goals = mock(MetricGoalService.class);
    private final LedgerFilterRegistry filters = mock(LedgerFilterRegistry.class);

    private LedgerValueProvider provider(String period) {
        PackManifest manifest = new PackManifest("operations-ledger", "Ledger", "1.0.0", "1.0",
                "ACTIVE", List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(new PackManifest.DatasetBinding(
                "order_contribution", "订单贡献核算", "order_contribution", "期间", null)));
        return new LedgerValueProvider(1L, period, manifest, filters, rows, join, goals, new HashMap<>());
    }

    @Test
    void sumIsNullWhenNoRowsButZeroWhenRowsExist() {
        when(rows.aggregate(anyLong(), anyString(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn(new LedgerAggregate(0, BigDecimal.ZERO, 0L))
                .thenReturn(new LedgerAggregate(3, BigDecimal.ZERO, 0L));
        LedgerValueProvider p = provider("2026-10");
        assertThat(p.ledgerSum("order_contribution", "净收入_元", null, null)).isNull();
        assertThat(p.ledgerSum("order_contribution", "净收入_元", null, null)).isEqualByComparingTo("0");
    }

    @Test
    void distinctCountReadsAggregate() {
        when(rows.aggregate(anyLong(), anyString(), anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn(new LedgerAggregate(18, BigDecimal.ZERO, 6L));
        assertThat(provider("2026-10").ledgerCount("order_contribution", "产品编码", null, null, true))
                .isEqualByComparingTo("6");
    }

    @Test
    void openingInventoryIsZeroInFirstCoveredMonth() {
        assertThat(provider("2026-06").ledgerOpening("order_contribution", "结存金额_元", null))
                .isEqualByComparingTo("0");
    }

    @Test
    void dueLineOtifComputesRatioAndNullWhenNoDueLines() {
        when(join.dueLineOtif(1L, "2026-10"))
                .thenReturn(new LedgerAggregate(18, new BigDecimal("15"), 0L))
                .thenReturn(new LedgerAggregate(0, BigDecimal.ZERO, 0L));
        LedgerValueProvider p = provider("2026-10");
        assertThat(p.ledgerDueLineOtif()).isEqualByComparingTo("0.833333");
        assertThat(p.ledgerDueLineOtif()).isNull();
    }

    @Test
    void conflictingApprovedTargetsResolveToNull() {
        when(goals.approved(1L, "REV", "2026-10")).thenReturn(List.of(
                new MetricGoalVO(1L, "REV", "2026-10", null, new BigDecimal("100"), "元", "a", null, "APPROVED", null),
                new MetricGoalVO(2L, "REV", "2026-10", null, new BigDecimal("200"), "元", "b", null, "APPROVED", null)));
        assertThat(provider("2026-10").target("REV")).isNull();
    }
}
