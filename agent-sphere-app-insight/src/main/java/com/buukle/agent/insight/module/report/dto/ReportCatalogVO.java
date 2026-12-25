package com.buukle.agent.insight.module.report.dto;

import java.util.List;
import java.util.Map;

/** Perspective and chapter catalog delivered by the active ledger pack (report templates). */
public record ReportCatalogVO(List<Perspective> perspectives) {

    /** One report perspective; disabled perspectives are listed but not generatable yet. */
    public record Perspective(String code, String name, String scope, boolean enabled,
                              List<Chapter> chapters) {
    }

    /** One chapter bound to a reusable chapter layout component. */
    public record Chapter(String code, String title, String shortTitle, String description,
                          String componentKey, List<String> metricCodes, Map<String, String> params) {
    }
}
