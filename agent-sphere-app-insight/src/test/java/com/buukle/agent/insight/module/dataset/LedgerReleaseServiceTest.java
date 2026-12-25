package com.buukle.agent.insight.module.dataset;

import com.buukle.agent.insight.module.audit.service.AuditService;
import com.buukle.agent.insight.module.dataset.dto.LedgerReleaseVO;
import com.buukle.agent.insight.module.dataset.entity.Dataset;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.mapper.DatasetMapper;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.dataset.mapper.MonthlySourceMapper;
import com.buukle.agent.insight.module.dataset.service.LedgerReleaseService;
import com.buukle.agent.insight.module.job.service.JobService;
import com.buukle.agent.insight.module.metric.service.MetricGoalSyncService;
import com.buukle.agent.insight.pack.PackManifest;
import com.buukle.agent.insight.pack.PackRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LedgerReleaseServiceTest {

    private final DatasetMapper datasets = mock(DatasetMapper.class);
    private final DatasetVersionMapper versions = mock(DatasetVersionMapper.class);
    private final MonthlySourceMapper monthlySources = mock(MonthlySourceMapper.class);
    private final AuditService audit = mock(AuditService.class);
    private final PackRegistry packRegistry = mock(PackRegistry.class);
    private final MetricGoalSyncService goalSync = mock(MetricGoalSyncService.class);
    private final JobService jobService = mock(JobService.class);
    private final LedgerReleaseService service = new LedgerReleaseService(
            datasets, versions, monthlySources, audit, new ObjectMapper(), packRegistry, goalSync, jobService);

    private static Dataset dataset(long id, String entity) {
        Dataset dataset = new Dataset();
        dataset.setId(id);
        dataset.setEntity(entity);
        return dataset;
    }

    private static DatasetVersion version(long id, long datasetId, long rowCount) {
        DatasetVersion version = new DatasetVersion();
        version.setId(id);
        version.setDatasetId(datasetId);
        version.setAsOf(LocalDate.of(2026, 10, 1));
        version.setStatus("RELEASED");
        version.setRowCount(rowCount);
        version.setVersion("v" + id);
        return version;
    }

    @Test
    void publishesLatestVersionPerTableAndSyncsGoals() {
        PackManifest manifest = new PackManifest("operations-ledger", "Ledger", "1.0.0", "1.0",
                "ACTIVE", List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(
                new PackManifest.DatasetBinding("sales_order_detail", "销售订单明细", "sales_order_detail", "期间", null),
                new PackManifest.DatasetBinding("product", "产品档案", "product", "", null)));
        when(packRegistry.require("operations-ledger")).thenReturn(manifest);
        when(datasets.selectList(any())).thenReturn(List.of(dataset(1L, "sales_order_detail"), dataset(2L, "product")));
        when(datasets.selectById(1L)).thenReturn(dataset(1L, "sales_order_detail"));
        when(datasets.selectById(2L)).thenReturn(dataset(2L, "product"));
        DatasetVersion older = version(9L, 1L, 3);
        DatasetVersion latestSales = version(10L, 1L, 5);
        DatasetVersion product = version(20L, 2L, 1);
        when(versions.selectList(any())).thenReturn(List.of(older, latestSales, product), List.of());
        when(versions.selectById(10L)).thenReturn(latestSales);
        when(versions.selectById(20L)).thenReturn(product);

        LedgerReleaseVO release = service.publish(1L, "2026-10", 9L, "tester");

        assertThat(release.sources()).hasSize(2);
        assertThat(release.sources()).extracting(LedgerReleaseVO.Source::objectType)
                .containsExactly("product", "sales_order_detail");
        assertThat(release.baseVersionId()).isEqualTo(0L);
        verify(monthlySources).lockMonth(1L, LocalDate.of(2026, 10, 1));
        verify(goalSync).sync(1L, "2026-10", 9L, "tester");
        verify(versions).insert(any(DatasetVersion.class));
        assertThat(latestSales.getStatus()).isEqualTo("PUBLISHED");
        assertThat(product.getStatus()).isEqualTo("PUBLISHED");
    }
}
