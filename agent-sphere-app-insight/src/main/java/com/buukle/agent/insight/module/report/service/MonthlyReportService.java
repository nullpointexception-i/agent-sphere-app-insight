package com.buukle.agent.insight.module.report.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.config.AsChapterProperties;
import com.buukle.agent.insight.module.audit.service.AuditActions;
import com.buukle.agent.insight.module.audit.service.AuditService;
import com.buukle.agent.insight.module.dataset.dto.DatasetVersionVO;
import com.buukle.agent.insight.module.dataset.service.DatasetService;
import com.buukle.agent.insight.module.job.service.JobService;
import com.buukle.agent.insight.module.metric.dto.MetricResultStatus;
import com.buukle.agent.insight.module.metric.dto.PackMetricResultVO;
import com.buukle.agent.insight.module.metric.service.MetricComparisonService;
import com.buukle.agent.insight.module.metric.service.MetricResultService;
import com.buukle.agent.insight.module.report.dto.CostRanking;
import com.buukle.agent.insight.module.report.dto.ExpenseRanking;
import com.buukle.agent.insight.module.report.dto.MonthlyReportRequest;
import com.buukle.agent.insight.module.report.dto.MonthlyReportRetryRequest;
import com.buukle.agent.insight.module.report.dto.ReportOutlineVO;
import com.buukle.agent.insight.module.report.dto.ReportVO;
import com.buukle.agent.insight.module.report.dto.SalesRanking;
import com.buukle.agent.insight.module.report.entity.Report;
import com.buukle.agent.insight.module.report.mapper.ReportMapper;
import com.buukle.agent.insight.module.report.service.MonthlySnapshot.Chapter;
import com.buukle.agent.insight.module.report.service.MonthlySnapshot.ChapterStatus;
import com.buukle.agent.insight.module.report.service.ReportService.ReportMetric;
import com.buukle.agent.insight.security.dto.AsClaims;
import com.buukle.agent.insight.pack.PackManifest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.function.ToIntFunction;

import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.CHAPTER_CANCELLED;
import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.CHAPTER_FAILED;
import static com.buukle.agent.insight.module.report.service.ReportPerspectiveCatalog.ENTERPRISE_SCOPE;
import static com.buukle.agent.insight.module.report.service.ReportPerspectiveCatalog.ORDER_VALUE;

@Service
@RequiredArgsConstructor
public class MonthlyReportService {
    enum GenerationStatus { GENERATING, DRAFT, FAILED }

    private static final int TITLE_LIMIT = 120;
    private static final int KPI_SUMMARY_LIMIT = 4;
    private static final String COMPUTED = MetricResultStatus.COMPUTED.name();
    private static final String MISSING_INPUT = MetricResultStatus.MISSING_INPUT.name();
    private static final String NOT_EXECUTED = MetricResultStatus.NOT_EXECUTED.name();
    private static final String AOV = "AOV";
    private static final String DIRECT_COST = "DIRECT_COST";
    private static final String VARIABLE_COST = "VARIABLE_COST";
    private static final ResourceBundle COPY = ResourceBundle.getBundle("monthly", Locale.SIMPLIFIED_CHINESE);

    private final ReportService reports;
    private final ReportMapper mapper;
    private final ReportOutlineService outlines;
    private final ReportTemplateService templates;
    private final DatasetService datasets;
    private final MetricResultService results;
    private final MetricComparisonService comparisons;
    private final JobService jobs;
    private final AsTaskClient asTasks;
    private final AsChapterProperties asConfig;
    private final OrderValueChapter orderValue;
    private final MonthlyNarrativeChapter narrative;
    private final CostExpenseChapter costExpense;
    private final SalesRankingService rankings;
    private final CostRankingService costRankings;
    private final ExpenseRankingService expenseRankings;
    private final AuditService audit;
    private final ObjectMapper json;

    @Transactional
    public ReportVO submit(MonthlyReportRequest request, AsClaims claims, String authorization) {
        Long tenant = claims.tenantId();
        var outline = outlines.confirm(request.outline(), tenant);
        if (!outline.perspective().equals(request.perspective()) || !ENTERPRISE_SCOPE.equals(request.scope())) {
            throw new IllegalArgumentException("select a supported monthly report perspective and enterprise scope");
        }
        var template = template(request, tenant, outline.perspective());
        var pack = reports.reportPack(tenant, request.packCode());
        var version = datasets.version(outline.datasetVersionId(), tenant);
        List<ReportMetric> selected = selectFacts(request, outline, tenant, pack, version);
        String subject = asTasks.authorize(claims, authorization);
        mapper.lockSubmission(tenant + ":" + claims.userId() + ":" + request.requestId());
        var existing = mapper.selectOne(Wrappers.<Report>lambdaQuery().eq(Report::getTenantId, tenant)
                .eq(Report::getCreatedBy, claims.userId()).eq(Report::getDeleteFlag, false)
                .apply("json_body->>'requestId' = {0}", request.requestId().toString()));
        if (existing != null) {
            return replayExisting(existing, tenant, outline, template, selected);
        }
        return createGenerating(request, claims, outline, template, pack, version, selected, subject);
    }

