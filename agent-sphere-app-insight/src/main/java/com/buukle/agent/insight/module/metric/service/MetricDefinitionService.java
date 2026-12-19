package com.buukle.agent.insight.module.metric.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.metric.dto.MetricDefinitionCreateDTO;
import com.buukle.agent.insight.module.metric.entity.MetricDefinition;
import com.buukle.agent.insight.module.metric.mapper.MetricDefinitionMapper;
import com.buukle.agent.insight.pack.PackManifest;
import com.buukle.agent.insight.pack.PackRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/** Persists the metric definitions declared by an industry pack. */
@Service
public class MetricDefinitionService {

    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String KIND_REGISTERED = "REGISTERED";
    private static final String KIND_LEGACY = "LEGACY";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final MetricDefinitionMapper definitionMapper;
    private final PackRegistry packs;

    public MetricDefinitionService(MetricDefinitionMapper definitionMapper, PackRegistry packs) {
        this.definitionMapper = definitionMapper;
        this.packs = packs;
    }

    /** A tenant override must not silently change a registered dependency under the same result version. */
    void requirePackFormula(MetricDefinition definition) {
        var pack = packs.get(definition.getPackCode());
        if (pack == null || !STATUS_ACTIVE.equals(definition.getStatus())
                || !pack.version().equals(definition.getVersion())
                || pack.metrics().stream().noneMatch(item -> item.code().equals(definition.getMetricCode())
                        && Objects.equals(item.unit(), definition.getUnit())
                        && Objects.equals(item.formula(), definition.getFormula()))) {
            throw new IllegalArgumentException(
                    "metric conflicts with approved pack definition: " + definition.getMetricCode());
        }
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
                        .ne(MetricDefinition::getKind, KIND_LEGACY)
                        .eq(MetricDefinition::getStatus, STATUS_ACTIVE)
                        .eq(MetricDefinition::getDeleteFlag, false)
                        .orderByAsc(MetricDefinition::getMetricCode))
                .stream()
                .filter(definition -> !KIND_LEGACY.equalsIgnoreCase(definition.getKind())
                        && STATUS_ACTIVE.equalsIgnoreCase(definition.getStatus()))
                .toList();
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

    @Transactional
    public MetricDefinition create(Long tenantId, String packCode,
                                   MetricDefinitionCreateDTO request,
                                   Long userId, String username) {
        if (request == null || !StringUtils.hasText(request.code())
                || !StringUtils.hasText(request.name())
                || !StringUtils.hasText(request.formula())) {
            throw new IllegalArgumentException("code, name and formula are required");
        }
        String code = request.code().trim().toUpperCase();
        requireCurrentMetric(packCode, code);
        MetricDefinition existing = definitionMapper.selectOne(
                Wrappers.<MetricDefinition>lambdaQuery()
                        .eq(MetricDefinition::getTenantId, tenantId)
                        .eq(MetricDefinition::getPackCode, packCode)
                        .eq(MetricDefinition::getMetricCode, code)
                        .eq(MetricDefinition::getDeleteFlag, false)
                        .last("LIMIT 1"));
        if (existing != null) {
            throw new IllegalArgumentException("metric code already exists: " + code);
        }
        MetricDefinition definition = new MetricDefinition();
        definition.setTenantId(tenantId);
        definition.setPackCode(packCode);
        definition.setMetricCode(code);
        definition.setVersion("1.0.0");
        definition.setStatus("DRAFT");
        definition.setKind(KIND_REGISTERED);
        definition.setDeleteFlag(false);
        definition.setCreatedBy(userId);
        definition.setCreatedByName(username);
        definition.setCreatedAt(LocalDateTime.now());
        apply(definition, request);
        definitionMapper.insert(definition);
        return definition;
    }

    @Transactional
    public MetricDefinition update(Long tenantId, String packCode, Long id,
                                   MetricDefinitionCreateDTO request) {
        MetricDefinition definition = definitionMapper.selectOne(
                Wrappers.<MetricDefinition>lambdaQuery()
                        .eq(MetricDefinition::getId, id)
                        .eq(MetricDefinition::getTenantId, tenantId)
                        .eq(MetricDefinition::getPackCode, packCode)
                        .eq(MetricDefinition::getDeleteFlag, false));
        if (definition == null) {
            throw new IllegalArgumentException("metric definition not found");
        }
        requireCurrentMetric(packCode, definition.getMetricCode());
        apply(definition, request);
        definition.setUpdatedAt(LocalDateTime.now());
        definitionMapper.updateById(definition);
        return definition;
    }

    @Transactional
    public MetricDefinition publish(Long tenantId, String packCode, Long id) {
        MetricDefinition definition = definitionMapper.selectOne(
                Wrappers.<MetricDefinition>lambdaQuery()
                        .eq(MetricDefinition::getId, id)
                        .eq(MetricDefinition::getTenantId, tenantId)
                        .eq(MetricDefinition::getPackCode, packCode)
                        .eq(MetricDefinition::getDeleteFlag, false));
        if (definition == null) {
            throw new IllegalArgumentException("metric definition not found");
        }
        requireCurrentMetric(packCode, definition.getMetricCode());
        definition.setStatus(STATUS_ACTIVE);
        definition.setUpdatedAt(LocalDateTime.now());
        definitionMapper.updateById(definition);
        return definition;
    }

    private void requireCurrentMetric(String packCode, String metricCode) {
        PackManifest manifest = packs.get(packCode);
        boolean current = manifest != null && manifest.metrics().stream()
                .anyMatch(metric -> metricCode.equals(metric.code())
                        && !KIND_LEGACY.equalsIgnoreCase(metric.kind()));
        if (!current) {
            throw new IllegalArgumentException(
                    "legacy metric cannot be registered or edited: " + metricCode);
        }
    }

    private static void apply(MetricDefinition definition, MetricDefinitionCreateDTO request) {
        definition.setName(request.name().trim());
        definition.setUnit(request.unit());
        definition.setAggregation(request.aggregation());
        definition.setFormula(request.formula().trim());
        definition.setGrain(request.grain());
        definition.setTimeBasis(request.timeBasis());
        definition.setDepartment(request.department());
        definition.setDefinition(request.definition());
        definition.setLimitations(request.limitations());
        definition.setTags(writeTags(request.tags()));
    }

    private static String writeTags(List<String> tags) {
        try {
            return JSON.writeValueAsString(tags == null ? List.of() : tags);
        } catch (Exception e) {
            return "[]";
        }
    }
}
