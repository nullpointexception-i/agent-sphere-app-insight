package com.buukle.agent.insight.module.report.dto;

import java.util.List;
import java.util.Map;

/** Describes a proposed template change without persisting it. */
public record ReportTemplateDiffVO(
        Long templateId,
        String templateKey,
        Integer currentVersion,
        Integer proposedVersion,
        String currentName,
        String proposedName,
        List<String> addedSections,
        List<String> removedSections,
        boolean orderChanged,
        Map<String, String> changedTitles,
        Map<String, Object> changedDisplayParams) {
}
