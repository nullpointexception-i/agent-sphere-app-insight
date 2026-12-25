package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.audit.service.AuditActions;
import com.buukle.agent.insight.module.audit.service.AuditService;
import com.buukle.agent.insight.module.dataset.mapper.LedgerRowMapper;
import com.buukle.agent.insight.module.dataset.service.LedgerReleaseService;
import com.buukle.agent.insight.module.datasource.service.LedgerWorkbookImportService;
import com.buukle.agent.insight.module.job.service.JobService;
import com.buukle.agent.insight.module.metric.entity.MetricResult;
import com.buukle.agent.insight.module.metric.service.MetricGoalService;
import com.buukle.agent.insight.module.metric.service.MetricResultService;
import com.buukle.agent.insight.module.report.dto.MonthlyReportRequest;
import com.buukle.agent.insight.module.report.dto.MonthlyReportRetryRequest;
import com.buukle.agent.insight.module.report.dto.ReportVO;
import com.buukle.agent.insight.module.report.entity.Report;
import com.buukle.agent.insight.module.report.mapper.ReportMapper;
import com.buukle.agent.insight.pack.PackManifest;
import com.buukle.agent.insight.pack.PackRegistry;
import com.buukle.agent.insight.security.dto.AsClaims;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.YearMonth;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Deterministic monthly report generation: freeze the released month, compose every chapter
 * from frozen facts and registered rules, and persist the snapshot. No AS involvement.
 */
@Service
public class MonthlyReportService {

    private static final Logger LOG = LoggerFactory.getLogger(MonthlyReportService.class);

    private static final String STATUS_GENERATING = "GENERATING";
    private static final String STATUS_DRAFT = "DRAFT";
    private static final String STATUS_FAILED = "FAILED";
    private static final String OBJECT_TYPE = "report";
    private static final String COMPUTED_DRILL_PREFIX = "computed:";
    private static final List<String> CORE_SERIES_CODES =
            List.of("REV", "GM", "OP", "OP_RATE", "COGS", "ADMIN", "RD", "CASH");

    private final ReportMapper mapper;
    private final ReportCatalogService catalog;
    private final LedgerReleaseService releases;
    private final MetricResultService results;
    private final MetricGoalService goals;
    private final LedgerRowMapper ledgerRows;
    private final PackRegistry packs;
    private final JobService jobs;
    private final AuditService audit;
    private final ObjectMapper json;
    private final ReportChapterComposer composer;
    private final ReportService reports;

    public MonthlyReportService(ReportMapper mapper, ReportCatalogService catalog,
                                LedgerReleaseService releases, MetricResultService results,
                                MetricGoalService goals, LedgerRowMapper ledgerRows,
                                PackRegistry packs, JobService jobs, AuditService audit,
                                ObjectMapper json, ReportChapterComposer composer,
                                ReportService reports) {
        this.mapper = mapper;
        this.catalog = catalog;
        this.releases = releases;
        this.results = results;
        this.goals = goals;
        this.ledgerRows = ledgerRows;
        this.packs = packs;
        this.jobs = jobs;
        this.audit = audit;
        this.json = json;
        this.composer = composer;
        this.reports = reports;
    }

