package com.buukle.agent.insight.module.datasource.dto;

import java.util.List;

/** One workbook's status inside a batch. */
public record ImportFileVO(
        Long id,
        String fileName,
        long sizeBytes,
        String status,
        String message,
        int sheetsTotal,
        int sheetsSucceeded,
        int sheetsFailed,
        Long jobId,
        List<ImportSheetResultVO> results,
        WorkbookPreviewVO.SalesSummary salesSummary,
        List<WorkbookPreviewVO.SalesSummary> monthlySummaries) {
}
