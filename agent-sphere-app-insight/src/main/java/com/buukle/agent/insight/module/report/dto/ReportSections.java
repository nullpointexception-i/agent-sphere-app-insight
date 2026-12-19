package com.buukle.agent.insight.module.report.dto;

import java.util.List;

/** Ordered report sections shared by templates and generated reports. */
public final class ReportSections {

    public static final String SUMMARY = "SUMMARY";
    public static final String METRICS = "METRICS";
    public static final String FINDINGS = "FINDINGS";
    public static final String ACTIONS = "ACTIONS";
    public static final List<String> ALL = List.of(SUMMARY, METRICS, FINDINGS, ACTIONS);

    private ReportSections() {
    }

    public static List<String> normalize(List<String> sections) {
        if (sections == null) {
            return ALL;
        }
        List<String> normalized = sections.stream()
                .filter(section -> section != null && !section.isBlank())
                .map(section -> section.trim().toUpperCase())
                .distinct()
                .toList();
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("at least one report section is required");
        }
        return normalized;
    }
}
