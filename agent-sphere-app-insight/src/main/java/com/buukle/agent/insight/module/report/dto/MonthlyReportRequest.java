package com.buukle.agent.insight.module.report.dto;

import java.util.List;
import java.util.UUID;

/** Generation request: perspective + published month + selected chapter codes. */
public record MonthlyReportRequest(
        UUID requestId,
        String period,
        String perspective,
        List<String> sections) {
}
