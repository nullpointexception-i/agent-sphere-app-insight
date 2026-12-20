package com.buukle.agent.insight.module.report.dto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** Report metadata from the saved snapshot, independent of the active template. */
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
        LocalDateTime publishedAt,
        String perspective,
        Long datasetVersionId,
        String createdByName,
        Map<String, String> sectionTitles) {
}
