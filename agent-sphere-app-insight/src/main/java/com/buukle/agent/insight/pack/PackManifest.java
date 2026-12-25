package com.buukle.agent.insight.pack;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Declarative industry pack loaded from {@code classpath:packs/<code>/manifest.yaml}.
 *
 * <p>The core never references manufacturing-specific codes. It resolves object types, metrics,
 * rules, scenarios, report templates and page capabilities through this manifest.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PackManifest(
        String code,
        String name,
        String version,
        String compatibleCore,
        String status,
        List<ObjectType> objectTypes,
        List<Relation> relations,
        List<Metric> metrics,
        List<Rule> rules,
        List<Scenario> scenarios,
        List<ReportTemplate> reportTemplates,
        List<ReportChapter> reportChapters,
        List<Page> pages,
        List<DatasetBinding> datasets,
        List<SemanticField> semanticFields,
        List<DerivedField> derivedFields,
        List<ReportFact> reportFacts,
        List<ReportRule> reportRules,
        Map<String, String> forecastMetricCodes) {

    public PackManifest {
        objectTypes = immutable(objectTypes);
        relations = immutable(relations);
        metrics = immutable(metrics);
        rules = immutable(rules);
        scenarios = immutable(scenarios);
        reportTemplates = immutable(reportTemplates);
        reportChapters = immutable(reportChapters);
        pages = immutable(pages);
        datasets = immutable(datasets);
        semanticFields = immutable(semanticFields);
        derivedFields = immutable(derivedFields);
        reportFacts = immutable(reportFacts);
        reportRules = immutable(reportRules);
        forecastMetricCodes = forecastMetricCodes == null
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(forecastMetricCodes));
    }

    /** Backward-compatible constructor for callers that do not declare derived fields. */
    public PackManifest(String code, String name, String version, String compatibleCore,
                        String status, List<ObjectType> objectTypes, List<Relation> relations,
                        List<Metric> metrics, List<Rule> rules, List<Scenario> scenarios,
                        List<ReportTemplate> reportTemplates, List<Page> pages,
                        List<DatasetBinding> datasets, List<SemanticField> semanticFields) {
        this(code, name, version, compatibleCore, status, objectTypes, relations, metrics,
                rules, scenarios, reportTemplates, List.of(), pages, datasets, semanticFields,
                List.of(), List.of(), List.of(), Collections.emptyMap());
    }

    /** Backward-compatible constructor for callers that do not declare semantic aliases. */
    public PackManifest(String code, String name, String version, String compatibleCore,
                        String status, List<ObjectType> objectTypes, List<Relation> relations,
                        List<Metric> metrics, List<Rule> rules, List<Scenario> scenarios,
                        List<ReportTemplate> reportTemplates, List<Page> pages,
                        List<DatasetBinding> datasets) {
        this(code, name, version, compatibleCore, status, objectTypes, relations, metrics,
                rules, scenarios, reportTemplates, List.of(), pages, datasets, List.of(), List.of(),
                List.of(), List.of(), Collections.emptyMap());
    }

    /** Backward-compatible constructor for callers that do not declare dataset bindings. */
    public PackManifest(String code, String name, String version, String compatibleCore,
                        String status, List<ObjectType> objectTypes, List<Relation> relations,
                        List<Metric> metrics, List<Rule> rules, List<Scenario> scenarios,
                        List<ReportTemplate> reportTemplates, List<Page> pages) {
        this(code, name, version, compatibleCore, status, objectTypes, relations, metrics,
                rules, scenarios, reportTemplates, List.of(), pages, List.of(), List.of(), List.of(),
                List.of(), List.of(), Collections.emptyMap());
    }

    private static <T> List<T> immutable(List<T> value) {
        return value == null ? List.of() : List.copyOf(value);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ObjectType(
            String code,
            String name,
            String grain,
            List<String> keyFields,
            String temporalRule) {
        public ObjectType {
            keyFields = keyFields == null ? List.of() : List.copyOf(keyFields);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Relation(
            String code,
            String from,
            String to,
            String fromKey,
            String toKey,
            String cardinality) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Metric(
            String code,
            String name,
            String unit,
            String aggregation,
            String formula,
            String grain,
            String timeBasis,
            String kind,
            String department,
            String definition,
            String limitations,
            List<String> tags) {
        public Metric {
            tags = tags == null ? List.of() : List.copyOf(tags);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Rule(
            String code,
            String name,
            String grain,
            String formula,
            String ownerDepartment,
            String overlapGroup) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Scenario(
            String code,
            String name,
            List<String> inputs) {
        public Scenario {
            inputs = inputs == null ? List.of() : List.copyOf(inputs);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ReportTemplate(
            String code,
            String name,
            String scope,
            List<String> sections,
            Boolean enabled,
            List<ReportChapter> chapters) {
        public ReportTemplate {
            sections = sections == null ? List.of() : List.copyOf(sections);
            chapters = chapters == null ? List.of() : List.copyOf(chapters);
        }

        /** Perspectives whose chapter templates are implemented in the current phase. */
        public boolean isEnabled() {
            return !Boolean.FALSE.equals(enabled);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ReportChapter(
            String code,
            String title,
            String description,
            String renderer,
            List<String> metricCodes,
            Boolean defaultSelected,
            Integer sort,
            String componentKey,
            String shortTitle,
            Map<String, String> params) {
        public ReportChapter {
            metricCodes = metricCodes == null ? List.of() : List.copyOf(metricCodes);
            params = params == null ? java.util.Collections.emptyMap() : Map.copyOf(params);
        }

        public boolean isDefaultSelected() {
            return !Boolean.FALSE.equals(defaultSelected);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Page(
            String key,
            String group,
            List<String> requires,
            Boolean enabled) {
        public Page {
            requires = requires == null ? List.of() : List.copyOf(requires);
        }

        public boolean isEnabled() {
            return !Boolean.FALSE.equals(enabled);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DatasetBinding(
            String objectType,
            String sheetName,
            String grain,
            String periodField,
            String dateField,
            String nature) {
        public DatasetBinding(String objectType, String sheetName, String grain,
                              String periodField, String dateField) {
            this(objectType, sheetName, grain, periodField, dateField, null);
        }

        /** Data nature of the bound sheet; absent means ordinary business ledger. */
        public PackDataNature natureOrDefault() {
            return nature == null ? PackDataNature.BUSINESS : PackDataNature.valueOf(nature);
        }
    }



    /**
     * Registered issue rule: a deterministic scan over landed rows plus the narrative
     * templates used for 问题分析 / 改善建议. Overlap groups prevent double counting.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ReportRule(
            String code,
            String name,
            String unit,
            String explanation,
            String suggestion,
            List<String> owners,
            String overlapGroup,
            String scan,
            java.math.BigDecimal threshold) {
        public ReportRule {
            owners = owners == null ? List.of() : List.copyOf(owners);
        }
    }

    /** Aggregation kinds available to declarative department report facts. */
    public enum ReportFactAgg {
        /** Sum of fieldA over the group. */
        SUM,
        /** Sum of fieldA divided by sum of fieldB. */
        RATIO,
        /** Sum of fieldA divided by the number of matching ledger rows. */
        ROW_RATIO,
        /** Sum of absolute differences divided by sum of fieldB. */
        ABS_DIFF_RATIO,
        /** Sum of absolute differences divided by sum of fieldA. */
        ABS_DIFF_RATIO_SELF,
        /** Sum of fieldA minus sum of fieldB, divided by sum of fieldA. */
        COMPLEMENT_RATIO
    }

    /**
     * Declarative department fact: one grouped aggregation over a landed report-input or
     * ledger table, frozen into the chapter facts at generation time with its formula basis.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ReportFact(
            String code,
            String perspective,
            String label,
            String unit,
            String objectType,
            String groupField,
            String monthField,
            String filterField,
            String filterValue,
            ReportFactAgg agg,
            String fieldA,
            String fieldB) {
    }
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SemanticField(
            String code,
            String objectType,
            String label,
            List<String> aliases,
            String unit,
            String dataType) {
        public SemanticField {
            aliases = aliases == null ? List.of() : List.copyOf(aliases);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DerivedField(
            String code,
            String sheetName,
            String expression) {
    }
}
