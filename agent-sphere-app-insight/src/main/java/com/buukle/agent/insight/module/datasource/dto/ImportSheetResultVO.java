package com.buukle.agent.insight.module.datasource.dto;

/** Outcome of importing one worksheet in a batch file. */
public record ImportSheetResultVO(
        Long id,
        String sheetName,
        Long datasetId,
        Long datasetVersionId,
        String version,
        long rowCount,
        String status,
        String message) {
}