    /** Validate the selection, freeze inputs and enqueue the composition job. */
    @Transactional
    public ReportVO submit(MonthlyReportRequest request, AsClaims claims) {
        Long tenant = claims.tenantId();
        PackManifest.ReportTemplate template = catalog.template(request.perspective());
        if (template == null || !template.isEnabled()) {
            throw new IllegalArgumentException("perspective is not implemented in this phase");
        }
        var review = releases.review(tenant, request.period());
        if (review.current() == null) {
            throw new IllegalArgumentException("business month has no published data version");
        }
        List<PackManifest.ReportChapter> selected = selectChapters(template, request.sections());
        Map<String, ReportChapterComposer.FrozenMetric> metrics = freezeMetrics(tenant, request.period(),
                selected);
        Map<String, List<ReportChapterComposer.MonthPoint>> series = freezeSeries(tenant, request.period());
        List<MonthlySnapshot.Chapter> chapters = new ArrayList<>();
        for (PackManifest.ReportChapter chapter : selected) {
            chapters.add(MonthlySnapshot.Chapter.pending(chapter.code(), chapter.componentKey(),
                    chapter.title(), chapter.shortTitle() == null ? chapter.title() : chapter.shortTitle()));
        }
        MonthlySnapshot snapshot = new MonthlySnapshot(
                request.requestId() == null ? UUID.randomUUID() : request.requestId(),
                request.period(), template.scope(), template.code(), template.name(),
                review.current().datasetVersionId(), review.current().version(), claims.username(),
                selected.stream().map(PackManifest.ReportChapter::code).toList(),
                metrics, series, chapters, null);
        Report report = new Report();
        report.setTenantId(tenant);
        report.setPeriod(request.period());
        report.setScope(template.scope());
        report.setPerspective(template.code());
        report.setStatus(STATUS_GENERATING);
        report.setDatasetVersionId(review.current().datasetVersionId());
        report.setTemplateName(template.name());
        report.setSectionCodes(writeJson(selected.stream().map(PackManifest.ReportChapter::code).toList()));
        report.setJsonBody(writeJson(snapshot));
        report.setReviewStatus("DRAFT");
        report.setCreatedBy(claims.userId());
        report.setCreatedByName(claims.username());
        mapper.insert(report);
        Long jobId = jobs.enqueueMonthlyReport(report.getId(), tenant, claims.userId(),
                claims.username());
        report.setJsonBody(writeJson(snapshot.withJob(jobId)));
        mapper.updateById(report);
        audit.record(tenant, claims.userId(), claims.username(), AuditActions.REPORT_CREATE,
                OBJECT_TYPE, String.valueOf(report.getId()), Map.of("period", request.period(),
                        "perspective", template.code()));
        return reports.toVO(report);
    }

    /** Compose every pending chapter from the frozen snapshot; invoked by the job worker. */
    @Transactional
    public void generate(Long reportId, Long tenant, Long user, Long jobId) {
        Report report = require(reportId, tenant);
        MonthlySnapshot snapshot = readSnapshot(report);
        List<MonthlySnapshot.Chapter> chapters = composeAll(snapshot, tenant, null);
        report.setJsonBody(writeJson(snapshot.withChapters(chapters)));
        report.setStatus(chapters.stream().anyMatch(chapter ->
                chapter.status() == MonthlySnapshot.ChapterStatus.FAILED) ? STATUS_FAILED : STATUS_DRAFT);
        mapper.updateById(report);
        audit.record(tenant, user, report.getCreatedByName(), AuditActions.REPORT_CREATE, OBJECT_TYPE,
                String.valueOf(reportId), Map.of("chapters", chapters.size()));
    }

    /** Re-freeze inputs from the current published release and recompose the selected chapters. */
    @Transactional
    public ReportVO retry(Long id, MonthlyReportRetryRequest request, AsClaims claims) {
        Long tenant = claims.tenantId();
        Report report = require(id, tenant);
        MonthlySnapshot snapshot = readSnapshot(report);
        PackManifest.ReportTemplate template = catalog.template(snapshot.perspective());
        List<PackManifest.ReportChapter> selected = selectChapters(template, request.sections());
        Map<String, ReportChapterComposer.FrozenMetric> metrics = freezeMetrics(tenant, snapshot.period(),
                selected);
        Map<String, List<ReportChapterComposer.MonthPoint>> series = freezeSeries(tenant, snapshot.period());
        MonthlySnapshot refreshed = new MonthlySnapshot(snapshot.requestId(), snapshot.period(),
                snapshot.scope(), snapshot.perspective(), snapshot.perspectiveName(),
                snapshot.datasetVersionId(), snapshot.datasetVersion(), snapshot.subject(),
                snapshot.sections(), metrics, series, snapshot.chapters(), snapshot.jobId());
        List<MonthlySnapshot.Chapter> chapters = composeAll(refreshed, tenant,
                selected.stream().map(PackManifest.ReportChapter::code).collect(
                        java.util.stream.Collectors.toSet()));
        report.setJsonBody(writeJson(refreshed.withChapters(chapters)));
        report.setStatus(STATUS_DRAFT);
        mapper.updateById(report);
        audit.record(tenant, claims.userId(), claims.username(), AuditActions.REPORT_RETRY, OBJECT_TYPE,
                String.valueOf(id), Map.of("sections", chapters.size()));
        return reports.toVO(report);
    }

