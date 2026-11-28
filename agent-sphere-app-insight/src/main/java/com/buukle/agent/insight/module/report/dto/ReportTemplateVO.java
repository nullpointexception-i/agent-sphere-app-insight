package com.buukle.agent.insight.module.report.dto;

import java.time.LocalDateTime;
import java.util.List;

/** Report template exposed to the report builder. */
public record ReportTemplateVO(
        Long id,
        String name,
        String scope,
        List<String> sections,
        String status,
        Integer version,
        String remark,
        LocalDateTime createdAt) {
}
