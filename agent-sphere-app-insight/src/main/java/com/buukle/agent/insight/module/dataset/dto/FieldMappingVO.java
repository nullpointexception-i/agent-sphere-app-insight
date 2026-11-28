package com.buukle.agent.insight.module.dataset.dto;

/** Semantic field to physical column mapping. */
public record FieldMappingVO(
        String semanticField,
        String physicalColumn,
        String dataType,
        String unit,
        boolean pii) {
}
