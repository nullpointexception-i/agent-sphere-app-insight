package com.buukle.agent.insight.module.report.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.List;

/** Creates or updates a report template. */
public record ReportTemplateCreateDTO(
        @NotBlank String name,
        String scope,
        List<String> sections,
        String remark) {
}
