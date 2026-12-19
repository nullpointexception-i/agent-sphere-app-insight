package com.buukle.agent.insight.module.report.dto;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Report template version exposed to the report builder. */
public record ReportTemplateVO(
        Long id,
        String templateKey,
        String name,
        String perspective,
        String scope,
        List<String> sections,
        Map<String, String> sectionTitles,
        Map<String, Object> displayParams,
        String status,
        Integer version,
        String remark,
        LocalDateTime createdAt,
        Long createdBy,
        String createdByName) {

    /** Keeps the legacy response constructor source-compatible. */
    public ReportTemplateVO(Long id, String name, String scope, List<String> sections,
                            String status, Integer version, String remark,
                            LocalDateTime createdAt) {
        this(id, null, name, null, scope, sections, Collections.emptyMap(),
                Collections.emptyMap(), status, version, remark, createdAt, null, null);
    }
}
