package com.buukle.agent.insight.module.datasource.dto;

import java.time.LocalDateTime;
import java.util.List;

/** Progress and per-file outcomes of a batch Excel import. */
public record ImportBatchVO(
        Long id,
        String status,
        int totalFiles,
        int succeededFiles,
        int failedFiles,
        boolean importAllSheets,
        String period,
        String message,
        String createdByName,
        LocalDateTime createdAt,
        LocalDateTime finishedAt,
        List<ImportFileVO> files) {
}