    private List<MonthlySnapshot.Chapter> composeAll(MonthlySnapshot snapshot, Long tenant,
                                                     Set<String> only) {
        PackManifest manifest = packs.require(LedgerWorkbookImportService.LEDGER_PACK);
        LedgerFactReader reader = new LedgerFactReader(tenant, manifest, ledgerRows, releases, json);
        ReportChapterComposer.Context ctx = new ReportChapterComposer.Context(
                snapshot.perspective(), snapshot.perspectiveName(), snapshot.period(),
                publishedMonths(tenant, snapshot.period()), snapshot.metrics(), snapshot.series(), reader,
                manifest.reportRules(), manifest.reportFacts());
        PackManifest.ReportTemplate template = catalog.template(snapshot.perspective());
        List<MonthlySnapshot.Chapter> next = new ArrayList<>();
        for (MonthlySnapshot.Chapter chapter : snapshot.chapters()) {
            if (only != null && !only.contains(chapter.code())) {
                next.add(chapter);
                continue;
            }
            PackManifest.ReportChapter definition = template.chapters().stream()
                    .filter(candidate -> candidate.code().equals(chapter.code()))
                    .findFirst().orElse(null);
            if (definition == null) {
                next.add(MonthlySnapshot.Chapter.failed(chapter, "CHAPTER_NOT_IN_CATALOG"));
                continue;
            }
            try {
                ReportChapterComposer.Composed composed = composer.compose(ctx, definition);
                next.add(new MonthlySnapshot.Chapter(chapter.code(), chapter.componentKey(),
                        chapter.title(), chapter.shortTitle(), MonthlySnapshot.ChapterStatus.VERIFIED,
                        composed.headline(), composed.analysis(), composed.recommendation(),
                        composed.facts(), null));
            } catch (RuntimeException e) {
                LOG.warn("chapter compose failed: {}", chapter.code(), e);
                next.add(MonthlySnapshot.Chapter.failed(chapter, "COMPOSE_FAILED: " + e.getMessage()));
            }
        }
        return next;
    }

    private Map<String, ReportChapterComposer.FrozenMetric> freezeMetrics(
            Long tenant, String period, List<PackManifest.ReportChapter> selected) {
        Set<String> codes = new LinkedHashSet<>(CORE_SERIES_CODES);
        for (PackManifest.ReportChapter chapter : selected) {
            codes.addAll(chapter.metricCodes());
        }
        String previous = YearMonth.parse(period).minusMonths(1).toString();
        Map<String, String> names = new LinkedHashMap<>();
        for (PackManifest.Metric metric : packs.require(LedgerWorkbookImportService.LEDGER_PACK).metrics()) {
            names.put(metric.code(), metric.name());
        }
        Map<String, ReportChapterComposer.FrozenMetric> metrics = new LinkedHashMap<>();
        for (String code : codes) {
            MetricResult current = latest(tenant, code, period);
            MetricResult prior = latest(tenant, code, previous);
            var goal = goals.list(tenant, period, code).stream().findFirst().orElse(null);
            metrics.put(code, new ReportChapterComposer.FrozenMetric(code,
                    names.getOrDefault(code, code),
                    current == null ? null : current.getValue(),
                    current == null ? null : current.getUnit(),
                    current == null ? "MISSING_INPUT" : current.getStatus(),
                    current == null ? "待取数" : null,
                    current == null ? null : current.getFormulaSnapshot(),
                    prior == null ? null : prior.getValue(),
                    goal == null ? null : goal.targetValue(),
                    goal == null ? null : goal.direction(),
                    goal == null ? "未设" : goal.status()));
        }
        return metrics;
    }