    /** Resolves the pinned results and proves at least one computed fact backs the selected chapters. */
    private List<ReportMetric> selectFacts(MonthlyReportRequest request, ReportOutlineVO outline,
                                         Long tenant, PackManifest pack, DatasetVersionVO version) {
        var available = results.performance(tenant, pack.code(), version.id(), outline.period(),
                outline.scope(), request.metricResultIds());
        List<ReportMetric> selected = orderedMetrics(request.metricResultIds(), available);
        selected = selected.stream().map(metric -> metric.withComparison(comparisons.resolve(
                tenant, metric.packCode(), metric.code(), metric.metricVersion(), metric.formulaSnapshot(),
                metric.unit(), metric.period(), metric.scopeType(), metric.scopeKey(), metric.value(),
                metric.status()))).toList();
        LinkedHashSet<String> required = new LinkedHashSet<>(
                ReportPerspectiveCatalog.requiredMetrics(outline.perspective(), outline.sections()));
        if (!outline.costRankings().isEmpty()) required.add(DIRECT_COST);
        if (!outline.expenseRankings().isEmpty()) required.add(VARIABLE_COST);
        boolean chapterFact = selected.stream()
                .anyMatch(metric -> required.contains(metric.code()) && COMPUTED.equals(metric.status())
                        && metric.value() != null);
        boolean hasRankingFact = (!outline.costRankings().isEmpty() && selected.stream()
                .anyMatch(metric -> DIRECT_COST.equals(metric.code()) && COMPUTED.equals(metric.status())
                        && metric.value() != null))
                || (!outline.expenseRankings().isEmpty() && selected.stream()
                .anyMatch(metric -> VARIABLE_COST.equals(metric.code()) && COMPUTED.equals(metric.status())
                        && metric.value() != null));
        if (required.isEmpty() || selected.isEmpty() || (!chapterFact && !hasRankingFact)) {
            throw new IllegalArgumentException("no computed metric results for the selected chapters");
        }
        validateSpecialFacts(selected, pack);
        return selected;
    }

    /** An identical resubmission replays the stored report; a divergent one is a conflict. */
    private ReportVO replayExisting(Report existing, Long tenant, ReportOutlineVO outline,
                                    MonthlySnapshot.Template template, List<ReportMetric> selected) {
        var saved = read(existing);
        if (!saved.perspective().equals(outline.perspective()) || !saved.sections().equals(outline.sections())
                || !saved.template().equals(template) || !sameFacts(saved.metrics(), selected)
                || !sameRules(saved.salesRankings(), outline.salesRankings())
                || !sameCostRules(saved.costRankings(), outline.costRankings())
                || !sameExpenseRules(saved.expenseRankings(), outline.expenseRankings())) {
            throw new IllegalArgumentException("request id conflicts with an existing report");
        }
        return reports.get(existing.getId(), tenant);
    }

    /** Persists the generating report, freezes ranking facts and enqueues the chapter job. */
    private ReportVO createGenerating(MonthlyReportRequest request, AsClaims claims, ReportOutlineVO outline,
                                      MonthlySnapshot.Template template, PackManifest pack,
                                      DatasetVersionVO version, List<ReportMetric> selected,
                                      String subject) {
        Long tenant = claims.tenantId();
        Report report = new Report();
        report.setTenantId(tenant);
        report.setDatasetVersionId(version.id());
        report.setPeriod(outline.period());
        report.setScope(outline.scope());
        report.setStatus(GenerationStatus.GENERATING.name());
        report.setTemplateId(template.id());
        report.setTemplateVersion(template.version());
        report.setTemplateName(template.name());
        report.setSectionCodes(write(outline.sections()));
        report.setCreatedBy(claims.userId());
        report.setCreatedByName(claims.username());
        report.setCreatedAt(LocalDateTime.now());
        mapper.insert(report);
        Long id = report.getId();
        Long jobId = jobs.enqueueMonthlyReport(id, tenant, claims.userId(), claims.username());
        List<Chapter> pending = outline.sections().stream().map(item -> Chapter.pending()).toList();
        ReportMetric rankingFact = selected.stream().filter(item -> AOV.equals(item.code())).findFirst()
                .orElse(selected.getFirst());
        List<CostRanking.Result> frozenCosts = outline.costRankings().isEmpty() ? List.of()
                : costRankings.freeze(tenant, version, findFact(selected, DIRECT_COST, true), pack, outline.costRankings());
        List<ExpenseRanking.Result> frozenExpenses = outline.expenseRankings().isEmpty() ? List.of()
                : expenseRankings.freeze(tenant, version, findFact(selected, VARIABLE_COST, true), pack,
                outline.expenseRankings());
        var snapshot = new MonthlySnapshot(request.requestId(), report.getPeriod(), report.getScope(), outline.perspective(),
                version.version(), subject, template, outline.sections(), selected, jobId, pending.getFirst(),
                rankings.freeze(tenant, version, rankingFact, pack, outline.salesRankings()), frozenCosts, frozenExpenses,
                pending);
        report.setJsonBody(write(snapshot));
        mapper.updateById(report);
        audit.record(tenant, claims.userId(), claims.username(), AuditActions.REPORT_CREATE, "REPORT",
                id.toString(), Map.of("jobId", jobId, "metricResultIds", request.metricResultIds()));
        return reports.get(id, tenant);
    }

