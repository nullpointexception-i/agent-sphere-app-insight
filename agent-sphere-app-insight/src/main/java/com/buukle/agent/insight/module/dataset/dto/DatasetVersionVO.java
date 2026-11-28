package com.buukle.agent.insight.module.dataset.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** One dataset version exposed to the release page. */
public record DatasetVersionVO(
        Long id,
        Long datasetId,
        String datasetName,
        String version,
        String status,
        LocalDate asOf,
        Long rowCount,
        String createdByName,
        LocalDateTime createdAt) {
}
