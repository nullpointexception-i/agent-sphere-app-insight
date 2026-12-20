package com.buukle.agent.insight.module.report.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.action.dto.ActionVO;
import com.buukle.agent.insight.module.action.service.ActionService;
import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.service.DatasetService;
import com.buukle.agent.insight.module.finding.dto.FindingVO;
import com.buukle.agent.insight.module.finding.service.FindingService;
import com.buukle.agent.insight.module.knowledge.dto.KnowledgeVO;
import com.buukle.agent.insight.module.knowledge.service.KnowledgeService;
import com.buukle.agent.insight.module.metric.dto.MetricBasis;
import com.buukle.agent.insight.module.metric.dto.MetricComparisonVO;
import com.buukle.agent.insight.module.metric.dto.MetricResultStatus;
import com.buukle.agent.insight.module.metric.dto.PackMetricResultVO;
import com.buukle.agent.insight.module.metric.service.MetricResultService;
import com.buukle.agent.insight.module.report.dto.ReportCompareVO;
import com.buukle.agent.insight.module.report.dto.ReportCreateDTO;
import com.buukle.agent.insight.module.report.dto.ReportSections;
import com.buukle.agent.insight.module.report.dto.ReportReviewVO;
import com.buukle.agent.insight.pack.PackBindingService;
import com.buukle.agent.insight.pack.PackManifest;
import com.buukle.agent.insight.pack.PackRegistry;
import com.buukle.agent.insight.pack.dto.PackBindingVO;
import com.buukle.agent.insight.module.report.dto.ReportVO;
import com.buukle.agent.insight.module.report.entity.Report;
import com.buukle.agent.insight.module.report.entity.ReportTemplate;
import com.buukle.agent.insight.module.report.mapper.ReportMapper;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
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
    private static final String LEGACY_TEMPLATE_PERSPECTIVE = "LEGACY";
    private static final String STATUS_REVIEWED = "REVIEWED";
    private static final String STATUS_PUBLISHED = "PUBLISHED";
    private static final String STATUS_ARCHIVED = "ARCHIVED";
    private static final Set<String> REVIEW_STATUSES =
            Set.of(STATUS_DRAFT, STATUS_REVIEWED, STATUS_PUBLISHED, STATUS_ARCHIVED);
    private static final int LIST_LIMIT = 50;
    private static final String LEGACY_PERSPECTIVE = "LEGACY";
    private static final List<String> METRIC_CODES = List.of(
            "SALES_REVENUE", "DIRECT_COST", "GROSS_MARGIN", "VARIABLE_COST",
            "EXPENSE_RATE", "OPERATING_PROFIT", "AOV", "REFUND_RATE", "REPURCHASE_RATE",
            "INVENTORY_TURNOVER_DAYS", "PICKING_ACCURACY", "SKU_AVG_CONTRIBUTION",
            "SALES_REVENUE_ATTAINMENT", "OPERATING_PROFIT_ATTAINMENT");

    private final ReportMapper reportMapper;
    private final DatasetService datasets;
    private final MetricResultService metricResults;
    private final FindingService findingService;
    private final ActionService actionService;
    private final ReportTemplateService templateService;
    private final PackBindingService packBindingService;
    private final PackRegistry packRegistry;
    private final KnowledgeService knowledgeService;
    private final ObjectMapper objectMapper;
    private final ReportReleaseCheckService releaseChecks;

    @Autowired
    public ReportService(ReportMapper reportMapper, DatasetService datasets,
                         MetricResultService metricResults, FindingService findingService,
                         ActionService actionService, ReportTemplateService templateService,
                         PackBindingService packBindingService, PackRegistry packRegistry,
                         KnowledgeService knowledgeService, ObjectMapper objectMapper,
                         ReportReleaseCheckService releaseChecks) {
        this.reportMapper = reportMapper;
        this.datasets = datasets;
        this.metricResults = metricResults;
        this.findingService = findingService;
        this.actionService = actionService;
        this.templateService = templateService;
        this.packBindingService = packBindingService;
        this.packRegistry = packRegistry;
        this.knowledgeService = knowledgeService;
        this.objectMapper = objectMapper;
        this.releaseChecks = releaseChecks;
    }

    public ReportService(ReportMapper reportMapper, DatasetService datasets,
                         MetricResultService metricResults, FindingService findingService,
                         ActionService actionService, ReportTemplateService templateService,
                         PackBindingService packBindingService, PackRegistry packRegistry,
                         KnowledgeService knowledgeService, ObjectMapper objectMapper) {
        this(reportMapper, datasets, metricResults, findingService, actionService, templateService,
                packBindingService, packRegistry, knowledgeService, objectMapper,
                new ReportReleaseCheckService(objectMapper));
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
        List<String> requestedSections = ReportSections.normalize(request.sections());
        DatasetVersionVO version = datasets.version(request.datasetVersionId(), tenantId);
        DatasetService.requirePublishedMonth(version, period);
        datasets.requireReleaseIdentity(tenantId, version);
        String versionLabel = version.version();
        ReportTemplate template = request.templateId() == null ? null
                : templateService.requireTemplate(request.templateId(), tenantId);
        if (template != null && LEGACY_TEMPLATE_PERSPECTIVE.equalsIgnoreCase(template.getPerspective())) {
            throw new IllegalArgumentException(
                    "legacy report template requires a current perspective template");
        }
        List<String> sections = template != null && request.sections() == null
                ? templateService.sections(template)
                : requestedSections;

        if (ReportPerspectiveCatalog.perspectives().stream().anyMatch(perspective ->
                (template != null && perspective.code().equals(template.getPerspective()))
                        || sections.stream().anyMatch(perspective.sections()::contains))) {
            throw new IllegalArgumentException("monthly report chapters require confirmed generation");
        }
        PackManifest manifest = reportPack(tenantId, request.packCode());
        List<PackManifest.ReportChapter> chapters = manifest.reportChapters();
        List<ReportMetric> metrics = metrics(request, tenantId, scope, manifest, sections);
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
                metrics, findings, actions, chapters, knowledge, templateTitles(template)));
        report.setCreatedBy(userId);
        report.setCreatedByName(username);
        report.setCreatedAt(LocalDateTime.now());
        reportMapper.insert(report);
        for (KnowledgeVO item : knowledge) {
            knowledgeService.recordUsage(item.id(), tenantId, userId, username, "REPORT");
        }
        return toVO(report, readBody(report), versionLabel);
    }

    public List<ReportVO> list(Long tenantId, String period) {
        return list(tenantId, period, null, null, null);
    }

    public List<ReportVO> list(Long tenantId, String period, String perspective, String reviewStatus, Long beforeId) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        String view = StringUtils.hasText(perspective) ? perspective.trim() : null;
        if (view != null && !LEGACY_PERSPECTIVE.equals(view)) {
            view = ReportPerspectiveCatalog.require(view).code();
        }
        List<Report> reports = reportMapper.selectList(Wrappers.<Report>lambdaQuery()
                .eq(Report::getTenantId, tenantId)
                .eq(Report::getDeleteFlag, false)
                .eq(StringUtils.hasText(period), Report::getPeriod,
                        period == null ? null : period.trim())
                .apply(view != null, "COALESCE(json_body ->> 'perspective', {0}) = {1}", LEGACY_PERSPECTIVE, view)
                .apply(StringUtils.hasText(reviewStatus), "COALESCE(review_status, {0}) = {1}", STATUS_DRAFT, reviewStatus)
                .lt(beforeId != null, Report::getId, beforeId)
                .orderByDesc(Report::getId)
                .last("LIMIT " + LIST_LIMIT));
        Map<Long, String> versionLabels = datasets.versionLabels(
                reports.stream().map(Report::getDatasetVersionId).toList(), tenantId);
        return reports.stream()
                .map(report -> toVO(report, readBody(report), versionLabel(versionLabels, report)))
                .toList();
    }

    public ReportVO get(Long id, Long tenantId) {
        return savedReport(require(id, tenantId), tenantId);
    }

    @Transactional(readOnly = true)
    public ReportReviewVO reviewReadiness(Long id, Long tenantId) {
        return releaseChecks.check(require(id, tenantId));
    }

    @Transactional
    public ReportVO updateReview(Long id, String status, Long tenantId, Long userId) {
        String normalized = status == null ? "" : status.trim().toUpperCase();
        if (!REVIEW_STATUSES.contains(normalized)) {
            throw new IllegalArgumentException("unsupported report review status: " + status);
        }
        Report report = require(id, tenantId);
        String current = StringUtils.hasText(report.getReviewStatus())
                ? report.getReviewStatus().trim().toUpperCase() : STATUS_DRAFT;
        if (normalized.equals(current)) {
            return savedReport(report, tenantId);
        }
        if (MonthlyReportService.GenerationStatus.GENERATING.name().equals(report.getStatus())
                || MonthlyReportService.GenerationStatus.FAILED.name().equals(report.getStatus())) {
            throw new IllegalArgumentException("unverified monthly report cannot be reviewed or published");
        }
        if (STATUS_REVIEWED.equals(normalized)) {
            releaseChecks.requireReviewable(report);
        } else if (STATUS_PUBLISHED.equals(normalized)) {
            if (!STATUS_REVIEWED.equals(current)) {
                throw new IllegalArgumentException(ReportReleaseCheckService.REPORT_NOT_REVIEWED);
            }
            releaseChecks.requirePublishable(report);
        } else if (STATUS_PUBLISHED.equals(current)) {
            throw new IllegalArgumentException("published report is read-only");
        }
        report.setReviewStatus(normalized);
        report.setReviewedBy(userId);
        report.setReviewedAt(LocalDateTime.now());
        if (STATUS_PUBLISHED.equals(normalized)) {
            report.setPublishedAt(LocalDateTime.now());
        } else {
            report.setPublishedAt(null);
        }
        report.setHtmlBody(ReportHtmlExport.withReviewState(report.getHtmlBody(), normalized));
        report.setUpdatedAt(LocalDateTime.now());
        reportMapper.updateById(report);
        return savedReport(report, tenantId);
    }

    public String html(Long id, Long tenantId) {
        return html(id, tenantId, null);
    }

    /** Returns the saved snapshot with an optional one-time reporter footer. */
    public String html(Long id, Long tenantId, String reporter) {
        Report report = require(id, tenantId);
        if (MonthlyReportService.GenerationStatus.GENERATING.name().equals(report.getStatus())) {
            throw new IllegalArgumentException("monthly report generation pending");
        }
        String saved = report.getHtmlBody();
        if (!StringUtils.hasText(saved)) {
            // Legacy JSON can contain raw object keys and evidence; never dump it into a download.
            JsonNode body = readBody(report);
            StringBuilder html = new StringBuilder("<!doctype html><html><head><meta charset=\"utf-8\"></head><body>");
            html.append("<h1>").append(escape(report.getPeriod())).append("</h1><p>")
                    .append(escape(report.getScope())).append(" · ")
                    .append(escape(body.path("datasetVersion").asText(""))).append("</p>");
            for (JsonNode metric : body.path("metrics")) {
                html.append("<p>").append(escape(metric.path("code").asText(""))).append(": ")
                        .append(escape(metric.path("value").asText("-"))).append(' ')
                        .append(escape(metric.path("unit").asText(""))).append("</p>");
            }
            saved = html.append("</body></html>").toString();
        }
        return ReportHtmlExport.appendReporter(saved, reporter);
    }

    /** Compares a report snapshot against another saved snapshot. */
    public ReportCompareVO compare(Long id, Long againstId, Long tenantId) {
        if (id != null && id.equals(againstId)) {
            throw new IllegalArgumentException("select two different report snapshots");
        }
        Report target = require(id, tenantId);
        Report base = require(againstId, tenantId);
        String pending = MonthlyReportService.GenerationStatus.GENERATING.name();
        if (pending.equals(target.getStatus()) || pending.equals(base.getStatus())) {
            throw new IllegalArgumentException("monthly report generation pending");
        }
        JsonNode targetNode = readBody(target);
        JsonNode baseNode = readBody(base);
        return ReportSnapshotComparison.compare(toVO(base, baseNode, null), baseNode,
                toVO(target, targetNode, null), targetNode);
    }

    private List<ReportMetric> metrics(ReportCreateDTO request, Long tenantId, String scope,
                                       PackManifest manifest, List<String> sections) {
        Set<String> codes = new LinkedHashSet<>();
        for (PackManifest.ReportChapter chapter : manifest.reportChapters()) {
            if (sections.contains(chapter.code())) {
                codes.addAll(chapter.metricCodes());
            }
        }
        if (codes.isEmpty() && sections.contains(ReportSections.METRICS)) {
            codes.addAll(METRIC_CODES);
        }
        List<PackMetricResultVO> results = metricResults.performance(tenantId, manifest.code(),
                request.datasetVersionId(), request.period(), scope, request.metricResultIds());
        if (request.metricResultIds() != null) {
            results.stream().map(PackMetricResultVO::metricCode).filter(StringUtils::hasText)
                    .forEach(codes::add);
        }
        if (!codes.isEmpty() && results.stream().noneMatch(result ->
                codes.contains(result.metricCode()) && result.value() != null)) {
            throw new IllegalArgumentException("no computed metric results for this report");
        }
        Map<String, ReportMetric> byCode = new HashMap<>();
        for (PackMetricResultVO result : results) {
            byCode.put(result.metricCode(), new ReportMetric(result));
        }
        return codes.stream().map(code -> byCode.containsKey(code)
                ? byCode.get(code) : ReportMetric.notExecuted(code)).toList();
    }

    PackManifest reportPack(Long tenantId, String packCode) {
        List<PackBindingVO> active = packBindingService.list(tenantId).stream()
                .filter(binding -> STATUS_PACK_ACTIVE.equals(binding.status()))
                .filter(binding -> !StringUtils.hasText(packCode) || packCode.equals(binding.packCode()))
                .toList();
        if (active.size() != 1) {
            throw new IllegalArgumentException("a single active report pack is required");
        }
        return packRegistry.require(active.getFirst().packCode());
    }

    private List<ActionVO> actions(Long datasetVersionId, Long tenantId) {
        return actionService.list(tenantId, null).stream()
                .filter(action -> datasetVersionId != null
                        && datasetVersionId.equals(action.datasetVersionId()))
                .toList();
    }

    Report require(Long id, Long tenantId) {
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

    private ReportVO savedReport(Report report, Long tenantId) {
        JsonNode body = readBody(report);
        Long id = report.getDatasetVersionId();
        String fallback = id == null || body.hasNonNull("datasetVersion") ? null
                : datasets.versionLabels(List.of(id), tenantId).get(id);
        return toVO(report, body, fallback);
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
                            template == null ? null : template.getVersion(),
                            templateTitles(template),
                            templateParams(template)),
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

    private List<String> savedSections(Report report, JsonNode body) {
        JsonNode recorded = body.path("sections");
        if (!recorded.isArray() && StringUtils.hasText(report.getSectionCodes())) {
            try {
                recorded = objectMapper.readTree(report.getSectionCodes());
            } catch (java.io.IOException ignored) {
                return Collections.emptyList();
            }
        }
        // Missing pre-template metadata is not evidence that all current defaults were selected.
        List<String> codes = new ArrayList<>();
        if (recorded.isArray()) {
            for (JsonNode section : recorded) {
                if (StringUtils.hasText(section.textValue())) codes.add(section.textValue());
            }
        }
        return codes;
    }

    private JsonNode readBody(Report report) {
        try {
            return objectMapper.reader().with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                    .readTree(report.getJsonBody() == null ? "{}" : report.getJsonBody());
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to read report snapshot");
        }
    }

    private ReportVO toVO(Report report, JsonNode body, String fallbackVersion) {
        JsonNode template = body.path("template");
        List<String> codes = savedSections(report, body);
        Map<String, String> titles = new HashMap<>();
        for (String code : codes) {
            JsonNode title = template.path("sectionTitles").path(code);
            if (title.isTextual() && StringUtils.hasText(title.textValue())) {
                titles.put(code, title.textValue());
            }
        }
        return new ReportVO(report.getId(), report.getPeriod(), report.getScope(),
                report.getStatus(), body.path("datasetVersion").asText(fallbackVersion), report.getTemplateId(),
                template.path("name").asText(report.getTemplateName()),
                template.path("version").isNumber() ? Integer.valueOf(template.path("version").intValue())
                        : report.getTemplateVersion(),
                codes, report.getJsonBody(), report.getCreatedAt(), report.getReviewStatus(),
                report.getReviewedBy(), report.getReviewedAt(), report.getPublishedAt(),
                body.path("perspective").asText(LEGACY_PERSPECTIVE), report.getDatasetVersionId(),
                report.getCreatedByName(), titles);
    }

    private static String renderHtml(String period, String scope, String version,
                                     ReportTemplate template,
                                     List<String> sections, List<ReportMetric> metrics,
                                     List<FindingVO> findings, List<ActionVO> actions,
                                     List<PackManifest.ReportChapter> chapters,
                                     List<KnowledgeVO> knowledge,
                                     Map<String, String> sectionTitles) {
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
            html.append("<h2>Metrics</h2>");
            renderMetrics(html, metrics);
        }
        if (sections.contains(ReportSections.FINDINGS)) {
            html.append("<h2>Items to verify</h2><table><thead><tr><th>Rule</th><th>Count</th>")
                    .append("</tr></thead><tbody>");
            Map<String, Integer> counts = new java.util.LinkedHashMap<>();
            for (FindingVO finding : findings) {
                counts.merge(finding.ruleId(), 1, Integer::sum);
            }
            counts.forEach((rule, count) -> html.append("<tr><td>").append(escape(rule))
                    .append("</td><td>").append(count).append("</td></tr>"));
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
        renderCustomChapters(html, sections, chapters, metrics, sectionTitles);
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
                                             List<ReportMetric> metrics,
                                             Map<String, String> sectionTitles) {
        for (PackManifest.ReportChapter chapter : chapters) {
            if (chapter.code() == null || ReportSections.ALL.contains(chapter.code())
                    || !sections.contains(chapter.code())) {
                continue;
            }
            String title = sectionTitles.get(chapter.code());
            html.append("<h2>").append(escape(StringUtils.hasText(title) ? title
                    : chapter.title() == null ? chapter.code() : chapter.title())).append("</h2>");
            List<String> codes = chapter.metricCodes();
            if (codes == null || codes.isEmpty()) {
                html.append("<p>-</p>");
                continue;
            }
            renderMetrics(html, metrics.stream().filter(metric -> codes.contains(metric.code())).toList());
        }
    }

    private static void renderMetrics(StringBuilder html, List<ReportMetric> metrics) {
        html.append("<table><thead><tr><th>Metric</th><th>Value</th><th>Unit</th>")
                .append("<th>Status / reason</th><th>Result / basis</th></tr></thead><tbody>");
        for (ReportMetric metric : metrics) {
            html.append("<tr><td>").append(escape(metric.code()))
                    .append("</td><td>").append(metric.displayValue())
                    .append("</td><td>").append(escape(metric.unit()))
                    .append("</td><td>").append(escape(metric.status()));
            if (metric.reason() != null) {
                html.append(": ").append(escape(metric.reason()));
            }
            html.append("</td><td>");
            if (metric.resultId() != null) {
                html.append("#").append(metric.resultId()).append(" · ").append(escape(metric.period()))
                        .append(" · As of ").append(escape(metric.asOf()))
                        .append(" · ").append(escape(metric.scopeType()))
                        .append(" · Dataset #").append(metric.datasetVersionId())
                        .append(" · ").append(escape(metric.packCode()))
                        .append(" v").append(escape(metric.metricVersion()))
                        .append(" · ").append(escape(metric.formulaSnapshot()));
            }
            html.append("</td></tr>");
        }
        html.append("</tbody></table>");
    }

    private Map<String, String> templateTitles(ReportTemplate template) {
        if (template == null) {
            return Collections.emptyMap();
        }
        Map<String, String> titles = templateService.sectionTitles(template);
        return titles == null ? Collections.emptyMap() : titles;
    }

    private Map<String, Object> templateParams(ReportTemplate template) {
        if (template == null) {
            return Collections.emptyMap();
        }
        Map<String, Object> params = templateService.displayParams(template);
        return params == null ? Collections.emptyMap() : params;
    }

    private static String escape(String value) {
        return value == null ? "" : HtmlUtils.htmlEscape(value);
    }

    record ReportMetric(String code, String unit, BigDecimal value, Long resultId,
                                String packCode, String metricVersion, Long datasetVersionId,
                                String period, String asOf, String scopeType, String scopeKey,
                                String formulaSnapshot, String status, String reason, MetricBasis basis,
                                BigDecimal numerator, BigDecimal denominator, MonthlySnapshot.Comparison comparison) {
        ReportMetric(String code, String unit, BigDecimal value, Long resultId,
                     String packCode, String metricVersion, Long datasetVersionId,
                     String period, String asOf, String scopeType, String scopeKey,
                     String formulaSnapshot, String status, String reason, MetricBasis basis,
                     BigDecimal numerator, BigDecimal denominator) {
            this(code, unit, value, resultId, packCode, metricVersion, datasetVersionId, period, asOf,
                    scopeType, scopeKey, formulaSnapshot, status, reason, basis, numerator, denominator, null);
        }

        ReportMetric(PackMetricResultVO result) {
            this(result.metricCode(), result.unit(), result.value(), result.id(), result.packCode(),
                    result.metricVersion(), result.datasetVersionId(), result.period(),
                    result.asOf().toString(), result.scopeType(), result.scopeKey(),
                    result.formulaSnapshot(), result.status(), result.reason(), result.basis(),
                    result.numerator(), result.denominator(), null);
        }

        ReportMetric withComparison(MetricComparisonVO value) {
            return new ReportMetric(code, unit, this.value, resultId, packCode, metricVersion,
                    datasetVersionId, period, asOf, scopeType, scopeKey, formulaSnapshot, status,
                    reason, basis, numerator, denominator, MonthlySnapshot.Comparison.from(value));
        }

        private String displayValue() {
            if (value == null) {
                return "-";
            }
            final String ratio = "RATIO";
            final int percentShift = 2;
            final int fractionDigits = 2;
            return ratio.equals(unit)
                    ? value.movePointRight(percentShift).setScale(fractionDigits, RoundingMode.HALF_UP)
                            .toPlainString() + "%"
                    : value.stripTrailingZeros().toPlainString();
        }

        private static ReportMetric notExecuted(String code) {
            String reason = "No matching result";
            return new ReportMetric(code, null, null, null, null, null, null, null, null, null,
                    null, null, MetricResultStatus.NOT_EXECUTED.name(), reason, null, null, null);
        }
    }

    private record TemplateInfo(Long id, String name, Integer version,
                                Map<String, String> sectionTitles,
                                Map<String, Object> displayParams) {
    }

    private record ReportBody(String period, String scope, String datasetVersion,
                              TemplateInfo template,
                              List<String> sections, List<ReportMetric> metrics,
                              List<FindingVO> findings, List<ActionVO> actions,
                              List<KnowledgeVO> knowledge) {
    }
}
