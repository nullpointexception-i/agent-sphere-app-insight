package com.buukle.agent.insight.module.dataset.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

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
        LocalDateTime createdAt,
        String tableType,
        List<MonthlyReleaseVO.Source> sources) {

    public DatasetVersionVO(Long id, Long datasetId, String datasetName, String version, String status,
                            LocalDate asOf, Long rowCount, String createdByName, LocalDateTime createdAt) {
        this(id, datasetId, datasetName, version, status, asOf, rowCount, createdByName, createdAt, null, java.util.List.of());
    }

    public String businessMonth() {
        return asOf == null ? null : YearMonth.from(asOf).toString();
    }
}
