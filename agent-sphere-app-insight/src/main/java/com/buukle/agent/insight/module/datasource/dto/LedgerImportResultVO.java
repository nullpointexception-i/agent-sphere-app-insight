package com.buukle.agent.insight.module.datasource.dto;

import java.util.List;

/** Outcome of importing a ledger workbook: one entry per landed table and business month. */
public record LedgerImportResultVO(
        String fileName,
        int tablesImported,
        int versionsCreated,
        long rowsImported,
        List<LandedTable> tables) {

    /** A landed table version for one business month (period null for non-periodic archives). */
    public record LandedTable(
            String objectType,
            String sheetName,
            String period,
            Long datasetId,
            Long datasetVersionId,
            String version,
            int rowCount,
            String nature) {
    }
}
