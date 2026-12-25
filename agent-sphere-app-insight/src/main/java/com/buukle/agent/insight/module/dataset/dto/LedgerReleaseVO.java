package com.buukle.agent.insight.module.dataset.dto;

import java.util.List;

/** Review and published snapshot of a ledger monthly release. */
public record LedgerReleaseVO(
        Long datasetVersionId,
        String version,
        String period,
        Long baseVersionId,
        List<Source> sources) {

    /** One selected ledger table version for the released month. */
    public record Source(String objectType, Long datasetVersionId, String version, long rowCount,
                         String nature) {
        public Source(String objectType, Long datasetVersionId, String version, long rowCount) {
            this(objectType, datasetVersionId, version, rowCount, null);
        }
    }

    /** Candidate selection for a month plus the current published release and history. */
    public record Review(String period, List<String> periods, List<Source> candidates,
                         LedgerReleaseVO current, List<Long> history) {
    }
}
