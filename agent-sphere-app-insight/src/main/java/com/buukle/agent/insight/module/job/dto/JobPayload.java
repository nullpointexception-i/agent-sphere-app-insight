package com.buukle.agent.insight.module.job.dto;

/** Job payload shared by the supported job types. */
public record JobPayload(
        Long datasetVersionId,
        String period,
        String scope,
        Long datasourceId,
        Long batchId,
        Long importFileId,
        Boolean importAllSheets) {
}