    @Transactional
    public ReportVO retry(Long id, MonthlyReportRetryRequest request, AsClaims claims, String authorization) {
        if (claims == null || claims.tenantId() == null || claims.userId() == null) {
            throw new ChapterFailure(ChapterFailure.Reason.AS_NOT_AUTHORIZED);
        }
        Long tenant = claims.tenantId();
        Report report = reports.require(id, tenant);
        if (!Objects.equals(report.getCreatedBy(), claims.userId())) {
            throw new ChapterFailure(ChapterFailure.Reason.AS_NOT_AUTHORIZED);
        }
        if (!GenerationStatus.FAILED.name().equals(report.getStatus())) {
            throw new IllegalArgumentException("only failed monthly reports can be retried");
        }
        MonthlySnapshot snapshot = read(report);
        if (snapshot.jobId() == null || snapshot.sections().size() != snapshot.chapters().size()) {
            throw new IllegalArgumentException("monthly report snapshot cannot be retried");
        }
        List<String> sections = normalizeRetrySections(request == null ? null : request.sections());
        List<Integer> indexes = new ArrayList<>();
        for (String section : sections) {
            int index = snapshot.sections().indexOf(section);
            if (index < 0 || snapshot.chapters().get(index).status() != ChapterStatus.FAILED) {
                throw new IllegalArgumentException("only failed chapters can be retried");
            }
            indexes.add(index);
        }
        String subject = asTasks.authorize(claims, authorization);
        mapper.lockSubmission("retry:" + tenant + ":" + id + ":" + claims.userId());
        report = reports.require(id, tenant);
        if (!GenerationStatus.FAILED.name().equals(report.getStatus())) {
            throw new IllegalArgumentException("monthly report generation is already in progress");
        }
        snapshot = read(report);
        if (snapshot.jobId() == null || snapshot.sections().size() != snapshot.chapters().size()) {
            throw new IllegalArgumentException("monthly report snapshot cannot be retried");
        }
        indexes = retryIndexes(snapshot, sections);
        Long jobId = jobs.enqueueMonthlyReport(id, tenant, claims.userId(), claims.username());
        List<Chapter> chapters = new ArrayList<>(snapshot.chapters());
        for (Integer index : indexes) chapters.set(index, Chapter.pending());
        MonthlySnapshot next = new MonthlySnapshot(snapshot.requestId(), snapshot.period(), snapshot.scope(),
                snapshot.perspective(), snapshot.datasetVersion(), subject, snapshot.template(), snapshot.sections(),
                snapshot.metrics(), jobId, chapters.getFirst(), snapshot.salesRankings(), snapshot.costRankings(),
                snapshot.expenseRankings(), chapters);
        Report update = new Report();
        update.setStatus(GenerationStatus.GENERATING.name());
        update.setJsonBody(write(next));
        update.setUpdatedAt(LocalDateTime.now());
        int changed = mapper.update(update, Wrappers.<Report>lambdaUpdate()
                .eq(Report::getId, id).eq(Report::getTenantId, tenant)
                .eq(Report::getDeleteFlag, false).eq(Report::getStatus, GenerationStatus.FAILED.name())
                .apply("json_body->>'jobId' = {0}", snapshot.jobId().toString()));
        if (changed != 1) {
            throw new IllegalArgumentException("monthly report generation is already in progress");
        }
        audit.record(tenant, claims.userId(), claims.username(), AuditActions.REPORT_RETRY, "REPORT",
                id.toString(), Map.of("jobId", jobId, "sections", sections));
        return reports.get(id, tenant);
    }

    @Value("${insight.security.order-detail-roles:}")
    private List<String> orderDetailRoles = List.of();

    @Transactional(readOnly = true)
    public SalesRanking.Orders orders(Long id, int ranking, int group, AsClaims claims) {
        if (claims.userId() == null || claims.roles().stream().filter(StringUtils::hasText).noneMatch(orderDetailRoles::contains)) {
            throw new SecurityException("order detail access denied");
        }
        return rankingRows(id, ranking, claims, snapshot -> snapshot.salesRankings().size(), AOV,
                (context, fact) -> rankings.orders(id, claims.tenantId(), context.release(), fact,
                        context.snapshot().salesRankings().get(ranking - 1), group));
    }

    @Transactional(readOnly = true)
    public CostRanking.Rows costRows(Long id, int ranking, int group, int page, int size, AsClaims claims) {
        if (!costRankings.authorized(claims)) throw new SecurityException("cost detail access denied");
        return rankingRows(id, ranking, claims, snapshot -> snapshot.costRankings().size(), DIRECT_COST,
                (context, fact) -> costRankings.rows(id, claims.tenantId(), context.release(), fact,
                        context.snapshot().costRankings().get(ranking - 1), group, page, size));
    }

    @Transactional(readOnly = true)
    public ExpenseRanking.Rows expenseRows(Long id, int ranking, int group, int page, int size, AsClaims claims) {
        if (!expenseRankings.authorized(claims)) throw new SecurityException("expense detail access denied");
        return rankingRows(id, ranking, claims, snapshot -> snapshot.expenseRankings().size(), VARIABLE_COST,
                (context, fact) -> expenseRankings.rows(id, claims.tenantId(), context.release(), fact,
                        context.snapshot().expenseRankings().get(ranking - 1), group, page, size));
    }

    /** Shared drilldown shape: verified ranking context plus its anchor fact, then the table-specific read. */
    private <T> T rankingRows(Long id, int ranking, AsClaims claims,
                              ToIntFunction<MonthlySnapshot> count, String factCode,
                              RankingRows<T> rows) {
        var context = rankingContext(id, ranking, claims, count);
        return rows.read(context, findFact(context.snapshot().metrics(), factCode, true));
    }

    @FunctionalInterface
    private interface RankingRows<T> {
        T read(RankingContext context, ReportMetric fact);
    }

