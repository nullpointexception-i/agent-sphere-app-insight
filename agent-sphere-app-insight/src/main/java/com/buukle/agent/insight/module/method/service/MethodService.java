package com.buukle.agent.insight.module.method.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.action.service.ActionService;
import com.buukle.agent.insight.module.dataset.dto.QualityCheckVO;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.entity.FieldMapping;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.dataset.mapper.FieldMappingMapper;
import com.buukle.agent.insight.module.dataset.service.QualityCheckService;
import com.buukle.agent.insight.module.finding.service.FindingService;
import com.buukle.agent.insight.module.method.dto.MethodCreateDTO;
import com.buukle.agent.insight.module.method.dto.MethodRunVO;
import com.buukle.agent.insight.module.method.dto.MethodVO;
import com.buukle.agent.insight.module.method.entity.AnalysisMethod;
import com.buukle.agent.insight.module.method.mapper.AnalysisMethodMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Manages reusable analysis methods and checks whether their inputs are ready. */
@Service
public class MethodService {

    public static final String STATUS_DRAFT = "DRAFT";
    public static final String STATUS_PUBLISHED = "PUBLISHED";
    private static final List<String> REQUIRED_FIELDS = List.of(
            "net_revenue", "gross_profit", "receivable_amount", "delivered", "on_time");
    private static final String GAP_MAPPING = "MAPPING_MISSING:";
    private static final String GAP_NO_FINDINGS = "NO_FINDINGS";
    private static final String GAP_QUALITY_WARN = "QUALITY_WARN";
    private static final String GAP_NO_ACTIONS = "NO_ACTIONS";
    private static final String STEP_READY = "READY";
    private static final String STEP_PARTIAL = "PARTIAL";
    private static final int LIST_LIMIT = 100;

    private final AnalysisMethodMapper methodMapper;
    private final DatasetVersionMapper datasetVersionMapper;
    private final FieldMappingMapper fieldMappingMapper;
    private final FindingService findingService;
    private final QualityCheckService qualityCheckService;
    private final ActionService actionService;
    private final ObjectMapper objectMapper;

    public MethodService(AnalysisMethodMapper methodMapper,
                         DatasetVersionMapper datasetVersionMapper,
                         FieldMappingMapper fieldMappingMapper,
                         FindingService findingService,
                         QualityCheckService qualityCheckService,
                         ActionService actionService,
                         ObjectMapper objectMapper) {
        this.methodMapper = methodMapper;
        this.datasetVersionMapper = datasetVersionMapper;
        this.fieldMappingMapper = fieldMappingMapper;
        this.findingService = findingService;
        this.qualityCheckService = qualityCheckService;
        this.actionService = actionService;
        this.objectMapper = objectMapper;
    }

