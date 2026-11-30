package com.buukle.agent.insight.module.report.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.action.dto.ActionVO;
import com.buukle.agent.insight.module.action.service.ActionService;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.finding.dto.FindingVO;
import com.buukle.agent.insight.module.finding.service.FindingService;
import com.buukle.agent.insight.module.knowledge.dto.KnowledgeVO;
import com.buukle.agent.insight.module.knowledge.service.KnowledgeService;
import com.buukle.agent.insight.module.metric.dto.MetricResultVO;
import com.buukle.agent.insight.module.metric.service.MetricQueryService;
import com.buukle.agent.insight.module.report.dto.ReportCompareVO;
import com.buukle.agent.insight.module.report.dto.ReportCreateDTO;
import com.buukle.agent.insight.module.report.dto.ReportSections;
import com.buukle.agent.insight.pack.PackBindingService;
import com.buukle.agent.insight.pack.PackManifest;
import com.buukle.agent.insight.pack.PackRegistry;
import com.buukle.agent.insight.pack.dto.PackBindingVO;
import com.buukle.agent.insight.module.report.dto.ReportVO;
import com.buukle.agent.insight.module.report.entity.Report;
import com.buukle.agent.insight.module.report.entity.ReportTemplate;
import com.buukle.agent.insight.module.report.mapper.ReportMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Builds report artifacts from executable metrics, findings and actions. */
@Service
public class ReportService {

    private static final String DEFAULT_SCOPE = "ALL";
    private static final Set<String> SCOPES = Set.of("ALL", "DEPT", "SECTOR");
    private static final String STATUS_PACK_ACTIVE = "ACTIVE";
    private static final String STATUS_DRAFT = "DRAFT";
    private static final Set<String> REVIEW_STATUSES =
            Set.of("DRAFT", "REVIEWED", "PUBLISHED", "ARCHIVED");
    private static final int LIST_LIMIT = 50;
    private static final List<String> METRIC_CODES = List.of("REV", "GM", "CONTRIB", "OTD");

    private final ReportMapper reportMapper;
    private final DatasetVersionMapper datasetVersionMapper;
    private final MetricQueryService metricQueryService;
    private final FindingService findingService;
    private final ActionService actionService;
    private final ReportTemplateService templateService;
    private final PackBindingService packBindingService;
    private final PackRegistry packRegistry;
    private final KnowledgeService knowledgeService;
    private final ObjectMapper objectMapper;

