package com.buukle.agent.insight.module.dataset.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.dataset.dto.QualityCheckVO;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.entity.FieldMapping;
import com.buukle.agent.insight.module.dataset.entity.QualityCheck;
import com.buukle.agent.insight.module.dataset.mapper.DatasetRowMapper;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.dataset.mapper.FieldMappingMapper;
import com.buukle.agent.insight.module.dataset.mapper.QualityCheckMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Runs lightweight data quality checks over imported dataset rows. */
@Service
public class QualityCheckService {

    private static final String STATUS_PASS = "PASS";
    private static final String STATUS_WARN = "WARN";
    private static final String CHECK_ROW_COUNT = "ROW_COUNT";
    private static final String CHECK_NULL_RATIO = "NULL_RATIO";
    private static final String CHECK_DUPLICATE_KEY = "DUPLICATE_KEY";
    private static final String SEMANTIC_ORDER_LINE = "order_line";
    private static final double MAX_BLANK_RATIO = 0.2;

    private final DatasetVersionMapper datasetVersionMapper;
    private final FieldMappingMapper fieldMappingMapper;
    private final DatasetRowMapper datasetRowMapper;
    private final QualityCheckMapper qualityCheckMapper;
    private final ObjectMapper objectMapper;

    public QualityCheckService(DatasetVersionMapper datasetVersionMapper,
                               FieldMappingMapper fieldMappingMapper,
                               DatasetRowMapper datasetRowMapper,
                               QualityCheckMapper qualityCheckMapper,
                               ObjectMapper objectMapper) {
        this.datasetVersionMapper = datasetVersionMapper;
        this.fieldMappingMapper = fieldMappingMapper;
        this.datasetRowMapper = datasetRowMapper;
        this.qualityCheckMapper = qualityCheckMapper;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public List<QualityCheckVO> run(Long datasetVersionId, Long tenantId) {
        requireVersion(datasetVersionId, tenantId);
        long total = datasetRowMapper.countRows(datasetVersionId);
        List<QualityCheck> checks = new ArrayList<>();
        checks.add(check(CHECK_ROW_COUNT, STATUS_PASS,
                detail(Map.of("total", total))));

        List<FieldMapping> mappings = fieldMappingMapper.selectList(
                Wrappers.<FieldMapping>lambdaQuery()
                        .eq(FieldMapping::getDatasetVersionId, datasetVersionId)
                        .eq(FieldMapping::getTenantId, tenantId)
                        .eq(FieldMapping::getDeleteFlag, false));
        for (FieldMapping mapping : mappings) {
            long blank = datasetRowMapper.countBlank(
                    datasetVersionId, mapping.getPhysicalColumn());
            double ratio = total == 0 ? 0 : (double) blank / total;
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("field", mapping.getSemanticField());
            detail.put("physicalColumn", mapping.getPhysicalColumn());
            detail.put("blank", blank);
            detail.put("total", total);
            detail.put("ratio", ratio);
            checks.add(check(CHECK_NULL_RATIO,
                    ratio > MAX_BLANK_RATIO ? STATUS_WARN : STATUS_PASS,
                    detail(detail)));
        }

        mappings.stream()
                .filter(item -> SEMANTIC_ORDER_LINE.equals(item.getSemanticField()))
                .findFirst()
                .ifPresent(mapping -> {
                    long duplicated = datasetRowMapper.countDuplicateKeys(
                            datasetVersionId, mapping.getPhysicalColumn());
                    checks.add(check(CHECK_DUPLICATE_KEY,
                            duplicated > 0 ? STATUS_WARN : STATUS_PASS,
                            detail(Map.of("field", mapping.getSemanticField(),
                                    "duplicatedRows", duplicated))));
                });

        qualityCheckMapper.update(null, Wrappers.<QualityCheck>lambdaUpdate()
                .set(QualityCheck::getDeleteFlag, true)
                .eq(QualityCheck::getDatasetVersionId, datasetVersionId)
                .eq(QualityCheck::getTenantId, tenantId)
                .eq(QualityCheck::getDeleteFlag, false));
        LocalDateTime now = LocalDateTime.now();
        for (QualityCheck item : checks) {
            item.setTenantId(tenantId);
            item.setDatasetVersionId(datasetVersionId);
            item.setCreatedAt(now);
            qualityCheckMapper.insert(item);
        }
        return checks.stream()
                .map(item -> new QualityCheckVO(item.getCheckType(), item.getStatus(), item.getDetail()))
                .toList();
    }

    public List<QualityCheckVO> latest(Long datasetVersionId, Long tenantId) {
        requireVersion(datasetVersionId, tenantId);
        return qualityCheckMapper.selectList(Wrappers.<QualityCheck>lambdaQuery()
                        .eq(QualityCheck::getDatasetVersionId, datasetVersionId)
                        .eq(QualityCheck::getTenantId, tenantId)
                        .eq(QualityCheck::getDeleteFlag, false)
                        .orderByAsc(QualityCheck::getId))
                .stream()
                .map(item -> new QualityCheckVO(item.getCheckType(), item.getStatus(), item.getDetail()))
                .toList();
    }

    private static QualityCheck check(String type, String status, String detail) {
        QualityCheck check = new QualityCheck();
        check.setCheckType(type);
        check.setStatus(status);
        check.setDetail(detail);
        return check;
    }

    private String detail(Map<String, ?> values) {
        try {
            return objectMapper.writeValueAsString(values);
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to serialize quality detail");
        }
    }

    private void requireVersion(Long datasetVersionId, Long tenantId) {
        if (datasetVersionId == null || tenantId == null) {
            throw new IllegalArgumentException("datasetVersionId and tenant are required");
        }
        DatasetVersion version = datasetVersionMapper.selectOne(Wrappers.<DatasetVersion>lambdaQuery()
                .eq(DatasetVersion::getId, datasetVersionId)
                .eq(DatasetVersion::getTenantId, tenantId)
                .eq(DatasetVersion::getDeleteFlag, false));
        if (version == null) {
            throw new IllegalArgumentException("dataset version not found");
        }
    }
}
