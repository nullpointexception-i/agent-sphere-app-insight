package com.buukle.agent.insight.module.datasource.dto;

import java.time.LocalDateTime;

/** Data source summary shown in the UI. */
public record DatasourceVO(
        Long id,
        String name,
        String sourceType,
        String status,
        String createdByName,
        LocalDateTime createdAt) {
}
