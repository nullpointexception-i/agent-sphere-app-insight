package com.buukle.agent.insight.module.report.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Creates a reusable report template or a new immutable template version. */
public record ReportTemplateCreateDTO(
        @NotBlank String name,
        String perspective,
        String scope,
        List<String> sections,
        Map<String, String> sectionTitles,
        Map<String, Object> displayParams,
        String remark,
        Integer expectedVersion) {

    /** Keeps the legacy report-template request source-compatible. */
    public ReportTemplateCreateDTO(String name, String scope, List<String> sections, String remark) {
        this(name, null, scope, sections, Collections.emptyMap(), Collections.emptyMap(), remark, null);
    }
}
