package com.buukle.agent.insight.module.report.dto;

import java.util.List;

/** A monthly narrative perspective and its default chapter order, not a data filter. */
public record ReportPerspectiveVO(String code, List<String> sections) {
}