    public List<MethodVO> list(Long tenantId, String keyword) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        return methodMapper.selectList(Wrappers.<AnalysisMethod>lambdaQuery()
                        .eq(AnalysisMethod::getTenantId, tenantId)
                        .eq(AnalysisMethod::getDeleteFlag, false)
                        .like(StringUtils.hasText(keyword), AnalysisMethod::getName,
                                keyword == null ? null : keyword.trim())
                        .orderByDesc(AnalysisMethod::getId)
                        .last("LIMIT " + LIST_LIMIT))
                .stream()
                .map(this::toVO)
                .toList();
    }

    @Transactional
    public MethodVO create(MethodCreateDTO request, Long tenantId, Long userId, String username) {
        if (request == null || !StringUtils.hasText(request.name()) || tenantId == null) {
            throw new IllegalArgumentException("name and tenant are required");
        }
        AnalysisMethod method = new AnalysisMethod();
        method.setTenantId(tenantId);
        method.setName(request.name().trim());
        method.setCategory(request.category());
        method.setDescription(request.description());
        method.setSteps(writeSteps(request.steps()));
        method.setApplicableScope(request.applicableScope());
        method.setEvidenceRequirements(request.evidenceRequirements());
        method.setStatus(STATUS_DRAFT);
        method.setVersion(1);
        method.setCreatedBy(userId);
        method.setCreatedByName(username);
        method.setCreatedAt(LocalDateTime.now());
        methodMapper.insert(method);
        return toVO(method);
    }

    @Transactional
    public MethodVO update(Long id, MethodCreateDTO request, Long tenantId) {
        AnalysisMethod method = require(id, tenantId);
        if (request == null || !StringUtils.hasText(request.name())) {
            throw new IllegalArgumentException("name is required");
        }
        method.setName(request.name().trim());
        method.setCategory(request.category());
        method.setDescription(request.description());
        method.setSteps(writeSteps(request.steps()));
        method.setApplicableScope(request.applicableScope());
        method.setEvidenceRequirements(request.evidenceRequirements());
        method.setVersion(method.getVersion() == null ? 2 : method.getVersion() + 1);
        method.setStatus(STATUS_DRAFT);
        method.setUpdatedAt(LocalDateTime.now());
        methodMapper.updateById(method);
        return toVO(method);
    }

    @Transactional
    public MethodVO publish(Long id, Long tenantId) {
        AnalysisMethod method = require(id, tenantId);
        method.setStatus(STATUS_PUBLISHED);
        method.setUpdatedAt(LocalDateTime.now());
        methodMapper.updateById(method);
        return toVO(method);
    }

    /** Applies a method and reports which inputs are ready or missing. */
    public MethodRunVO run(Long id, Long datasetVersionId, Long tenantId) {
        AnalysisMethod method = require(id, tenantId);
        DatasetVersion version = datasetVersionMapper.selectOne(
                Wrappers.<DatasetVersion>lambdaQuery()
                        .eq(DatasetVersion::getId, datasetVersionId)
                        .eq(DatasetVersion::getTenantId, tenantId)
                        .eq(DatasetVersion::getDeleteFlag, false));
        if (version == null) {
            throw new IllegalArgumentException("dataset version not found");
        }
        Set<String> gaps = new LinkedHashSet<>();
        Set<String> mapped = new LinkedHashSet<>();
        for (FieldMapping mapping : fieldMappingMapper.selectList(
                Wrappers.<FieldMapping>lambdaQuery()
                        .eq(FieldMapping::getDatasetVersionId, datasetVersionId)
                        .eq(FieldMapping::getTenantId, tenantId)
                        .eq(FieldMapping::getDeleteFlag, false))) {
            mapped.add(mapping.getSemanticField());
        }
        for (String field : REQUIRED_FIELDS) {
            if (!mapped.contains(field)) {
                gaps.add(GAP_MAPPING + field);
            }
        }
        if (findingService.findings(datasetVersionId, tenantId).isEmpty()) {
            gaps.add(GAP_NO_FINDINGS);
        }
        List<QualityCheckVO> checks = qualityCheckService.latest(datasetVersionId, tenantId);
        if (checks.stream().anyMatch(check -> "WARN".equalsIgnoreCase(check.status()))) {
            gaps.add(GAP_QUALITY_WARN);
        }
        boolean hasActions = actionService.list(tenantId, null).stream()
                .anyMatch(action -> datasetVersionId.equals(action.datasetVersionId()));
        if (!hasActions) {
            gaps.add(GAP_NO_ACTIONS);
        }

        List<String> steps = steps(method);
        List<MethodRunVO.StepResult> results = new ArrayList<>();
        for (int index = 0; index < steps.size(); index++) {
            boolean first = index == 0;
            String status = gaps.isEmpty() || first ? STEP_READY : STEP_PARTIAL;
            String note = gaps.isEmpty() || first ? null : gaps.iterator().next();
            results.add(new MethodRunVO.StepResult(index + 1, steps.get(index), status, note));
        }
        return new MethodRunVO(method.getId(), method.getName(), method.getVersion(),
                datasetVersionId, results, new ArrayList<>(gaps));
    }

    private AnalysisMethod require(Long id, Long tenantId) {
        if (id == null || tenantId == null) {
            throw new IllegalArgumentException("id and tenant are required");
        }
        AnalysisMethod method = methodMapper.selectOne(Wrappers.<AnalysisMethod>lambdaQuery()
                .eq(AnalysisMethod::getId, id)
                .eq(AnalysisMethod::getTenantId, tenantId)
                .eq(AnalysisMethod::getDeleteFlag, false));
        if (method == null) {
            throw new IllegalArgumentException("analysis method not found");
        }
        return method;
    }

    private String writeSteps(List<String> steps) {
        try {
            List<String> normalized = steps == null ? List.of()
                    : steps.stream().filter(StringUtils::hasText).map(String::trim).toList();
            return objectMapper.writeValueAsString(normalized);
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to serialize method steps");
        }
    }

    private List<String> steps(AnalysisMethod method) {
        if (!StringUtils.hasText(method.getSteps())) {
            return List.of();
        }
        try {
            return objectMapper.readValue(method.getSteps(), new TypeReference<List<String>>() {
            });
        } catch (Exception e) {
            return List.of();
        }
    }

    private MethodVO toVO(AnalysisMethod method) {
        return new MethodVO(method.getId(), method.getName(), method.getCategory(),
                method.getDescription(), steps(method), method.getApplicableScope(),
                method.getEvidenceRequirements(), method.getStatus(), method.getVersion(),
                method.getCreatedByName(), method.getCreatedAt());
    }
}