    private Map<String, List<ReportChapterComposer.MonthPoint>> freezeSeries(Long tenant, String period) {
        Map<String, List<ReportChapterComposer.MonthPoint>> series = new LinkedHashMap<>();
        for (String code : CORE_SERIES_CODES) {
            List<ReportChapterComposer.MonthPoint> points = new ArrayList<>();
            for (String month : publishedMonths(tenant, period)) {
                MetricResult result = latest(tenant, code, month);
                points.add(new ReportChapterComposer.MonthPoint(month,
                        result == null ? null : result.getValue(),
                        result == null ? "MISSING_INPUT" : result.getStatus()));
            }
            series.put(code, points);
        }
        return series;
    }

    private MetricResult latest(Long tenant, String code, String period) {
        return results.list(tenant, LedgerWorkbookImportService.LEDGER_PACK, code, null, period).stream()
                .max(Comparator.comparing(MetricResult::getId)).orElse(null);
    }

    /** Published months up to the report month, ascending; missing months stay gaps. */
    private List<String> publishedMonths(Long tenant, String period) {
        return releases.review(tenant, null).periods().stream()
                .filter(month -> month.compareTo(period) <= 0)
                .filter(month -> !results.list(tenant, LedgerWorkbookImportService.LEDGER_PACK,
                        "REV", null, month).isEmpty())
                .sorted()
                .toList();
    }

    private List<PackManifest.ReportChapter> selectChapters(PackManifest.ReportTemplate template,
                                                            List<String> sections) {
        if (sections == null || sections.isEmpty()) {
            return template.chapters();
        }
        List<PackManifest.ReportChapter> selected = template.chapters().stream()
                .filter(chapter -> sections.contains(chapter.code())).toList();
        if (selected.isEmpty()) {
            throw new IllegalArgumentException("no known section selected");
        }
        return selected;
    }

    private Report require(Long id, Long tenant) {
        Report report = mapper.selectOne(Wrappers.<Report>lambdaQuery()
                .eq(Report::getId, id).eq(Report::getTenantId, tenant)
                .eq(Report::getDeleteFlag, false));
        if (report == null) {
            throw new IllegalArgumentException("report not found");
        }
        return report;
    }

    private MonthlySnapshot readSnapshot(Report report) {
        try {
            return json.readValue(report.getJsonBody(), MonthlySnapshot.class);
        } catch (Exception e) {
            throw new IllegalStateException("unreadable report snapshot", e);
        }
    }

