package com.buukle.agent.insight.pack;

import com.buukle.agent.insight.module.metric.service.MetricDefinitionService;
import com.buukle.agent.insight.module.object.service.ObjectTraceService;
import com.buukle.agent.insight.module.finding.service.RuleDefinitionService;
import com.buukle.agent.insight.pack.dto.PackBindDTO;
import com.buukle.agent.insight.pack.dto.PackBindingVO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Activates a pack for a tenant: binds the version and materializes its metadata. */
@Service
public class PackActivationService {

    private final PackRegistry packRegistry;
    private final PackBindingService bindingService;
    private final ObjectTraceService objectTraceService;
    private final MetricDefinitionService metricDefinitionService;
    private final RuleDefinitionService ruleDefinitionService;

    public PackActivationService(PackRegistry packRegistry, PackBindingService bindingService,
                                 ObjectTraceService objectTraceService,
                                 MetricDefinitionService metricDefinitionService,
                                 RuleDefinitionService ruleDefinitionService) {
        this.packRegistry = packRegistry;
        this.bindingService = bindingService;
        this.objectTraceService = objectTraceService;
        this.metricDefinitionService = metricDefinitionService;
        this.ruleDefinitionService = ruleDefinitionService;
    }

    @Transactional
    public PackBindingVO activate(Long tenantId, String packCode, PackBindDTO request,
                                  Long userId, String username) {
        PackManifest manifest = packRegistry.require(packCode);
        PackBindingVO binding = bindingService.bind(tenantId, packCode, request, userId, username);
        objectTraceService.syncTypes(tenantId, packCode, manifest);
        metricDefinitionService.sync(tenantId, packCode, manifest);
        ruleDefinitionService.sync(tenantId, packCode, manifest);
        return binding;
    }
}
