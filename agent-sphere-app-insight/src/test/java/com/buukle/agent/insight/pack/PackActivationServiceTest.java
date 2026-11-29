package com.buukle.agent.insight.pack;

import com.buukle.agent.insight.module.metric.service.MetricDefinitionService;
import com.buukle.agent.insight.module.object.service.ObjectTraceService;
import com.buukle.agent.insight.module.finding.service.RuleDefinitionService;
import com.buukle.agent.insight.pack.dto.PackBindDTO;
import com.buukle.agent.insight.pack.dto.PackBindingVO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PackActivationServiceTest {

    private final PackRegistry registry = mock(PackRegistry.class);
    private final PackBindingService bindingService = mock(PackBindingService.class);
    private final ObjectTraceService objectTraceService = mock(ObjectTraceService.class);
    private final MetricDefinitionService metricDefinitionService =
            mock(MetricDefinitionService.class);
    private final RuleDefinitionService ruleDefinitionService = mock(RuleDefinitionService.class);
    private final PackActivationService service = new PackActivationService(
            registry, bindingService, objectTraceService, metricDefinitionService,
            ruleDefinitionService);

    @Test
    void materializesPackMetadataAfterBinding() {
        PackManifest manifest = new PackManifest("manufacturing", "Manufacturing",
                "1.0.0", ">=1.0 <2.0", "ACTIVE", List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of());
        when(registry.require("manufacturing")).thenReturn(manifest);
        when(bindingService.bind(any(), any(), any(), any(), any()))
                .thenReturn(new PackBindingVO(1L, 1L, "manufacturing", "1.0.0",
                        "ACTIVE", java.util.Collections.emptyMap(), null, null));

        service.activate(1L, "manufacturing", new PackBindDTO(null, null), 9L, "tester");

        verify(objectTraceService).syncTypes(1L, "manufacturing", manifest);
        verify(metricDefinitionService).sync(1L, "manufacturing", manifest);
        verify(ruleDefinitionService).sync(1L, "manufacturing", manifest);
    }
}
