package com.buukle.agent.insight.module.dataset.dto;

import java.time.LocalDate;

/** One reporting period derived from published dataset versions. */
public record DatasetPeriodVO(
        String period,
        LocalDate asOf,
        Long datasetVersionId,
        String version,
        Long rowCount,
        int datasetCount) {
}
