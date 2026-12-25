package com.buukle.agent.insight.module.metric;

import com.buukle.agent.insight.module.dataset.entity.Dataset;
import com.buukle.agent.insight.module.dataset.entity.DatasetRow;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.mapper.DatasetMapper;
import com.buukle.agent.insight.module.dataset.mapper.DatasetRowMapper;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.metric.entity.MetricGoal;
import com.buukle.agent.insight.module.metric.mapper.MetricGoalMapper;
import com.buukle.agent.insight.module.metric.service.MetricGoalSyncService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MetricGoalSyncServiceTest {

    private final DatasetMapper datasets = mock(DatasetMapper.class);
    private final DatasetVersionMapper versions = mock(DatasetVersionMapper.class);
    private final DatasetRowMapper rows = mock(DatasetRowMapper.class);
    private final MetricGoalMapper goals = mock(MetricGoalMapper.class);
    private final MetricGoalSyncService service =
            new MetricGoalSyncService(datasets, versions, rows, goals, new ObjectMapper());

    private void stubSource() {
        Dataset dataset = new Dataset();
        dataset.setId(1L);
        dataset.setEntity("monthly_goal");
        when(datasets.selectList(any())).thenReturn(List.of(dataset));
        DatasetVersion version = new DatasetVersion();
        version.setId(10L);
        version.setDatasetId(1L);
        version.setAsOf(LocalDate.of(2026, 10, 1));
        when(versions.selectOne(any())).thenReturn(version);
    }

    private static DatasetRow row(String json) {
        DatasetRow row = new DatasetRow();
        row.setData(json);
        return row;
    }

    @Test
    void approvesLedgerGoalsWithNormalizedDirection() {
        stubSource();
        when(rows.selectList(any())).thenReturn(List.of(
                row("{\"指标编码\":\"REV\",\"目标值\":\"3324491.10\",\"方向\":\"下限\",\"单位\":\"元\"}"),
                row("{\"指标编码\":\"AR_OVERDUE\",\"目标值\":\"1102264.80\",\"方向\":\"上限\"}")));
        when(goals.selectList(any())).thenReturn(List.of());
        when(goals.selectOne(any())).thenReturn(null);

        List<String> conflicts = service.sync(1L, "2026-10", 9L, "tester");

        assertThat(conflicts).isEmpty();
        ArgumentCaptor<MetricGoal> captor = ArgumentCaptor.forClass(MetricGoal.class);
        verify(goals, org.mockito.Mockito.times(2)).insert(captor.capture());
        assertThat(captor.getAllValues()).satisfiesExactly(
                g -> {
                    assertThat(g.getMetricCode()).isEqualTo("REV");
                    assertThat(g.getDirection()).isEqualTo(MetricGoalDirection.LOWER);
                    assertThat(g.getTargetValue()).isEqualByComparingTo("3324491.10");
                    assertThat(g.getStatus()).isEqualTo("APPROVED");
                    assertThat(g.getSource()).isEqualTo("月度目标");
                },
                g -> assertThat(g.getDirection()).isEqualTo(MetricGoalDirection.UPPER));
    }

    @Test
    void reportsConflictInsteadOfOverwritingAnotherApprovedSource() {
        stubSource();
        when(rows.selectList(any())).thenReturn(List.of(
                row("{\"指标编码\":\"REV\",\"目标值\":\"3324491.10\",\"方向\":\"下限\"}")));
        MetricGoal other = new MetricGoal();
        other.setMetricCode("REV");
        other.setSource("budget");
        other.setStatus("APPROVED");
        other.setTargetValue(new BigDecimal("999"));
        when(goals.selectList(any())).thenReturn(List.of(other));

        List<String> conflicts = service.sync(1L, "2026-10", 9L, "tester");

        assertThat(conflicts).containsExactly("REV");
        verify(goals, never()).insert(any(MetricGoal.class));
    }
}
