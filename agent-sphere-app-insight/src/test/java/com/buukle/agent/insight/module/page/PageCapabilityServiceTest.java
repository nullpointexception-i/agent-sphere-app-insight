package com.buukle.agent.insight.module.page;

import com.buukle.agent.insight.module.dataset.service.DatasetService;
import com.buukle.agent.insight.module.metric.service.MetricDefinitionService;
import com.buukle.agent.insight.module.object.service.ObjectTraceService;
import com.buukle.agent.insight.module.page.dto.PageCapabilityVO;
import com.buukle.agent.insight.module.page.service.PageCapabilityService;
import com.buukle.agent.insight.pack.PackManifest;
import com.buukle.agent.insight.pack.PackRegistry;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PageCapabilityServiceTest {

    private final PackRegistry registry = mock(PackRegistry.class);
    private final DatasetService datasetService = mock(DatasetService.class);
    private final MetricDefinitionService metricDefinitionService =
            mock(MetricDefinitionService.class);
    private final ObjectTraceService objectTraceService = mock(ObjectTraceService.class);
    private final PageCapabilityService service = new PageCapabilityService(
            registry, datasetService, metricDefinitionService, objectTraceService);

    @Test
    void reportsMissingDatasetCapability() {
        PackManifest.Page page = new PackManifest.Page("metrics", "main",
                List.of("dataset_version"), true);
        when(registry.require("manufacturing")).thenReturn(manifest(page));
        when(datasetService.latest(1L)).thenReturn(null);

        PageCapabilityVO state = service.state(1L, "manufacturing", "metrics");

        assertFalse(state.available());
        assertEquals(List.of("dataset_version"), state.missing());
        assertEquals("IMPORT_DATASET", state.nextAction());
    }

    private static PackManifest manifest(PackManifest.Page page) {
        return new PackManifest("manufacturing", "Manufacturing", "1.0.0",
                ">=1.0 <2.0", "ACTIVE", List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(page), List.of());
    }
}