    private String writeJson(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("cannot serialize report snapshot", e);
        }
    }

    /** Frozen composition context of one published month shared by report composition. */
    public ReportChapterComposer.Context composeContext(Long tenant, String period, String perspective) {
        PackManifest manifest = packs.require(LedgerWorkbookImportService.LEDGER_PACK);
        PackManifest.ReportTemplate template = catalog.template(perspective);
        List<PackManifest.ReportChapter> chapters = template == null ? List.of() : template.chapters();
        LedgerFactReader reader = new LedgerFactReader(tenant, manifest, ledgerRows, releases, json);
        return new ReportChapterComposer.Context(perspective,
                template == null ? perspective : template.name(), period, publishedMonths(tenant, period),
                freezeMetrics(tenant, period, chapters), freezeSeries(tenant, period), reader,
                manifest.reportRules(), manifest.reportFacts());
    }
    /** Frozen source rows behind one report chart, tenant-scoped and month-bounded. */
    public com.buukle.agent.insight.module.report.dto.ReportDrillVO drill(
            Long reportId, Long tenant, String sheet, String month) {
        Report report = require(reportId, tenant);
        MonthlySnapshot snapshot = readSnapshot(report);
        String effective = month == null || month.isBlank() ? snapshot.period() : month;
        if (effective.compareTo(snapshot.period()) > 0) {
            throw new IllegalArgumentException("drill month after report month");
        }
        PackManifest manifest = packs.require(LedgerWorkbookImportService.LEDGER_PACK);
        if (sheet.startsWith(COMPUTED_DRILL_PREFIX)) {
            return computedDrill(snapshot, tenant, manifest, sheet, effective);
        }
        List<Map<String, String>> rows;
        if (effective.equals(snapshot.period())) {
            // Drill reads the report's own frozen release, not the current one.
            String objectType = manifest.datasets().stream()
                    .filter(binding -> binding.sheetName().equals(sheet))
                    .map(PackManifest.DatasetBinding::objectType)
                    .findFirst().orElse(null);
            Long versionId = releases.get(tenant, snapshot.datasetVersionId()).sources().stream()
                    .filter(source -> source.objectType().equals(objectType))
                    .map(source -> source.datasetVersionId())
                    .findFirst().orElse(null);
            rows = versionId == null ? List.of() : parseRows(ledgerRows.rowsByVersion(tenant, versionId, null, null));
        } else {
            LedgerFactReader reader = new LedgerFactReader(tenant, manifest, ledgerRows, releases, json);
            rows = reader.rows(sheet, effective);
        }
        List<String> columns = rows.isEmpty() ? List.of() : List.copyOf(rows.getFirst().keySet());
        return new com.buukle.agent.insight.module.report.dto.ReportDrillVO(sheet, effective,
                columns, rows);
    }
    /** Computed drill views recomputed from the report's frozen facts (ticket 03). */
    private com.buukle.agent.insight.module.report.dto.ReportDrillVO computedDrill(
            MonthlySnapshot snapshot, Long tenant, PackManifest manifest, String sheet, String month) {
        Map<String, Long> frozen = new LinkedHashMap<>();
        for (var source : releases.get(tenant, snapshot.datasetVersionId()).sources()) {
            frozen.put(source.objectType(), source.datasetVersionId());
        }
        LedgerFactReader reader = new LedgerFactReader(tenant, manifest, ledgerRows, releases, json,
                snapshot.period(), frozen);
        Map<String, BigDecimal> metrics = metricValues(snapshot, tenant, month);
        List<String> months = publishedMonths(tenant, snapshot.period());
        String[] parts = sheet.split(":");
        String view = parts.length > 1 ? parts[1] : "";
        String argument = parts.length > 2 ? parts[2] : "";
        String dept = snapshot.perspective().startsWith("dept_")
                ? snapshot.perspective().substring(5) : snapshot.perspective();
        List<Map<String, String>> rows = switch (view) {
            case "monthly-basis" -> ReportComputedViews.monthlyBasis(reader, metrics, month);
            case "period-sources" -> ReportComputedViews.periodSources(reader, metrics, month,
                    List.of(argument.split(",")));
            case "forecast-ledger" -> ReportComputedViews.forecastLedger(reader, metrics,
                    snapshot.period(), argument, months);
            case "history-basis" -> ReportComputedViews.historyBasis(reader, dept, argument, months);
            case "backtest" -> ReportComputedViews.backtest(reader, dept, argument, months);
            case "candidates" -> ReportComputedViews.candidates(reader, dept, argument);
            case "deviation" -> ReportComputedViews.deviation(reader, dept, argument, months);
            case "overdue-recovery" -> ReportComputedViews.overdueRecovery(reader, month).rows();
            default -> throw new IllegalArgumentException("unknown computed drill view: " + view);
        };
        List<String> columns = rows.isEmpty() ? List.of() : List.copyOf(rows.getFirst().keySet());
        return new com.buukle.agent.insight.module.report.dto.ReportDrillVO(sheet, month, columns, rows);
    }

    /** Metric values of the drill month: frozen snapshot for the report month, results otherwise. */
    private Map<String, BigDecimal> metricValues(MonthlySnapshot snapshot, Long tenant, String month) {
        Map<String, BigDecimal> values = new LinkedHashMap<>();
        if (month.equals(snapshot.period()) && snapshot.metrics() != null) {
            snapshot.metrics().forEach((code, metric) -> values.put(code, metric.value()));
            return values;
        }
        for (String code : List.of("REV", "GM", "COGS", "OP", "ADMIN", "RD")) {
            MetricResult result = latest(tenant, code, month);
            values.put(code, result == null ? null : result.getValue());
        }
        return values;
    }

    private List<Map<String, String>> parseRows(List<String> raw) {
        List<Map<String, String>> rows = new ArrayList<>();
        for (String text : raw) {
            try {
                rows.add(json.readValue(text, new com.fasterxml.jackson.core.type.TypeReference<
                        Map<String, String>>() { }));
            } catch (Exception e) {
                throw new IllegalStateException("unreadable ledger row", e);
            }
        }
        return rows;
    }
}