    private MonthlySnapshot.Template template(MonthlyReportRequest request, Long tenant, String perspective) {
        var template = request.templateId() == null ? null : templates.requireTemplate(request.templateId(), tenant);
        if (template == null ? request.templateVersion() != null
                : !perspective.equals(template.getPerspective()) || !Objects.equals(request.templateVersion(), template.getVersion())) {
            throw new IllegalArgumentException("template conflicts with perspective or version");
        }
        Map<String, String> titles = request.sectionTitles() == null
                ? Collections.emptyMap() : new LinkedHashMap<>(request.sectionTitles());
        if (!request.sections().containsAll(titles.keySet())) {
            throw new IllegalArgumentException("unexpected section title");
        }
        Map<String, String> validTitles = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : titles.entrySet()) {
            String title = entry.getValue();
            if (title != null && title.length() > TITLE_LIMIT) {
                throw new IllegalArgumentException("section title too long");
            }
            if (StringUtils.hasText(title)) validTitles.put(entry.getKey(), title.trim());
        }
        if (template != null) {
            Map<String, String> saved = templates.sectionTitles(template);
            if (saved != null) saved.forEach((key, value) -> validTitles.putIfAbsent(key, value));
        }
        Map<String, Object> displayParams = template == null ? Collections.emptyMap() : templates.displayParams(template);
        return new MonthlySnapshot.Template(request.templateId(), template == null ? null : template.getName(),
                template == null ? null : template.getVersion(), validTitles,
                displayParams == null ? Collections.emptyMap() : displayParams);
    }

    /** Chapter tasks run outside a transaction; terminal snapshots cannot be overwritten. */
    public void generate(Long reportId, Long tenant, Long user, Long jobId) {
        Report report = reports.require(reportId, tenant);
        var snapshot = read(report);
        if (!jobId.equals(snapshot.jobId()) || !user.equals(report.getCreatedBy())) {
            throw new ChapterFailure(ChapterFailure.Reason.AS_NOT_AUTHORIZED);
        }
        List<Chapter> chapters = new ArrayList<>(snapshot.chapters());
        if (chapters.isEmpty()) chapters.add(Chapter.failed(CHAPTER_FAILED.name()));
        if (chapters.stream().noneMatch(item -> item.status() == ChapterStatus.PENDING
                || (item.status() == ChapterStatus.PROCESSING && item.taskId() != null))) {
            return;
        }
        List<ChapterPlan> plans = planChapters(snapshot, chapters, tenant);
        if (plans.isEmpty()) {
            finish(report, snapshot.withChapters(chapters));
            jobs.progress(jobId, 100, "chapter generation completed");
            return;
        }
        if (!StringUtils.hasText(snapshot.subject())) {
            markFailed(chapters, plans, ChapterFailure.Reason.AS_NOT_CONFIGURED.name());
            finish(report, snapshot.withChapters(chapters));
            throw new ChapterFailure(ChapterFailure.Reason.AS_NOT_CONFIGURED);
        }
        try {
            submitTasks(report, snapshot, chapters, plans, jobId);
            awaitTasks(report, snapshot, chapters, plans, jobId);
        } catch (ChapterFailure e) {
            stopActiveTasks(snapshot, chapters, plans);
            markFailed(chapters, plans, e.getMessage());
            finish(report, snapshot.withChapters(chapters));
            throw e;
        } catch (RuntimeException e) {
            stopActiveTasks(snapshot, chapters, plans);
            markFailed(chapters, plans, CHAPTER_FAILED.name());
            finish(report, snapshot.withChapters(chapters));
            throw new ChapterFailure(CHAPTER_FAILED);
        }
        finish(report, snapshot.withChapters(chapters));
        if (chapters.stream().anyMatch(item -> item.status() == ChapterStatus.FAILED)) {
            jobs.progress(jobId, progress(chapters), "chapter generation failed");
            throw ChapterFailure.fromCode(chapters.stream().filter(item -> item.status() == ChapterStatus.FAILED)
                    .map(Chapter::error).filter(StringUtils::hasText).findFirst().orElse(CHAPTER_FAILED.name()));
        }
        jobs.progress(jobId, 100, "chapter generation completed");
    }

    /** Marks missing chapters and builds one plan per writable chapter, including resumed tasks. */
    private List<ChapterPlan> planChapters(MonthlySnapshot snapshot, List<Chapter> chapters, Long tenant) {
        List<ChapterPlan> plans = new ArrayList<>();
        boolean rankingOnly = !snapshot.costRankings().isEmpty() || !snapshot.expenseRankings().isEmpty();
        if (rankingOnly) {
            for (int index = 1; index < chapters.size(); index++) {
                if (chapters.get(index).status() == ChapterStatus.PENDING) {
                    chapters.set(index, Chapter.missing("RANKING_ONLY"));
                }
            }
            if (writable(chapters.getFirst())) {
                var input = costExpense.input(snapshot.metrics());
                plans.add(new ChapterPlan(0, input, content -> costExpense.verify(input, content),
                        chapterSchema("citation", true)));
            }
            return plans;
        }
        for (int index = 0; index < snapshot.sections().size(); index++) {
            if (!writable(chapters.get(index))) continue;
            String section = snapshot.sections().get(index);
            List<String> codes = ReportPerspectiveCatalog.metrics(snapshot.perspective(), section, snapshot.sections());
            Map<String, ReportMetric> byCode = byCode(snapshot.metrics());
            String missing = missingReason(codes, byCode);
            if (missing != null) {
                chapters.set(index, Chapter.missing(missing));
                continue;
            }
            List<ReportMetric> facts = codes.stream().map(byCode::get).filter(Objects::nonNull).toList();
            if (facts.isEmpty()) {
                chapters.set(index, Chapter.missing("MISSING_INPUT:" + section));
                continue;
            }
            if (ORDER_VALUE.equals(section) && facts.size() == 1) {
                var fact = orderValue.requireFact(toResult(facts.getFirst()), reports.reportPack(tenant, null));
                var input = orderValue.input(fact);
                plans.add(new ChapterPlan(index, input, content -> orderValue.verify(input, content),
                        chapterSchema("citation", false)));
            } else {
                var input = narrative.input(section, facts);
                plans.add(new ChapterPlan(index, input, content -> narrative.verify(input, content),
                        chapterSchema("citations", true)));
            }
        }
        return plans;
    }

    /** A chapter is writable when pending, or processing with a persisted task to resume. */
    private static boolean writable(Chapter chapter) {
        return chapter.status() == ChapterStatus.PENDING
                || (chapter.status() == ChapterStatus.PROCESSING && chapter.taskId() != null);
    }

    /** Fans out one AS task per chapter; each task id is persisted immediately for crash resume. */
    private void submitTasks(Report report, MonthlySnapshot snapshot, List<Chapter> chapters,
                             List<ChapterPlan> plans, Long jobId) {
        for (ChapterPlan plan : plans) {
            if (chapters.get(plan.index()).taskId() != null) continue;
            Chapter next;
            try {
                long taskId = asTasks.submit(snapshot.subject(), COPY.getString("taskGoal"),
                        taskContext(snapshot, plan), taskConfig(plan), plan.expectedOutput());
                next = Chapter.processing(taskId, System.currentTimeMillis());
            } catch (ChapterFailure failure) {
                next = Chapter.failed(failure.getMessage());
            }
            chapters.set(plan.index(), next);
            if (!saveProgress(report, snapshot.withChapters(chapters))) throw new ChapterFailure(CHAPTER_CANCELLED);
        }
        jobs.progress(jobId, progress(chapters), "chapter tasks submitted");
    }

    /** Polls until every chapter task settles; the wall-clock deadline also covers AS queue wait. */
    private void awaitTasks(Report report, MonthlySnapshot snapshot, List<Chapter> chapters,
                            List<ChapterPlan> plans, Long jobId) {
        while (true) {
            if (jobs.isCancelled(jobId)) throw new ChapterFailure(CHAPTER_CANCELLED);
            boolean active = false;
            for (ChapterPlan plan : plans) {
                Chapter current = chapters.get(plan.index());
                if (current.status() != ChapterStatus.PROCESSING || current.taskId() == null) continue;
                if (expired(current)) {
                    settle(report, snapshot, chapters, plan, Chapter.failed(ChapterFailure.Reason.AS_TIMEOUT.name())
                            .withTask(current.taskId(), current.taskSubmittedAt()), jobId);
                    asTasks.stop(current.taskId(), snapshot.subject());
                    continue;
                }
                AsTaskClient.TaskView view;
                try {
                    view = asTasks.get(current.taskId(), snapshot.subject());
                } catch (ChapterFailure failure) {
                    if (permanent(failure)) {
                        settle(report, snapshot, chapters, plan, Chapter.failed(failure.getMessage())
                                .withTask(current.taskId(), current.taskSubmittedAt()), jobId);
                    } else {
                        active = true;
                    }
                    continue;
                }
                Chapter settled = settled(plan, current, view);
                if (settled == null) {
                    active = true;
                    continue;
                }
                settle(report, snapshot, chapters, plan, settled, jobId);
                if (view.status() == AsTaskClient.TaskStatus.FAILED) {
                    asTasks.stop(current.taskId(), snapshot.subject());
                }
            }
            if (!active) return;
            jobs.heartbeat(jobId);
            pause();
        }
    }

    private boolean expired(Chapter chapter) {
        return chapter.taskSubmittedAt() == null
                || System.currentTimeMillis() - chapter.taskSubmittedAt() > asConfig.chapterDeadline().toMillis();
    }

    /** Transient AS outages keep polling until the deadline; identity/config errors never recover. */
    private static boolean permanent(ChapterFailure failure) {
        return ChapterFailure.Reason.AS_NOT_AUTHORIZED.name().equals(failure.getMessage())
                || ChapterFailure.Reason.AS_NOT_CONFIGURED.name().equals(failure.getMessage());
    }

    /** AS may return COMPLETED with a non-contract payload; local verification stays the judge. */
    private Chapter settled(ChapterPlan plan, Chapter current, AsTaskClient.TaskView view) {
        return switch (view.status()) {
            case COMPLETED -> verified(plan, view.resultJson()).withTask(current.taskId(), current.taskSubmittedAt());
            case FAILED -> Chapter.failed(taskFailure(view.resultJson()))
                    .withTask(current.taskId(), current.taskSubmittedAt());
            case CANCELLED -> Chapter.failed(CHAPTER_CANCELLED.name())
                    .withTask(current.taskId(), current.taskSubmittedAt());
            default -> null;
        };
    }

    private Chapter verified(ChapterPlan plan, String resultJson) {
        if (!StringUtils.hasText(resultJson)) return Chapter.failed(ChapterFailure.Reason.AS_EMPTY_BODY.name());
        try {
            return plan.verifier().verify(resultJson);
        } catch (ChapterFailure failure) {
            return Chapter.failed(failure.getMessage());
        }
    }

    /** AS reports its own poll timeout as FAILED with a stable error payload. */
    private static String taskFailure(String resultJson) {
        return resultJson != null && resultJson.contains(AsTaskClient.TASK_TIMEOUT_ERROR)
                ? ChapterFailure.Reason.AS_TIMEOUT.name() : ChapterFailure.Reason.AS_UNAVAILABLE.name();
    }

    private void settle(Report report, MonthlySnapshot snapshot, List<Chapter> chapters,
                        ChapterPlan plan, Chapter result, Long jobId) {
        chapters.set(plan.index(), result);
        if (!saveProgress(report, snapshot.withChapters(chapters))) throw new ChapterFailure(CHAPTER_CANCELLED);
        jobs.progress(jobId, progress(chapters), "chapter " + (plan.index() + 1) + " completed");
    }

    private void stopActiveTasks(MonthlySnapshot snapshot, List<Chapter> chapters, List<ChapterPlan> plans) {
        for (ChapterPlan plan : plans) {
            Chapter chapter = chapters.get(plan.index());
            if (chapter.status() == ChapterStatus.PROCESSING && chapter.taskId() != null) {
                asTasks.stop(chapter.taskId(), snapshot.subject());
            }
        }
    }

    private void pause() {
        try {
            Thread.sleep(asConfig.pollInterval().toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ChapterFailure(CHAPTER_CANCELLED);
        }
    }

    /** The frozen facts and the writing contract travel together; the request id aids AS-side tracing. */
    private JsonNode taskContext(MonthlySnapshot snapshot, ChapterPlan plan) {
        ObjectNode context = json.createObjectNode();
        context.put("requestId", snapshot.requestId() == null ? null : snapshot.requestId().toString());
        context.put("period", snapshot.period());
        context.put("perspective", snapshot.perspective());
        context.set("input", json.valueToTree(plan.input()));
        return context;
    }

    /**
     * The model-facing writing contract. AS renders only goal/config/expectedOutput into the prompt
     * (context is stored but never rendered), so the instructions and the exact citation payload must
     * travel via config. MarkdownRenderer keeps scalar strings verbatim, so the citation payload is
     * embedded as a JSON string to guarantee the byte-exact echo the verifier requires.
     */
    private JsonNode taskConfig(ChapterPlan plan) {
        JsonNode input = json.valueToTree(plan.input());
        String citationField = input.has("citations") ? "citations" : "citation";
        ObjectNode config = json.createObjectNode();
        var sections = config.putArray("sections");
        ObjectNode instructions = sections.addObject();
        instructions.put("title", COPY.getString("configInstructionsTitle"));
        instructions.put("body", input.path("instructions").asText());
        ObjectNode facts = sections.addObject();
        facts.put("title", COPY.getString("configCitationTitle"));
        facts.put("body", input.path(citationField).toString());
        return config;
    }

    /** Mirrors the chapter contract loosely; the strict citation and prose checks stay server-side. */
    private JsonNode chapterSchema(String citationField, boolean array) {
        ObjectNode schema = json.createObjectNode();
        schema.put("type", "object");
        ObjectNode properties = schema.putObject("properties");
        properties.putObject("analysis").put("type", "string");
        properties.putObject("verification").put("type", "string");
        properties.putObject("recommendation").put("type", "string");
        ObjectNode citation = properties.putObject(citationField);
        if (array) {
            citation.put("type", "array");
            citation.putObject("items").put("type", "object");
        } else {
            citation.put("type", "object");
        }
        schema.putArray("required").add("analysis").add("verification").add("recommendation").add(citationField);
        schema.put("additionalProperties", false);
        return schema;
    }

    @EventListener
    public void onCancellation(JobService.MonthlyReportCancelledEvent event) {
        var report = mapper.selectOne(Wrappers.<Report>lambdaQuery().eq(Report::getTenantId, event.tenantId())
                .eq(Report::getDeleteFlag, false).apply("json_body->>'jobId' = {0}", event.jobId().toString()));
        if (report == null) throw new IllegalArgumentException("monthly report is already finished");
        var snapshot = read(report);
        List<Chapter> chapters = new ArrayList<>(snapshot.chapters());
        boolean changed = false;
        for (int i = 0; i < chapters.size(); i++) {
            if (chapters.get(i).status() == ChapterStatus.PENDING
                    || chapters.get(i).status() == ChapterStatus.PROCESSING) {
                Chapter current = chapters.get(i);
                if (current.taskId() != null) asTasks.stop(current.taskId(), snapshot.subject());
                chapters.set(i, Chapter.failed(CHAPTER_CANCELLED.name()));
                changed = true;
            }
        }
        if (!changed || !finish(report, snapshot.withChapters(chapters))) {
            throw new IllegalArgumentException("monthly report is already finished");
        }
    }

    private void validateSpecialFacts(List<ReportMetric> metrics, PackManifest pack) {
        for (ReportMetric metric : metrics) {
            if (AOV.equals(metric.code()) && COMPUTED.equals(metric.status()) && metric.value() != null) {
                orderValue.requireFact(toResult(metric), pack);
            }
        }
    }

    private static List<String> normalizeRetrySections(List<String> sections) {
        if (sections == null || sections.isEmpty()) {
            throw new IllegalArgumentException("at least one failed chapter is required");
        }
        LinkedHashSet<String> normalized = new LinkedHashSet<>();
        for (String section : sections) {
            if (!StringUtils.hasText(section)) {
                throw new IllegalArgumentException("chapter section is required");
            }
            normalized.add(section.trim().toUpperCase(Locale.ROOT));
        }
        if (normalized.size() != sections.size()) {
            throw new IllegalArgumentException("duplicate chapter section");
        }
        return List.copyOf(normalized);
    }

    private static List<Integer> retryIndexes(MonthlySnapshot snapshot, List<String> sections) {
        List<Integer> indexes = new ArrayList<>();
        for (String section : sections) {
            int index = snapshot.sections().indexOf(section);
            if (index < 0 || snapshot.chapters().get(index).status() != ChapterStatus.FAILED) {
                throw new IllegalArgumentException("only failed chapters can be retried");
            }
            indexes.add(index);
        }
        return indexes;
    }
    private static List<ReportMetric> orderedMetrics(List<Long> ids, List<PackMetricResultVO> values) {
        Map<Long, ReportMetric> byId = new LinkedHashMap<>();
        for (var value : values) byId.put(value.id(), new ReportMetric(value));
        List<ReportMetric> selected = new ArrayList<>();
        for (Long id : ids) {
            ReportMetric value = byId.get(id);
            if (value == null) throw new IllegalArgumentException("metric result conflicts with period, version or scope");
            selected.add(value);
        }
        return List.copyOf(selected);
    }

    private static boolean sameFacts(List<ReportMetric> left, List<ReportMetric> right) {
        return left.stream().map(ReportMetric::resultId).toList().equals(right.stream().map(ReportMetric::resultId).toList());
    }

    private static boolean sameRules(List<SalesRanking.Result> left, List<SalesRanking> right) {
        return left.stream().map(item -> item.rule()).toList().equals(right);
    }

    private static boolean sameCostRules(List<CostRanking.Result> left, List<CostRanking> right) {
        return left.stream().map(item -> item.rule()).toList().equals(right);
    }

    private static boolean sameExpenseRules(List<ExpenseRanking.Result> left, List<ExpenseRanking> right) {
        return left.stream().map(item -> item.rule()).toList().equals(right);
    }

    private static Map<String, ReportMetric> byCode(List<ReportMetric> metrics) {
        Map<String, ReportMetric> result = new LinkedHashMap<>();
        for (ReportMetric metric : metrics) result.putIfAbsent(metric.code(), metric);
        return result;
    }

    private static String missingReason(List<String> codes, Map<String, ReportMetric> byCode) {
        List<String> missing = new ArrayList<>();
        for (String code : codes) {
            ReportMetric metric = byCode.get(code);
            if (metric == null || MISSING_INPUT.equals(metric.status()) || NOT_EXECUTED.equals(metric.status())) {
                String reason = metric == null ? MISSING_INPUT : metric.reason();
                missing.add(code + (StringUtils.hasText(reason) ? "=" + reason : ""));
            }
        }
        return missing.isEmpty() ? null : "MISSING_INPUT:" + String.join(",", missing);
    }

    private static ReportMetric findFact(List<ReportMetric> facts, String code, boolean required) {
        ReportMetric fact = facts.stream().filter(item -> code.equals(item.code())).findFirst().orElse(null);
        if (fact == null && required) throw new IllegalArgumentException("report fact unavailable: " + code);
        return fact;
    }

    private static PackMetricResultVO toResult(ReportMetric metric) {
        return new PackMetricResultVO(metric.resultId(), metric.code(),
                metric.metricVersion(), metric.datasetVersionId(), metric.period(),
                LocalDate.parse(metric.asOf()), metric.scopeType(), metric.scopeKey(), metric.value(),
                metric.unit(), metric.status(), null, metric.packCode(), metric.formulaSnapshot(), metric.numerator(),
                metric.denominator(), metric.basis(), metric.reason());
    }

    private static int progress(List<Chapter> chapters) {
        if (chapters.isEmpty()) return 100;
        long settled = chapters.stream().filter(item -> item.status() != ChapterStatus.PENDING
                && item.status() != ChapterStatus.PROCESSING).count();
        return (int) ((settled * 100) / chapters.size());
    }

    private static void markFailed(List<Chapter> chapters, List<ChapterPlan> plans, String reason) {
        for (ChapterPlan plan : plans) {
            ChapterStatus status = chapters.get(plan.index()).status();
            if (status == ChapterStatus.PENDING || status == ChapterStatus.PROCESSING) {
                chapters.set(plan.index(), Chapter.failed(reason));
            }
        }
    }

    private boolean saveProgress(Report report, MonthlySnapshot snapshot) {
        if (snapshot.jobId() == null) return false;
        Report update = new Report();
        update.setStatus(GenerationStatus.GENERATING.name());
        update.setJsonBody(write(snapshot));
        update.setUpdatedAt(LocalDateTime.now());
        return mapper.update(update, Wrappers.<Report>lambdaUpdate()
                .eq(Report::getId, report.getId()).eq(Report::getTenantId, report.getTenantId())
                .eq(Report::getDeleteFlag, false).eq(Report::getStatus, GenerationStatus.GENERATING.name())
                .apply("json_body->>'jobId' = {0}", snapshot.jobId().toString())) == 1;
    }

    private boolean finish(Report report, MonthlySnapshot snapshot) {
        boolean failed = snapshot.chapters().stream().anyMatch(item -> item.status() == ChapterStatus.FAILED);
        var status = failed ? GenerationStatus.FAILED : GenerationStatus.DRAFT;
        var update = new Report();
        update.setStatus(status.name());
        update.setJsonBody(write(snapshot));
        update.setHtmlBody(render(report, snapshot));
        update.setUpdatedAt(LocalDateTime.now());
        return mapper.update(update, Wrappers.<Report>lambdaUpdate().eq(Report::getId, report.getId())
                .eq(Report::getTenantId, report.getTenantId()).eq(Report::getDeleteFlag, false)
                .eq(Report::getStatus, GenerationStatus.GENERATING.name())
                .apply("json_body->>'jobId' = {0}", snapshot.jobId().toString())) == 1;
    }

    String render(Report report, MonthlySnapshot snapshot) {
        if (!snapshot.costRankings().isEmpty() || !snapshot.expenseRankings().isEmpty()) {
            return costExpense.html(snapshot, report);
        }
        if (snapshot.sections().size() == 1 && ORDER_VALUE.equals(snapshot.sections().getFirst())) {
            return orderValue.html(snapshot, report);
        }
        List<String> titles = documentTitles(snapshot);
        String coverTitle = perspectiveName(snapshot.perspective()) + " · " + COPY.getString("cover.kicker");
        StringBuilder html = new StringBuilder(ReportDocument.head(coverTitle + " · " + snapshot.period()))
                .append(ReportDocument.cover(COPY.getString("cover.kicker"), coverTitle,
                        COPY.getString("cover.month") + " " + snapshot.period(),
                        ReportDocument.coverFacts(report, snapshot, COPY), ReportHtmlExport.draftMarker()));
        if (titles.size() > 1) html.append(ReportDocument.toc(titles, COPY));
        html.append(ReportDocument.wrapOpen());
        Map<String, String> anchors = new LinkedHashMap<>();
        int number = 1;
        for (int index = 0; index < snapshot.sections().size(); index++) {
            appendChapter(html, snapshot, index, titles.get(index), number++, anchors);
        }
        for (SalesRanking.Result ranking : snapshot.salesRankings()) {
            SalesRankingHtml.append(html, ranking, COPY, number++);
        }
        return html.append(ReportDocument.wrapClose()).append(ReportDocument.documentEnd()).toString();
    }

    private void appendChapter(StringBuilder html, MonthlySnapshot snapshot, int index, String title,
                               int number, Map<String, String> anchors) {
        String section = snapshot.sections().get(index);
        Chapter chapter = snapshot.chapters().get(index);
        List<ReportMetric> facts = chapterMetrics(snapshot, section);
        html.append(ReportDocument.sectionOpen(number, title)).append(kpiRow(section, facts));
        if (chapter.status() == ChapterStatus.VERIFIED) {
            String analysis = ORDER_VALUE.equals(section) && facts.size() == 1 && AOV.equals(facts.getFirst().code())
                    ? OrderValueChapter.resolve(chapter.analysis(), facts.getFirst())
                    : resolveMarkers(chapter.analysis(), facts);
            html.append(ReportDocument.view(COPY.getString("analysis"), analysis))
                    .append(ReportDocument.view(COPY.getString("verification"), chapter.verification()))
                    .append(ReportDocument.view(COPY.getString("recommendation"), chapter.recommendation()));
        } else {
            String notice = chapter.status() == ChapterStatus.MISSING_INPUT ? "export.gap" : "failure";
            html.append(ReportDocument.gap(COPY.getString(notice), chapter.error(), COPY));
        }
        html.append("<h3>").append(COPY.getString("export.basis")).append("</h3>");
        for (ReportMetric metric : facts) {
            ComparisonHtml.append(html, metric, COPY, anchors);
        }
        html.append(ReportDocument.sectionClose());
    }

    private static String kpiRow(String section, List<ReportMetric> facts) {
        int cap = ReportPerspectiveCatalog.isSummary(section) ? KPI_SUMMARY_LIMIT : facts.size();
        return ReportDocument.kpis(MetricDisplay.cards(facts.stream().limit(cap).toList(), COPY),
                facts.size() > cap ? COPY.getString("kpi.overflow") : null);
    }

    private List<String> documentTitles(MonthlySnapshot snapshot) {
        List<String> titles = new ArrayList<>();
        for (String section : snapshot.sections()) {
            titles.add(sectionTitle(snapshot, section));
        }
        for (SalesRanking.Result ranking : snapshot.salesRankings()) {
            titles.add(SalesRankingHtml.title(ranking, COPY));
        }
        return titles;
    }

    private static String sectionTitle(MonthlySnapshot snapshot, String section) {
        Map<String, String> titles = snapshot.template() == null || snapshot.template().sectionTitles() == null
                ? Collections.emptyMap() : snapshot.template().sectionTitles();
        String registered = "section." + section;
        return titles.getOrDefault(section, COPY.containsKey(registered) ? COPY.getString(registered) : section);
    }

    private static String perspectiveName(String perspective) {
        String key = "perspective." + perspective;
        return COPY.containsKey(key) ? COPY.getString(key) : perspective;
    }

    private static List<ReportMetric> chapterMetrics(MonthlySnapshot snapshot, String section) {
        List<String> codes = ReportPerspectiveCatalog.metrics(snapshot.perspective(), section, snapshot.sections());
        Set<String> requested = Set.copyOf(codes);
        return snapshot.metrics().stream().filter(metric -> requested.contains(metric.code())).toList();
    }

    private static String resolveMarkers(String text, List<ReportMetric> metrics) {
        String resolved = text;
        for (ReportMetric metric : metrics) {
            if (metric.value() != null) resolved = resolved.replace("[[" + metric.code() + "]]", display(metric));
        }
        return resolved;
    }

    private static String display(ReportMetric metric) {
        return MetricDisplay.value(metric.value(), metric.unit(), COPY);
    }

    private RankingContext rankingContext(Long id, int ranking, AsClaims claims,
                                          ToIntFunction<MonthlySnapshot> count) {
        if (ranking < 1) throw new IllegalArgumentException("ranking unavailable");
        var report = reports.require(id, claims.tenantId());
        var snapshot = read(report);
        if (ranking > count.applyAsInt(snapshot) || snapshot.chapter() == null
                || snapshot.chapter().status() != ChapterStatus.VERIFIED
                || !ENTERPRISE_SCOPE.equals(snapshot.scope()) || !report.getPeriod().equals(snapshot.period())) {
            throw new IllegalArgumentException("ranking unavailable");
        }
        var release = datasets.version(report.getDatasetVersionId(), claims.tenantId());
        DatasetService.requirePublishedMonth(release, snapshot.period());
        return new RankingContext(snapshot, release);
    }

    private static String escape(String text) {
        return text == null ? "" : HtmlUtils.htmlEscape(text);
    }

    private String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("cannot save monthly report snapshot");
        }
    }

    private MonthlySnapshot read(Report report) {
        try {
            return json.readValue(report.getJsonBody(), MonthlySnapshot.class);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("cannot read monthly report snapshot");
        }
    }

    @FunctionalInterface
    private interface ChapterVerifier { Chapter verify(String content); }

    private record ChapterPlan(int index, Object input, ChapterVerifier verifier, JsonNode expectedOutput) { }

    private record RankingContext(MonthlySnapshot snapshot, DatasetVersionVO release) { }
}
