package com.buukle.agent.insight.module.report.dto;

import java.time.LocalDateTime;
import java.util.List;

/** Report metadata; {@code jsonBody} is populated on detail reads. */
public record ReportVO(
        Long id,
        String period,
        String scope,
        String status,
        String datasetVersion,
        Long templateId,
        String templateName,
        Integer templateVersion,
        List<String> sections,
        String jsonBody,
        LocalDateTime createdAt,
        String reviewStatus,
        Long reviewedBy,
        LocalDateTime reviewedAt,
        LocalDateTime publishedAt) {
}