    public ReportService(ReportMapper reportMapper, DatasetVersionMapper datasetVersionMapper,
                         MetricQueryService metricQueryService, FindingService findingService,
                         ActionService actionService, ReportTemplateService templateService,
                         PackBindingService packBindingService, PackRegistry packRegistry,
                         KnowledgeService knowledgeService, ObjectMapper objectMapper) {
        this.reportMapper = reportMapper;
        this.datasetVersionMapper = datasetVersionMapper;
        this.metricQueryService = metricQueryService;
        this.findingService = findingService;
        this.actionService = actionService;
        this.templateService = templateService;
        this.packBindingService = packBindingService;
        this.packRegistry = packRegistry;
        this.knowledgeService = knowledgeService;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public ReportVO create(ReportCreateDTO request, Long tenantId, Long userId, String username) {
        if (request == null || !StringUtils.hasText(request.period()) || tenantId == null) {
            throw new IllegalArgumentException("period and tenant are required");
        }
        String period = request.period().trim();
        try {
            YearMonth.parse(period);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("period must be yyyy-MM");
        }
        String scope = StringUtils.hasText(request.scope())
                ? request.scope().trim().toUpperCase() : DEFAULT_SCOPE;
        if (!SCOPES.contains(scope)) {
            throw new IllegalArgumentException("scope must be ALL, DEPT or SECTOR");
        }
        String versionLabel = datasetVersion(request.datasetVersionId(), tenantId);
        ReportTemplate template = request.templateId() == null ? null
                : templateService.requireTemplate(request.templateId(), tenantId);
        List<String> sections = template != null
                ? templateService.sections(template)
                : ReportSections.normalize(request.sections());

        List<PackManifest.ReportChapter> chapters = chapters(tenantId);
        List<String> chapterMetricCodes = chapters.stream()
                .filter(chapter -> sections.contains(chapter.code()))
                .flatMap(chapter -> chapter.metricCodes().stream())
                .toList();
        List<ReportMetric> metrics = metrics(request.datasetVersionId(), tenantId,
                chapterMetricCodes);
        List<FindingVO> findings = findingService.findings(
                request.datasetVersionId(), tenantId);
        List<ActionVO> actions = actions(request.datasetVersionId(), tenantId);
        List<KnowledgeVO> knowledge = knowledgeService.byIds(
                request.knowledgeIds(), tenantId);

        String body = writeBody(period, scope, versionLabel, template, sections, metrics, findings,
                actions, knowledge);
        Report report = new Report();
        report.setTenantId(tenantId);
        report.setDatasetVersionId(request.datasetVersionId());
        report.setPeriod(period);
        report.setScope(scope);
        report.setStatus(STATUS_DRAFT);
        report.setTemplateId(template == null ? null : template.getId());
        report.setTemplateName(template == null ? null : template.getName());
        report.setTemplateVersion(template == null ? null : template.getVersion());
        report.setSectionCodes(writeSections(sections));
        report.setJsonBody(body);
        report.setHtmlBody(renderHtml(period, scope, versionLabel, template, sections,
                metrics, findings, actions, chapters(tenantId), knowledge));
        report.setCreatedBy(userId);
        report.setCreatedByName(username);
        report.setCreatedAt(LocalDateTime.now());
        reportMapper.insert(report);
        for (KnowledgeVO item : knowledge) {
            knowledgeService.recordUsage(item.id(), tenantId, userId, username, "REPORT");
        }
        return toVO(report, versionLabel, sections);
    }

    public List<ReportVO> list(Long tenantId, String period) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        List<Report> reports = reportMapper.selectList(Wrappers.<Report>lambdaQuery()
                .eq(Report::getTenantId, tenantId)
                .eq(Report::getDeleteFlag, false)
                .eq(StringUtils.hasText(period), Report::getPeriod,
                        period == null ? null : period.trim())
                .orderByDesc(Report::getId)
                .last("LIMIT " + LIST_LIMIT));
        Map<Long, String> versionLabels = versionLabels(
                reports.stream().map(Report::getDatasetVersionId).toList(), tenantId);
        return reports.stream()
                .map(report -> toVO(report, versionLabel(versionLabels, report), sections(report)))
                .toList();
    }

    public ReportVO get(Long id, Long tenantId) {
        Report report = require(id, tenantId);
        return toVO(report, datasetVersion(report.getDatasetVersionId(), tenantId, false),
                sections(report));
    }

    @Transactional
    public ReportVO updateReview(Long id, String status, Long tenantId, Long userId) {
        String normalized = status == null ? "" : status.trim().toUpperCase();
        if (!REVIEW_STATUSES.contains(normalized)) {
            throw new IllegalArgumentException("unsupported report review status: " + status);
        }
        Report report = require(id, tenantId);
        report.setReviewStatus(normalized);
        report.setReviewedBy(userId);
        report.setReviewedAt(LocalDateTime.now());
        if ("PUBLISHED".equals(normalized)) {
            report.setPublishedAt(LocalDateTime.now());
        }
        report.setUpdatedAt(LocalDateTime.now());
        reportMapper.updateById(report);
        return toVO(report, datasetVersion(report.getDatasetVersionId(), tenantId, false),
                sections(report));
    }

    public String html(Long id, Long tenantId) {
        Report report = require(id, tenantId);
        if (StringUtils.hasText(report.getHtmlBody())) {
            return report.getHtmlBody();
        }
        return "<!doctype html><html><body><pre>"
                + escape(report.getJsonBody()) + "</pre></body></html>";
    }

    /** Compares a report snapshot against another saved snapshot. */
    public ReportCompareVO compare(Long id, Long againstId, Long tenantId) {
        Report target = require(id, tenantId);
        Report base = require(againstId, tenantId);
        JsonNode targetNode = readBody(target);
        JsonNode baseNode = readBody(base);
        Map<String, BigDecimal> baseMetrics = metricValues(baseNode);
        Map<String, BigDecimal> targetMetrics = metricValues(targetNode);
        Set<String> codes = new LinkedHashSet<>(baseMetrics.keySet());
        codes.addAll(targetMetrics.keySet());
        List<ReportCompareVO.MetricDelta> metrics = new ArrayList<>();
        for (String code : codes) {
            BigDecimal baseValue = baseMetrics.get(code);
            BigDecimal targetValue = targetMetrics.get(code);
            BigDecimal delta = baseValue == null || targetValue == null
                    ? null : targetValue.subtract(baseValue);
            metrics.add(new ReportCompareVO.MetricDelta(code, baseValue, targetValue, delta));
        }
        return new ReportCompareVO(
                summary(base, baseNode, sections(base)),
                summary(target, targetNode, sections(target)),
                metrics,
                findingCount(baseNode),
                findingCount(targetNode));
    }

