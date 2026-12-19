package com.buukle.agent.insight.module.dataset.service;

import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.dto.FieldMappingVO;
import com.buukle.agent.insight.module.dataset.entity.Dataset;
import com.buukle.agent.insight.module.dataset.entity.DatasetRow;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.entity.FieldMapping;
import com.buukle.agent.insight.module.dataset.mapper.DatasetMapper;
import com.buukle.agent.insight.module.dataset.mapper.DatasetRowMapper;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.dataset.mapper.FieldMappingMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Writes an imported sheet and its field definitions as one unpublished version. */
@Service
@RequiredArgsConstructor
public class DatasetImportService {
    private static final int BATCH_SIZE = 500;
    private static final int HASH_PREFIX_LENGTH = 12;
    static final String STATUS_RELEASED = "RELEASED";
    private static final String GRAIN_ROW = "row";

    private final DatasetMapper datasetMapper;
    private final DatasetVersionMapper versionMapper;
    private final FieldMappingMapper fieldMapper;
    private final DatasetRowMapper rowMapper;
    private final ObjectMapper objectMapper;

    public record Sheet(String name, String entity, LocalDate asOf, String hash, List<FieldMappingVO> fields,
                        List<Map<String, String>> rows, List<Integer> sourceRows) {
    }

    @Transactional
    public DatasetVersionVO save(Long tenantId, Long userId, String username, Long datasourceId, Sheet sheet) {
        if (tenantId == null || sheet.rows().isEmpty() || sheet.rows().size() != sheet.sourceRows().size()) {
            throw new IllegalArgumentException("tenant and complete sheet rows are required");
        }
        Dataset dataset = new Dataset();
        dataset.setTenantId(tenantId);
        dataset.setDatasourceId(datasourceId);
        dataset.setName(sheet.name());
        dataset.setEntity(sheet.entity());
        dataset.setGrain(GRAIN_ROW);
        dataset.setStatus(DatasetService.DATASET_STATUS_ACTIVE);
        dataset.setCreatedBy(userId);
        dataset.setCreatedByName(username);
        datasetMapper.insert(dataset);

        DatasetVersion version = new DatasetVersion();
        version.setTenantId(tenantId);
        version.setDatasetId(dataset.getId());
        version.setVersion("v" + sheet.hash().substring(0, HASH_PREFIX_LENGTH));
        version.setStatus(STATUS_RELEASED);
        version.setAsOf(sheet.asOf());
        version.setRowCount((long) sheet.rows().size());
        version.setFileHash(sheet.hash());
        version.setCreatedBy(userId);
        version.setCreatedByName(username);
        versionMapper.insert(version);
        if (!sheet.fields().isEmpty()) {
            fieldMapper.insertBatch(sheet.fields().stream().map(field -> mapping(version, sheet.entity(), field)).toList());
        }
        insertRows(version, sheet);
        return new DatasetVersionVO(version.getId(), dataset.getId(), sheet.name(), version.getVersion(),
                version.getStatus(), sheet.asOf(), version.getRowCount(), username, version.getCreatedAt());
    }

    private static FieldMapping mapping(DatasetVersion version, String entity, FieldMappingVO field) {
        FieldMapping mapping = new FieldMapping();
        mapping.setTenantId(version.getTenantId());
        mapping.setDatasetVersionId(version.getId());
        mapping.setEntity(entity);
        mapping.setSemanticField(field.semanticField());
        mapping.setPhysicalColumn(field.physicalColumn());
        mapping.setLabel(field.label());
        mapping.setDataType(field.dataType());
        mapping.setUnit(field.unit());
        mapping.setPii(field.pii());
        return mapping;
    }

    private void insertRows(DatasetVersion version, Sheet sheet) {
        List<DatasetRow> batch = new ArrayList<>(BATCH_SIZE);
        for (int index = 0; index < sheet.rows().size(); index++) {
            DatasetRow entity = new DatasetRow();
            entity.setTenantId(version.getTenantId());
            entity.setDatasetVersionId(version.getId());
            entity.setRowNo(sheet.sourceRows().get(index));
            try {
                entity.setData(objectMapper.writeValueAsString(sheet.rows().get(index)));
            } catch (JsonProcessingException e) {
                throw new IllegalArgumentException("unable to serialize row " + entity.getRowNo(), e);
            }
            batch.add(entity);
            if (batch.size() == BATCH_SIZE || index == sheet.rows().size() - 1) {
                rowMapper.insertBatch(batch);
                batch.clear();
            }
        }
    }
}
