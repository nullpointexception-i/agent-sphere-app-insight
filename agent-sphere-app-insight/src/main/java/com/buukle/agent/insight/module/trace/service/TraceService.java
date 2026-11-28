package com.buukle.agent.insight.module.trace.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.entity.FieldMapping;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.dataset.mapper.FieldMappingMapper;
import com.buukle.agent.insight.module.trace.dto.CashflowVO;
import com.buukle.agent.insight.module.trace.dto.DeliveryVO;
import com.buukle.agent.insight.module.trace.dto.TraceRowVO;
import com.buukle.agent.insight.module.trace.mapper.TraceMapper;
import org.springframework.stereotype.Service;

import java.util.List;

/** Traces imported rows and aggregates delivery and receivable views. */
@Service
public class TraceService {

    private static final String FIELD_ORDER_LINE = "order_line";
    private static final String FIELD_DELIVERED = "delivered";
    private static final String FIELD_ON_TIME = "on_time";
    private static final String FIELD_RECEIVABLE = "receivable_amount";
    private static final String FIELD_OVERDUE = "overdue_days";
    private static final int MAX_ROWS = 100;
    private static final int MAX_GROUPS = 100;

    private final TraceMapper traceMapper;
    private final DatasetVersionMapper datasetVersionMapper;
    private final FieldMappingMapper fieldMappingMapper;

    public TraceService(TraceMapper traceMapper, DatasetVersionMapper datasetVersionMapper,
                        FieldMappingMapper fieldMappingMapper) {
        this.traceMapper = traceMapper;
        this.datasetVersionMapper = datasetVersionMapper;
        this.fieldMappingMapper = fieldMappingMapper;
    }

    public List<TraceRowVO> search(Long datasetVersionId, String keyword, Long tenantId) {
        requireVersion(datasetVersionId, tenantId);
        return traceMapper.search(datasetVersionId,
                keyword == null ? "" : keyword.trim(), MAX_ROWS);
    }

    public List<DeliveryVO> deliveries(Long datasetVersionId, Long tenantId) {
        requireVersion(datasetVersionId, tenantId);
        return traceMapper.deliveries(datasetVersionId,
                physical(FIELD_ORDER_LINE, datasetVersionId),
                physical(FIELD_DELIVERED, datasetVersionId),
                physical(FIELD_ON_TIME, datasetVersionId),
                MAX_GROUPS);
    }

    public List<CashflowVO> cashflow(Long datasetVersionId, Long tenantId) {
        requireVersion(datasetVersionId, tenantId);
        return traceMapper.cashflow(datasetVersionId,
                physical(FIELD_ORDER_LINE, datasetVersionId),
                physical(FIELD_RECEIVABLE, datasetVersionId),
                physical(FIELD_OVERDUE, datasetVersionId),
                MAX_GROUPS);
    }

    private String physical(String semanticField, Long datasetVersionId) {
        FieldMapping mapping = fieldMappingMapper.selectOne(Wrappers.<FieldMapping>lambdaQuery()
                .eq(FieldMapping::getDatasetVersionId, datasetVersionId)
                .eq(FieldMapping::getSemanticField, semanticField)
                .eq(FieldMapping::getDeleteFlag, false)
                .last("LIMIT 1"));
        if (mapping == null) {
            throw new IllegalArgumentException("field mapping is missing: " + semanticField);
        }
        return mapping.getPhysicalColumn();
    }

    private void requireVersion(Long datasetVersionId, Long tenantId) {
        DatasetVersion version = datasetVersionMapper.selectOne(
                Wrappers.<DatasetVersion>lambdaQuery()
                        .eq(DatasetVersion::getId, datasetVersionId)
                        .eq(DatasetVersion::getTenantId, tenantId)
                        .eq(DatasetVersion::getDeleteFlag, false));
        if (version == null) {
            throw new IllegalArgumentException("dataset version not found");
        }
    }
}