    private List<ReportMetric> metrics(Long datasetVersionId, Long tenantId,
                                       List<String> extraCodes) {
        List<ReportMetric> metrics = new ArrayList<>();
        Set<String> codes = new LinkedHashSet<>(METRIC_CODES);
        if (extraCodes != null) {
            codes.addAll(extraCodes);
        }
        for (String code : codes) {
            try {
                MetricResultVO result = metricQueryService.query(
                        code, datasetVersionId, tenantId);
                metrics.add(new ReportMetric(result.code(), result.unit(), result.value()));
            } catch (IllegalArgumentException ignored) {
                // A metric without a mapped field is omitted from this report.
            }
        }
        return metrics;
    }

    private List<PackManifest.ReportChapter> chapters(Long tenantId) {
        try {
            for (PackBindingVO binding : packBindingService.list(tenantId)) {
                if (!STATUS_PACK_ACTIVE.equals(binding.status())) {
                    continue;
                }
                PackManifest manifest = packRegistry.get(binding.packCode());
                if (manifest != null && manifest.reportChapters() != null) {
                    return manifest.reportChapters();
                }
            }
        } catch (RuntimeException ignored) {
            // Report generation must not fail when no pack is bound.
        }
        return List.of();
    }

    private List<ActionVO> actions(Long datasetVersionId, Long tenantId) {
        return actionService.list(tenantId, null).stream()
                .filter(action -> datasetVersionId != null
                        && datasetVersionId.equals(action.datasetVersionId()))
                .toList();
    }

    private Report require(Long id, Long tenantId) {
        if (id == null || tenantId == null) {
            throw new IllegalArgumentException("id and tenant are required");
        }
        Report report = reportMapper.selectOne(Wrappers.<Report>lambdaQuery()
                .eq(Report::getId, id)
                .eq(Report::getTenantId, tenantId)
                .eq(Report::getDeleteFlag, false));
        if (report == null) {
            throw new IllegalArgumentException("report not found");
        }
        return report;
    }

    /** Resolves a report's version label without using a null key against an immutable map. */
    private static String versionLabel(Map<Long, String> versionLabels, Report report) {
        Long datasetVersionId = report.getDatasetVersionId();
        return datasetVersionId == null ? null : versionLabels.get(datasetVersionId);
    }

