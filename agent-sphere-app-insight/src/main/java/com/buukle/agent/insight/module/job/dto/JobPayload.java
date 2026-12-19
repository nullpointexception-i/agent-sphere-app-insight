package com.buukle.agent.insight.module.job.dto;

/** Job payload shared by the supported job types. */
public record JobPayload(
        Long datasetVersionId,
        String period,
        String scope,
        Long datasourceId,
        Long batchId,
        Long importFileId,
        Boolean importAllSheets,
        String packCode,
        Boolean autoBindPack,
        Long reportId) {

    public JobPayload(Long datasetVersionId, String period, String scope, Long datasourceId,
                      Long batchId, Long importFileId, Boolean importAllSheets, String packCode,
                      Boolean autoBindPack) {
        this(datasetVersionId, period, scope, datasourceId, batchId, importFileId,
                importAllSheets, packCode, autoBindPack, null);
    }

    public JobPayload(Long datasetVersionId, String period, String scope, Long datasourceId,
                      Long batchId, Long importFileId, Boolean importAllSheets) {
        this(datasetVersionId, period, scope, datasourceId, batchId, importFileId,
                importAllSheets, null, Boolean.FALSE);
    }
}
