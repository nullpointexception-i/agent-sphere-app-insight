package com.buukle.agent.insight.module.dataset.service;

import com.buukle.agent.insight.module.dataset.dto.FieldMappingVO;
import com.buukle.agent.insight.module.dataset.dto.ModelSummaryVO;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.metric.service.MetricQueryService;
import org.springframework.stereotype.Service;

import java.util.List;

/** Builds the business model map for the data and model page. */
@Service
public class ModelService {

    private static final String ENTITY_ORDER = "order_line";
    private static final String KEY_ORDER_LINE = "order_line";
    private static final String ENTITY_METRIC = "metric_result";
    private static final String ENTITY_FINDING = "finding";
    private static final String ENTITY_EVIDENCE = "evidence";
    private static final List<String> CURRENT_METRIC_CODES = List.of(
            "SALES_REVENUE", "DIRECT_COST", "GROSS_MARGIN", "VARIABLE_COST",
            "EXPENSE_RATE", "OPERATING_PROFIT", "AOV", "REFUND_RATE", "REPURCHASE_RATE",
            "INVENTORY_TURNOVER_DAYS", "PICKING_ACCURACY", "SKU_AVG_CONTRIBUTION",
            "SALES_REVENUE_ATTAINMENT", "OPERATING_PROFIT_ATTAINMENT");

    private final DatasetService datasetService;
    private final FieldMappingService fieldMappingService;
    private final MetricQueryService metricQueryService;

    public ModelService(DatasetService datasetService, FieldMappingService fieldMappingService,
                        MetricQueryService metricQueryService) {
        this.datasetService = datasetService;
        this.fieldMappingService = fieldMappingService;
        this.metricQueryService = metricQueryService;
    }

    public ModelSummaryVO summary(Long datasetVersionId, Long tenantId) {
        Long versionId = datasetVersionId;
        if (versionId == null) {
            DatasetVersion latest = datasetService.latest(tenantId);
            versionId = latest == null ? null : latest.getId();
        }
        if (versionId == null) {
            return new ModelSummaryVO(null, null, List.of(), List.of(), List.of(), List.of());
        }
        List<FieldMappingVO> fields = fieldMappingService.list(versionId, tenantId);
        List<String> semanticFields = fields.stream()
                .map(FieldMappingVO::semanticField)
                .toList();
        DatasetVersion version = datasetService.latest(tenantId);
        String label = version == null ? null : version.getVersion();
        List<ModelSummaryVO.ModelEntityVO> entities = List.of(
                new ModelSummaryVO.ModelEntityVO(ENTITY_ORDER, KEY_ORDER_LINE, semanticFields),
                new ModelSummaryVO.ModelEntityVO(ENTITY_METRIC, "code",
                        CURRENT_METRIC_CODES),
                new ModelSummaryVO.ModelEntityVO(ENTITY_FINDING, "object_key",
                        List.of("rule_id", "object_key", "amount_at_risk", "status")),
                new ModelSummaryVO.ModelEntityVO(ENTITY_EVIDENCE, "finding_id",
                        List.of("source_table", "source_object", "query_ref")));
        List<ModelSummaryVO.ModelRelationVO> relations = List.of(
                new ModelSummaryVO.ModelRelationVO(ENTITY_METRIC, ENTITY_ORDER,
                        KEY_ORDER_LINE, "Metric aggregates mapped semantic fields per order line."),
                new ModelSummaryVO.ModelRelationVO(ENTITY_FINDING, ENTITY_ORDER,
                        KEY_ORDER_LINE, "Finding object_key resolves to one order line."),
                new ModelSummaryVO.ModelRelationVO(ENTITY_EVIDENCE, ENTITY_FINDING,
                        "finding_id", "Evidence points to the finding that raised it."));
        return new ModelSummaryVO(versionId, label, entities, fields,
                metricQueryService.definitions(tenantId), relations);
    }
}
