package com.buukle.agent.insight.module.dataset.dto;

import java.time.LocalDate;
import java.util.List;

/** One reporting period derived from published dataset versions. */
public record DatasetPeriodVO(
        String period,
        LocalDate asOf,
        Long datasetVersionId,
        String version,
        Long rowCount,
        int datasetCount,
        List<PublishedVersion> versions) {

    public record PublishedVersion(Long id, String version, LocalDate asOf, Long rowCount) {
    }
}
