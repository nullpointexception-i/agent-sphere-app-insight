package com.buukle.agent.insight.module.report.dto;

import java.time.LocalDateTime;

/** Report metadata; {@code jsonBody} is populated on detail reads. */
public record ReportVO(
        Long id,
        String period,
        String scope,
        String status,
        String datasetVersion,
        String jsonBody,
        LocalDateTime createdAt) {
}
