package com.buukle.agent.insight.module.report;

import com.buukle.agent.insight.module.action.service.ActionService;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.finding.service.FindingService;
import com.buukle.agent.insight.module.knowledge.service.KnowledgeService;
import com.buukle.agent.insight.module.metric.service.MetricQueryService;
import com.buukle.agent.insight.module.report.dto.ReportCompareVO;
import com.buukle.agent.insight.module.report.entity.Report;
import com.buukle.agent.insight.module.report.mapper.ReportMapper;
import com.buukle.agent.insight.module.report.service.ReportService;
import com.buukle.agent.insight.module.report.service.ReportTemplateService;
import com.buukle.agent.insight.pack.PackBindingService;
import com.buukle.agent.insight.pack.PackRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ReportServiceTest {

    private final ReportMapper reportMapper = mock(ReportMapper.class);
    private final ReportService service = new ReportService(reportMapper,
            mock(DatasetVersionMapper.class), mock(MetricQueryService.class),
            mock(FindingService.class), mock(ActionService.class),
            mock(ReportTemplateService.class), mock(PackBindingService.class),
            mock(PackRegistry.class), mock(KnowledgeService.class), new ObjectMapper());

    @Test
    void comparesMetricSnapshots() {
        Report base = report(1L, "2026-09",
                "{\"datasetVersion\":\"v1\",\"template\":{\"name\":\"Monthly\",\"version\":1},"
                        + "\"metrics\":[{\"code\":\"REV\",\"value\":100}],\"findings\":[{}]}");
        Report target = report(2L, "2026-10",
                "{\"datasetVersion\":\"v1\",\"template\":{\"name\":\"Monthly\",\"version\":2},"
                        + "\"metrics\":[{\"code\":\"REV\",\"value\":150}],\"findings\":[]}");
        when(reportMapper.selectOne(any())).thenReturn(target, base);

        ReportCompareVO compare = service.compare(2L, 1L, 1L);

        assertEquals(1, compare.metrics().size());
        assertEquals("REV", compare.metrics().get(0).code());
        assertEquals(0, compare.metrics().get(0).base().compareTo(java.math.BigDecimal.valueOf(100)));
        assertEquals(0, compare.metrics().get(0).target().compareTo(java.math.BigDecimal.valueOf(150)));
        assertEquals(0, compare.metrics().get(0).delta().compareTo(java.math.BigDecimal.valueOf(50)));
        assertEquals(1, compare.baseFindingCount());
        assertEquals(0, compare.targetFindingCount());
    }

    @Test
    void listsReportsWhenDatasetVersionIsMissing() {
        Report report = report(3L, "2026-10", "{}");
        when(reportMapper.selectList(any())).thenReturn(List.of(report));

        var reports = service.list(1L, null);

        assertEquals(1, reports.size());
        assertNull(reports.get(0).datasetVersion());
    }

    private static Report report(Long id, String period, String body) {
        Report report = new Report();
        report.setId(id);
        report.setTenantId(1L);
        report.setPeriod(period);
        report.setJsonBody(body);
        return report;
    }
}
