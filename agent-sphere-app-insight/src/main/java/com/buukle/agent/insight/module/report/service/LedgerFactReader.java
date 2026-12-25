package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.dataset.dto.LedgerGroup;
import com.buukle.agent.insight.module.dataset.mapper.LedgerRowMapper;
import com.buukle.agent.insight.module.dataset.service.LedgerReleaseService;
import com.buukle.agent.insight.pack.PackManifest;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads chapter facts from the frozen table versions of each released month. Sheet keys
 * resolve through the pack bindings by sheet name or object type; declared fact filters
 * are bound into the aggregate statements, and empty inputs stay null instead of zero.
 */
class LedgerFactReader implements ReportChapterComposer.FactReader {

    private final Long tenant;
    private final PackManifest manifest;
    private final LedgerRowMapper rows;
    private final LedgerReleaseService releases;
    private final ObjectMapper json;
    private final Map<String, Map<String, Long>> sourcesByMonth = new LinkedHashMap<>();
    private final String frozenMonth;
    private final Map<String, Long> frozenSources;

    LedgerFactReader(Long tenant, PackManifest manifest, LedgerRowMapper rows,
                     LedgerReleaseService releases, ObjectMapper json) {
        this(tenant, manifest, rows, releases, json, null, null);
    }

    /** Reader bound to one frozen release for the report month; other months use the live chain. */
    LedgerFactReader(Long tenant, PackManifest manifest, LedgerRowMapper rows,
                     LedgerReleaseService releases, ObjectMapper json,
                     String frozenMonth, Map<String, Long> frozenSources) {
        this.tenant = tenant;
        this.manifest = manifest;
        this.rows = rows;
        this.releases = releases;
        this.json = json;
        this.frozenMonth = frozenMonth;
        this.frozenSources = frozenSources;
    }

    @Override
    public BigDecimal sum(String sheet, String field, String month,
                          ReportChapterComposer.FactFilter filter) {
        Long version = version(sheet, month);
        if (version == null) {
            return null;
        }
        var aggregate = rows.aggregateVersions(tenant, List.of(version), field,
                column(filter), value(filter));
        if (aggregate == null || aggregate.rowCount() == 0
                || aggregate.distinctCount() == null || aggregate.distinctCount() == 0) {
            return null;
        }
        return aggregate.sum();
    }

    @Override
    public List<ReportChapterComposer.Group> groupSum(String sheet, String groupField,
                                                      String valueField, String month,
                                                      ReportChapterComposer.FactFilter filter) {
        Long version = version(sheet, month);
        if (version == null) {
            return List.of();
        }
        return groups(rows.groupSumVersions(tenant, List.of(version), groupField, valueField,
                column(filter), value(filter)));
    }

    @Override
    public List<ReportChapterComposer.Group> groupAbsDiff(String sheet, String groupField,
                                                          String leftField, String rightField,
                                                          String month,
                                                          ReportChapterComposer.FactFilter filter) {
        Long version = version(sheet, month);
        if (version == null) {
            return List.of();
        }
        return groups(rows.groupAbsDiffVersions(tenant, List.of(version), groupField, leftField,
                rightField, column(filter), value(filter)));
    }

    @Override
    public List<Map<String, String>> rows(String sheet, String month,
                                          ReportChapterComposer.FactFilter filter) {
        Long version = version(sheet, month);
        if (version == null) {
            return List.of();
        }
        List<Map<String, String>> parsed = new ArrayList<>();
        for (String raw : rows.rowsByVersion(tenant, version, column(filter), value(filter))) {
            try {
                parsed.add(json.readValue(raw, new TypeReference<Map<String, String>>() { }));
            } catch (Exception e) {
                throw new IllegalStateException("unreadable ledger row", e);
            }
        }
        return parsed;
    }

    private List<ReportChapterComposer.Group> groups(List<LedgerGroup> values) {
        List<ReportChapterComposer.Group> groups = new ArrayList<>();
        for (LedgerGroup value : values) {
            groups.add(new ReportChapterComposer.Group(value.name(), value.value()));
        }
        return groups;
    }

    private static String column(ReportChapterComposer.FactFilter filter) {
        return filter == null ? null : filter.field();
    }

    private static String value(ReportChapterComposer.FactFilter filter) {
        return filter == null ? null : filter.value();
    }

    private Long version(String sheet, String month) {
        String objectType = manifest.datasets().stream()
                .filter(binding -> binding.sheetName().equals(sheet)
                        || binding.objectType().equals(sheet))
                .map(PackManifest.DatasetBinding::objectType)
                .findFirst().orElse(null);
        if (objectType == null) {
            return null;
        }
        if (month != null && month.equals(frozenMonth) && frozenSources != null) {
            return frozenSources.get(objectType);
        }
        String key = month == null ? "" : month;
        Map<String, Long> sources = sourcesByMonth.computeIfAbsent(key,
                ignored -> month == null ? releases.archiveSources(tenant)
                        : releases.monthSources(tenant, month));
        return sources.get(objectType);
    }
}
