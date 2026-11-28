package com.buukle.agent.insight.module.datasource.dto;

import java.util.List;

/** Result of persisting a workbook as a dataset version. */
public record ImportResultVO(
        Long datasetId,
        Long datasetVersionId,
        String version,
        int rowCount,
        List<String> columns) {
}
