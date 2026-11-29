package com.buukle.agent.insight.module.job.dto;

import jakarta.validation.constraints.NotBlank;

/** Request to enqueue a background job. */
public record JobCreateDTO(
        @NotBlank String type,
        Long datasetVersionId,
        String period,
        String scope,
        Long datasourceId,
        String idempotencyKey,
        Long batchId,
        Long importFileId,
        Boolean importAllSheets,
        String packCode,
        Boolean autoBindPack) {

    public JobCreateDTO(String type, Long datasetVersionId, String period, String scope,
                        Long datasourceId, String idempotencyKey, Long batchId,
                        Long importFileId, Boolean importAllSheets) {
        this(type, datasetVersionId, period, scope, datasourceId, idempotencyKey,
                batchId, importFileId, importAllSheets, null, Boolean.FALSE);
    }
}
