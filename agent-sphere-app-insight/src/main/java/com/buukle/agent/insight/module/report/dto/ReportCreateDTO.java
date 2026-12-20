package com.buukle.agent.insight.module.report.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.List;

/** Request to build a report for one period and dataset version. */
public record ReportCreateDTO(
        @NotBlank String period,
        Long datasetVersionId,
        String scope,
        Long templateId,
        List<String> sections,
        List<Long> knowledgeIds,
        String packCode,
        List<Long> metricResultIds) {

    public ReportCreateDTO(String period, Long datasetVersionId, String scope, Long templateId,
                           List<String> sections, List<Long> knowledgeIds) {
        this(period, datasetVersionId, scope, templateId, sections, knowledgeIds, null, null);
    }
}
