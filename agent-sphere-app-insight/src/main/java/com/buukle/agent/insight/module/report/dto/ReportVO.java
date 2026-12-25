package com.buukle.agent.insight.module.report.dto;

import java.time.LocalDateTime;

/** Report metadata plus the frozen snapshot body; chapters render from jsonBody. */
public record ReportVO(
        Long id,
        String period,
        String perspective,
        String scope,
        String status,
        Long datasetVersionId,
        String templateName,
        String jsonBody,
        LocalDateTime createdAt,
        String createdByName) {
}
