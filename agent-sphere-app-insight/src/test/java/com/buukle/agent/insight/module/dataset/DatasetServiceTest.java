package com.buukle.agent.insight.module.dataset;

import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.mapper.DatasetMapper;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.dataset.service.DatasetService;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DatasetServiceTest {

    private final DatasetMapper datasetMapper = mock(DatasetMapper.class);
    private final DatasetVersionMapper versionMapper = mock(DatasetVersionMapper.class);
    private final DatasetService service = new DatasetService(datasetMapper, versionMapper,
            mock(com.buukle.agent.insight.module.dataset.service.MonthlyReleaseService.class));

    @Test
    void ambiguousLegacyMonthsHaveNoImplicitChoiceRegardlessOfRowCount() {
        when(versionMapper.selectList(any())).thenReturn(List.of(
                version(1L, "2026-10-31", 100L),
                version(2L, "2026-10-31", 432L),
                version(3L, "2026-09-30", 200L)));

        var periods = service.periods(1L);

        assertEquals(List.of("2026-10", "2026-09"), periods.periods());
        assertEquals("2026-10", periods.latest());
        org.junit.jupiter.api.Assertions.assertNull(periods.items().get(0).datasetVersionId());
        assertEquals(2, periods.items().get(0).datasetCount());
        org.junit.jupiter.api.Assertions.assertNull(periods.items().get(0).rowCount());
        assertEquals(3L, periods.items().get(1).datasetVersionId());
    }

    @Test
    void exposesEveryPublishedChoiceForAMonthInsteadOfOnlyTheLargestSheet() {
        when(versionMapper.selectList(any())).thenReturn(List.of(
                version(10L, "2026-10-15", 100L),
                version(11L, "2026-10-31", 50L),
                version(12L, "2026-09-30", 200L)));

        var october = service.periods(1L).items().getFirst();
        assertEquals(List.of("v10", "v11"), october.versions().stream()
                .map(choice -> choice.version()).sorted().toList());
        assertEquals(LocalDate.of(2026, 10, 31), october.versions().stream()
                .filter(choice -> choice.id().equals(11L)).findFirst().orElseThrow().asOf());
    }

    private static DatasetVersion version(Long id, String asOf, Long rowCount) {
        DatasetVersion version = new DatasetVersion();
        version.setId(id);
        version.setTenantId(1L);
        version.setAsOf(LocalDate.parse(asOf));
        version.setRowCount(rowCount);
        version.setVersion("v" + id);
        return version;
    }
}
