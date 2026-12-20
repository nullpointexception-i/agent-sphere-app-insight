package com.buukle.agent.insight.module.dataset.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.dataset.dto.FieldMappingVO;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.entity.FieldMapping;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.dataset.mapper.FieldMappingMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** Manages semantic-to-physical field mappings for a dataset version. */
@Service
public class FieldMappingService {

    private static final Pattern SEMANTIC_FIELD = Pattern.compile("^[a-zA-Z][a-zA-Z0-9_]{0,127}$");
    private static final String DEFAULT_DATA_TYPE = "TEXT";
    private static final String ENTITY_UPLOAD = "upload";
    private static final int MAX_LABEL_LENGTH = 256;

    private final FieldMappingMapper fieldMappingMapper;
    private final DatasetVersionMapper datasetVersionMapper;

    public FieldMappingService(FieldMappingMapper fieldMappingMapper,
                               DatasetVersionMapper datasetVersionMapper) {
        this.fieldMappingMapper = fieldMappingMapper;
        this.datasetVersionMapper = datasetVersionMapper;
    }

    public List<FieldMappingVO> list(Long datasetVersionId, Long tenantId) {
        requireVersion(datasetVersionId, tenantId, false);
        return fieldMappingMapper.selectList(Wrappers.<FieldMapping>lambdaQuery()
                        .eq(FieldMapping::getDatasetVersionId, datasetVersionId)
                        .eq(FieldMapping::getTenantId, tenantId)
                        .eq(FieldMapping::getDeleteFlag, false)
                        .orderByAsc(FieldMapping::getId))
                .stream()
                .map(mapping -> new FieldMappingVO(mapping.getSemanticField(),
                        mapping.getPhysicalColumn(), mapping.getLabel(),
                        mapping.getDataType(), mapping.getUnit(),
                        Boolean.TRUE.equals(mapping.getPii())))
                .toList();
    }

    @Transactional
    public void replace(Long datasetVersionId, Long tenantId, List<FieldMappingVO> mappings) {
        var version = requireVersion(datasetVersionId, tenantId, true);
        if (DatasetService.STATUS_PUBLISHED.equals(version.getStatus())
                && datasetVersionMapper.containsBusinessTable(List.of(datasetVersionId), tenantId)) {
            throw new IllegalArgumentException("published business mappings are immutable; import a replacement");
        }
        List<FieldMappingVO> safe = mappings == null ? List.of() : mappings;
        Set<String> semanticFields = new HashSet<>();
        for (FieldMappingVO mapping : safe) {
            validate(mapping);
            if (!semanticFields.add(mapping.semanticField())) {
                throw new IllegalArgumentException("duplicate semantic field: " + mapping.semanticField());
            }
        }
        fieldMappingMapper.update(null, Wrappers.<FieldMapping>lambdaUpdate()
                .set(FieldMapping::getDeleteFlag, true)
                .eq(FieldMapping::getDatasetVersionId, datasetVersionId)
                .eq(FieldMapping::getTenantId, tenantId)
                .eq(FieldMapping::getDeleteFlag, false));
        if (safe.isEmpty()) {
            return;
        }
        List<FieldMapping> rows = new ArrayList<>();
        for (FieldMappingVO mapping : safe) {
            FieldMapping row = new FieldMapping();
            row.setTenantId(tenantId);
            row.setDatasetVersionId(datasetVersionId);
            row.setEntity(ENTITY_UPLOAD);
            row.setSemanticField(mapping.semanticField().trim());
            row.setPhysicalColumn(mapping.physicalColumn().trim());
            row.setLabel(labelOf(mapping));
            row.setDataType(StringUtils.hasText(mapping.dataType())
                    ? mapping.dataType().trim().toUpperCase() : DEFAULT_DATA_TYPE);
            row.setUnit(mapping.unit());
            row.setPii(mapping.pii());
            rows.add(row);
        }
        fieldMappingMapper.insertBatch(rows);
    }

    private static void validate(FieldMappingVO mapping) {
        if (mapping == null || !StringUtils.hasText(mapping.semanticField())) {
            throw new IllegalArgumentException("semanticField is required");
        }
        if (!SEMANTIC_FIELD.matcher(mapping.semanticField().trim()).matches()) {
            throw new IllegalArgumentException("invalid semantic field: " + mapping.semanticField());
        }
        if (!StringUtils.hasText(mapping.physicalColumn())) {
            throw new IllegalArgumentException("physicalColumn is required");
        }
    }

    private static String labelOf(FieldMappingVO mapping) {
        String label = StringUtils.hasText(mapping.label())
                ? mapping.label().trim() : mapping.physicalColumn().trim();
        return label.length() <= MAX_LABEL_LENGTH ? label : label.substring(0, MAX_LABEL_LENGTH);
    }

    private DatasetVersion requireVersion(Long datasetVersionId, Long tenantId, boolean lock) {
        if (datasetVersionId == null || tenantId == null) {
            throw new IllegalArgumentException("datasetVersionId and tenant are required");
        }
        DatasetVersion version = datasetVersionMapper.selectOne(Wrappers.<DatasetVersion>lambdaQuery()
                .eq(DatasetVersion::getId, datasetVersionId)
                .eq(DatasetVersion::getTenantId, tenantId)
                .eq(DatasetVersion::getDeleteFlag, false).last(lock, "FOR UPDATE"));
        if (version == null) {
            throw new IllegalArgumentException("dataset version not found");
        }
        return version;
    }
}
