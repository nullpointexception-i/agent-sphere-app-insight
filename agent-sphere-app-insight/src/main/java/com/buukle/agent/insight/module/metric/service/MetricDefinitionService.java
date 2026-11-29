package com.buukle.agent.insight.module.metric.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.metric.entity.MetricDefinition;
import com.buukle.agent.insight.module.metric.mapper.MetricDefinitionMapper;
import com.buukle.agent.insight.pack.PackManifest;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/** Persists the metric definitions declared by an industry pack. */
@Service
public class MetricDefinitionService {

    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String KIND_REGISTERED = "REGISTERED";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final MetricDefinitionMapper definitionMapper;

    public MetricDefinitionService(MetricDefinitionMapper definitionMapper) {
        this.definitionMapper = definitionMapper;
    }

    @Transactional
    public void sync(Long tenantId, String packCode, PackManifest manifest) {
        if (tenantId == null || !StringUtils.hasText(packCode) || manifest == null) {
            throw new IllegalArgumentException("tenant, packCode and manifest are required");
        }
        LocalDateTime now = LocalDateTime.now();
        for (PackManifest.Metric declared : manifest.metrics()) {
            MetricDefinition definition = definitionMapper.selectOne(
                    Wrappers.<MetricDefinition>lambdaQuery()
                            .eq(MetricDefinition::getTenantId, tenantId)
                            .eq(MetricDefinition::getPackCode, packCode)
                            .eq(MetricDefinition::getMetricCode, declared.code())
                            .eq(MetricDefinition::getVersion, manifest.version())
                            .eq(MetricDefinition::getDeleteFlag, false)
                            .last("LIMIT 1"));
            if (definition == null) {
                definition = new MetricDefinition();
                definition.setTenantId(tenantId);
                definition.setPackCode(packCode);
                definition.setMetricCode(declared.code());
                definition.setVersion(manifest.version());
                definition.setCreatedAt(now);
            }
            definition.setName(declared.name());
            definition.setUnit(declared.unit());
            definition.setAggregation(declared.aggregation());
            definition.setFormula(declared.formula());
            definition.setGrain(declared.grain());
            definition.setTimeBasis(declared.timeBasis());
            definition.setKind(StringUtils.hasText(declared.kind())
                    ? declared.kind() : KIND_REGISTERED);
            definition.setDepartment(declared.department());
            definition.setDefinition(declared.definition());
            definition.setLimitations(declared.limitations());
            definition.setTags(writeTags(declared.tags()));
            definition.setStatus(STATUS_ACTIVE);
            definition.setDeleteFlag(false);
            definition.setUpdatedAt(now);
            if (definition.getId() == null) {
                definitionMapper.insert(definition);
            } else {
                definitionMapper.updateById(definition);
            }
        }
    }

    public List<MetricDefinition> definitions(Long tenantId, String packCode) {
        if (tenantId == null || !StringUtils.hasText(packCode)) {
            throw new IllegalArgumentException("tenant and packCode are required");
        }
        return definitionMapper.selectList(Wrappers.<MetricDefinition>lambdaQuery()
                .eq(MetricDefinition::getTenantId, tenantId)
                .eq(MetricDefinition::getPackCode, packCode)
                .eq(MetricDefinition::getDeleteFlag, false)
                .orderByAsc(MetricDefinition::getMetricCode));
    }

    public MetricDefinition require(Long tenantId, String packCode, String metricCode,
                                    String version) {
        MetricDefinition definition = definitionMapper.selectOne(
                Wrappers.<MetricDefinition>lambdaQuery()
                        .eq(MetricDefinition::getTenantId, tenantId)
                        .eq(MetricDefinition::getPackCode, packCode)
                        .eq(MetricDefinition::getMetricCode, metricCode)
                        .eq(StringUtils.hasText(version), MetricDefinition::getVersion, version)
                        .eq(MetricDefinition::getDeleteFlag, false)
                        .orderByDesc(MetricDefinition::getId)
                        .last("LIMIT 1"));
        if (definition == null) {
            throw new IllegalArgumentException("metric definition not found: " + metricCode);
        }
        return definition;
    }

    private static String writeTags(List<String> tags) {
        try {
            return JSON.writeValueAsString(tags == null ? List.of() : tags);
        } catch (Exception e) {
            return "[]";
        }
    }
}
