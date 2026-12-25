package com.buukle.agent.insight.module.report.dto;

import java.util.List;
import java.util.Map;

/** Read-only drill of one frozen sheet behind a report chart. */
public record ReportDrillVO(String sheet, String period, List<String> columns,
                            List<Map<String, String>> rows) {
}
