package com.buukle.agent.insight.module.page.service;

import com.buukle.agent.insight.module.dataset.service.DatasetService;
import com.buukle.agent.insight.module.metric.service.MetricDefinitionService;
import com.buukle.agent.insight.module.object.service.ObjectTraceService;
import com.buukle.agent.insight.module.page.dto.PageCapabilityVO;
import com.buukle.agent.insight.pack.PackManifest;
import com.buukle.agent.insight.pack.PackRegistry;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/** Resolves whether a pack page has the data it needs, without faking empty KPI values. */
@Service
public class PageCapabilityService {

    private static final String CAP_DATASET_VERSION = "dataset_version";
    private static final String CAP_METRIC_DEFINITIONS = "metric_definitions";
    private static final String CAP_OBJECT_TYPES = "object_types";
    private static final String NEXT_IMPORT = "IMPORT_DATASET";
    private static final String NEXT_SYNC = "SYNC_PACK";
    private static final String NEXT_BIND = "BIND_PACK";
    private static final String NEXT_DISABLED = "DISABLED";

    private final PackRegistry packRegistry;
    private final DatasetService datasetService;
    private final MetricDefinitionService metricDefinitionService;
    private final ObjectTraceService objectTraceService;

    public PageCapabilityService(PackRegistry packRegistry, DatasetService datasetService,
                                 MetricDefinitionService metricDefinitionService,
                                 ObjectTraceService objectTraceService) {
        this.packRegistry = packRegistry;
        this.datasetService = datasetService;
        this.metricDefinitionService = metricDefinitionService;
        this.objectTraceService = objectTraceService;
    }

    public PageCapabilityVO state(Long tenantId, String packCode, String pageKey) {
        PackManifest manifest = packRegistry.require(packCode);
        PackManifest.Page page = manifest.pages().stream()
                .filter(item -> item.key().equals(pageKey))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("unknown page: " + pageKey));
        List<String> missing = new ArrayList<>();
        if (!page.isEnabled()) {
            return new PageCapabilityVO(pageKey, false, packCode, page.requires(),
                    List.of(), NEXT_DISABLED);
        }
        for (String capability : page.requires()) {
            if (!satisfied(tenantId, packCode, capability)) {
                missing.add(capability);
            }
        }
        return new PageCapabilityVO(pageKey, missing.isEmpty(), packCode, page.requires(),
                List.copyOf(missing), nextAction(missing));
    }

    public List<PageCapabilityVO> all(Long tenantId, String packCode) {
        PackManifest manifest = packRegistry.require(packCode);
        return manifest.pages().stream()
                .map(page -> state(tenantId, packCode, page.key()))
                .toList();
    }

    private boolean satisfied(Long tenantId, String packCode, String capability) {
        return switch (capability) {
            case CAP_DATASET_VERSION -> datasetService.latest(tenantId) != null;
            case CAP_METRIC_DEFINITIONS ->
                    !metricDefinitionService.definitions(tenantId, packCode).isEmpty();
            case CAP_OBJECT_TYPES -> !objectTraceService.types(tenantId, packCode).isEmpty();
            default -> true;
        };
    }

    private static String nextAction(List<String> missing) {
        if (missing.isEmpty()) {
            return null;
        }
        if (missing.contains(CAP_DATASET_VERSION)) {
            return NEXT_IMPORT;
        }
        if (missing.contains(CAP_METRIC_DEFINITIONS)) {
            return NEXT_SYNC;
        }
        if (missing.contains(CAP_OBJECT_TYPES)) {
            return NEXT_BIND;
        }
        return NEXT_SYNC;
    }
}
