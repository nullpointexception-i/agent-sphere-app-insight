package com.buukle.agent.insight.module.dataset.dto;

import com.buukle.agent.insight.module.metric.dto.MetricDefinitionVO;

import java.util.List;

/** Model map: entities, semantic fields, metrics and relationships. */
public record ModelSummaryVO(
        Long datasetVersionId,
        String datasetVersion,
        List<ModelEntityVO> entities,
        List<FieldMappingVO> fields,
        List<MetricDefinitionVO> metrics,
        List<ModelRelationVO> relations) {

    public record ModelEntityVO(
            String name,
            String keyField,
            List<String> fields) {
    }

    public record ModelRelationVO(
            String from,
            String to,
            String key,
            String description) {
    }
}