    private Map<Long, String> versionLabels(Collection<Long> ids, Long tenantId) {
        List<Long> distinct = ids.stream().filter(id -> id != null).distinct().toList();
        if (distinct.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, String> labels = new HashMap<>();
        for (DatasetVersion version : datasetVersionMapper.selectBatchIds(distinct)) {
            if (version != null && tenantId.equals(version.getTenantId())) {
                labels.put(version.getId(), version.getVersion());
            }
        }
        return labels;
    }

    private String datasetVersion(Long datasetVersionId, Long tenantId) {
        return datasetVersion(datasetVersionId, tenantId, true);
    }

    private String datasetVersion(Long datasetVersionId, Long tenantId, boolean required) {
        if (datasetVersionId == null) {
            if (required) {
                throw new IllegalArgumentException("datasetVersionId is required");
            }
            return null;
        }
        DatasetVersion version = datasetVersionMapper.selectOne(Wrappers.<DatasetVersion>lambdaQuery()
                .eq(DatasetVersion::getId, datasetVersionId)
                .eq(DatasetVersion::getTenantId, tenantId)
                .eq(DatasetVersion::getDeleteFlag, false));
        if (version == null) {
            if (required) {
                throw new IllegalArgumentException("dataset version not found");
            }
            return null;
        }
        return version.getVersion();
    }

    private String writeBody(String period, String scope, String versionLabel,
                             ReportTemplate template,
                             List<String> sections, List<ReportMetric> metrics,
                             List<FindingVO> findings, List<ActionVO> actions,
                             List<KnowledgeVO> knowledge) {
        try {
            return objectMapper.writeValueAsString(new ReportBody(period, scope, versionLabel,
                    new TemplateInfo(template == null ? null : template.getId(),
                            template == null ? null : template.getName(),
                            template == null ? null : template.getVersion()),
                    sections, metrics, findings, actions, knowledge));
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to build report body");
        }
    }

    private String writeSections(List<String> sections) {
        try {
            return objectMapper.writeValueAsString(sections);
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to serialize report sections");
        }
    }

    private List<String> sections(Report report) {
        if (!StringUtils.hasText(report.getSectionCodes())) {
            return ReportSections.ALL;
        }
        try {
            List<String> parsed = objectMapper.readValue(report.getSectionCodes(),
                    new TypeReference<List<String>>() {
                    });
            return ReportSections.normalize(parsed);
        } catch (Exception e) {
            return ReportSections.ALL;
        }
    }

    private JsonNode readBody(Report report) {
        try {
            return objectMapper.readTree(report.getJsonBody() == null ? "{}" : report.getJsonBody());
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to read report snapshot");
        }
    }

    private static Map<String, BigDecimal> metricValues(JsonNode node) {
        Map<String, BigDecimal> values = new HashMap<>();
        JsonNode metrics = node.path("metrics");
        if (metrics.isArray()) {
            for (JsonNode metric : metrics) {
                String code = metric.path("code").asText(null);
                JsonNode value = metric.path("value");
                if (code != null && value.isNumber()) {
                    values.put(code, value.decimalValue());
                }
            }
        }
        return values;
    }

    private static int findingCount(JsonNode node) {
        JsonNode findings = node.path("findings");
        return findings.isArray() ? findings.size() : 0;
    }

    private static ReportCompareVO.ReportSummary summary(Report report, JsonNode node,
                                                          List<String> sections) {
        JsonNode template = node.path("template");
        return new ReportCompareVO.ReportSummary(report.getId(), report.getPeriod(),
                template.path("name").asText(report.getTemplateName()),
                template.path("version").isNumber() ? template.path("version").asInt()
                        : report.getTemplateVersion(),
                node.path("datasetVersion").asText(null),
                sections);
    }

    private static ReportVO toVO(Report report, String versionLabel, List<String> sections) {
        return new ReportVO(report.getId(), report.getPeriod(), report.getScope(),
                report.getStatus(), versionLabel, report.getTemplateId(),
                report.getTemplateName(), report.getTemplateVersion(), sections,
                report.getJsonBody(), report.getCreatedAt(), report.getReviewStatus(),
                report.getReviewedBy(), report.getReviewedAt(), report.getPublishedAt());
    }

    private static String renderHtml(String period, String scope, String version,
                                     ReportTemplate template,
                                     List<String> sections, List<ReportMetric> metrics,
                                     List<FindingVO> findings, List<ActionVO> actions,
                                     List<PackManifest.ReportChapter> chapters,
                                     List<KnowledgeVO> knowledge) {
        StringBuilder html = new StringBuilder();
        html.append("<!doctype html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\">")
                .append("<title>Operations report</title>")
                .append("<style>body{font-family:system-ui,sans-serif;margin:24px;color:#222}")
                .append("table{border-collapse:collapse;min-width:420px}")
                .append("th,td{border:1px solid #ddd;padding:8px 12px;text-align:left}")
                .append("th{background:#fafafa}</style></head><body>")
                .append("<h1>Operations report</h1>");
        if (sections.contains(ReportSections.SUMMARY)) {
            html.append("<p>Period: ").append(escape(period))
                    .append(" · Scope: ").append(escape(scope))
                    .append(" · Dataset: ").append(escape(version == null ? "-" : version));
            if (template != null) {
                html.append(" · Template: ").append(escape(template.getName()))
                        .append(" v").append(template.getVersion());
            }
            html.append("</p>");
        }
        if (sections.contains(ReportSections.METRICS)) {
            html.append("<h2>Metrics</h2><table><thead><tr><th>Metric</th><th>Value</th>")
                    .append("<th>Unit</th></tr></thead><tbody>");
            for (ReportMetric metric : metrics) {
                html.append("<tr><td>").append(escape(metric.code()))
                        .append("</td><td>").append(metric.value() == null ? "-" : metric.value())
                        .append("</td><td>").append(escape(metric.unit()))
                        .append("</td></tr>");
            }
            html.append("</tbody></table>");
        }
        if (sections.contains(ReportSections.FINDINGS)) {
            html.append("<h2>Items to verify</h2><table><thead><tr><th>Rule</th><th>Object</th>")
                    .append("<th>Amount</th><th>Status</th></tr></thead><tbody>");
            for (FindingVO finding : findings) {
                html.append("<tr><td>").append(escape(finding.ruleId()))
                        .append("</td><td>").append(escape(finding.objectKey()))
                        .append("</td><td>").append(finding.amount() == null ? "-" : finding.amount())
                        .append("</td><td>").append(escape(finding.status()))
                        .append("</td></tr>");
            }
            html.append("</tbody></table>");
        }
        if (sections.contains(ReportSections.ACTIONS)) {
            html.append("<h2>Actions</h2><table><thead><tr><th>Title</th><th>Owner</th>")
                    .append("<th>Due</th><th>Status</th></tr></thead><tbody>");
            for (ActionVO action : actions) {
                html.append("<tr><td>").append(escape(action.title()))
                        .append("</td><td>").append(escape(action.owner()))
                        .append("</td><td>").append(action.dueDate() == null ? "-" : action.dueDate())
                        .append("</td><td>").append(escape(action.status()))
                        .append("</td></tr>");
            }
            html.append("</tbody></table>");
        }
        renderCustomChapters(html, sections, chapters, metrics);
        if (knowledge != null && !knowledge.isEmpty()) {
            html.append("<h2>Reference knowledge</h2><ul>");
            for (KnowledgeVO item : knowledge) {
                html.append("<li><strong>").append(escape(item.title())).append("</strong>");
                if (item.summary() != null && !item.summary().isBlank()) {
                    html.append(" — ").append(escape(item.summary()));
                }
                html.append("</li>");
            }
            html.append("</ul>");
        }
        html.append("<p style=\"color:#888;font-size:12px\">")
                .append("Generated from imported data. Verify metric definitions and evidence before use.")
                .append("</p></body></html>");
        return html.toString();
    }

    /** Renders pack chapters whose codes are not one of the built-in sections. */
    private static void renderCustomChapters(StringBuilder html, List<String> sections,
                                             List<PackManifest.ReportChapter> chapters,
                                             List<ReportMetric> metrics) {
        for (PackManifest.ReportChapter chapter : chapters) {
            if (chapter.code() == null || ReportSections.ALL.contains(chapter.code())
                    || !sections.contains(chapter.code())) {
                continue;
            }
            html.append("<h2>").append(escape(chapter.title() == null
                    ? chapter.code() : chapter.title())).append("</h2>");
            List<String> codes = chapter.metricCodes();
            if (codes == null || codes.isEmpty()) {
                html.append("<p>-</p>");
                continue;
            }
            html.append("<table><thead><tr><th>Metric</th><th>Value</th><th>Unit</th>")
                    .append("</tr></thead><tbody>");
            for (String code : codes) {
                ReportMetric metric = findMetric(metrics, code);
                html.append("<tr><td>").append(escape(code)).append("</td><td>")
                        .append(metric == null || metric.value() == null ? "-" : metric.value())
                        .append("</td><td>").append(metric == null ? "" : escape(metric.unit()))
                        .append("</td></tr>");
            }
            html.append("</tbody></table>");
        }
    }

    private static ReportMetric findMetric(List<ReportMetric> metrics, String code) {
        for (ReportMetric metric : metrics) {
            if (metric.code() != null && metric.code().equals(code)) {
                return metric;
            }
        }
        return null;
    }

    private static String escape(String value) {
        return value == null ? "" : HtmlUtils.htmlEscape(value);
    }

    private record ReportMetric(String code, String unit, BigDecimal value) {
    }

    private record TemplateInfo(Long id, String name, Integer version) {
    }

    private record ReportBody(String period, String scope, String datasetVersion,
                              TemplateInfo template,
                              List<String> sections, List<ReportMetric> metrics,
                              List<FindingVO> findings, List<ActionVO> actions,
                              List<KnowledgeVO> knowledge) {
    }
}
