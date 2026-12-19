package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.metric.dto.MetricResultStatus;
import com.buukle.agent.insight.module.report.dto.ReportReviewVO;
import com.buukle.agent.insight.module.report.entity.Report;
import com.buukle.agent.insight.module.report.service.MonthlySnapshot.Chapter;
import com.buukle.agent.insight.module.report.service.MonthlySnapshot.ChapterStatus;
import com.buukle.agent.insight.module.report.service.ReportService.ReportMetric;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Applies the same immutable-snapshot checks to review readiness and publishing. */
@Service
public class ReportReleaseCheckService {

    public static final String REPORT_NOT_READY = "REPORT_NOT_READY";
    public static final String REPORT_NOT_REVIEWED = "REPORT_NOT_REVIEWED";
    public static final String RELEASE_NOT_READY = "RELEASE_NOT_READY";

    private static final String STATUS_DRAFT = "DRAFT";
    private static final String STATUS_GENERATING = "GENERATING";
    private static final String STATUS_FAILED = "FAILED";
    private static final String STATUS_REVIEWED = "REVIEWED";
    private static final String STATUS_PUBLISHED = "PUBLISHED";
    private static final String NO_VALID_FACT = "NO_VALID_FACT";
    private static final String NO_PERSPECTIVE = "NO_PERSPECTIVE";
    private static final String NO_CHAPTERS = "NO_CHAPTERS";
    private static final String PERIOD_CONFLICT = "PERIOD_CONFLICT";
    private static final String SNAPSHOT_CONFLICT = "SNAPSHOT_CONFLICT";
    private static final String REPORT_NOT_GENERATED = "REPORT_NOT_GENERATED";
    private static final String MISSING_REQUIRED_FACT = "MISSING_REQUIRED_FACT";
    private static final String CHAPTER_IN_PROGRESS = "CHAPTER_IN_PROGRESS";
    private static final String CHAPTER_FAILED = "CHAPTER_FAILED";
    private static final String CITATION_INVALID = "CITATION_INVALID";
    private static final String INVALID_CHAPTER_STATUS = "INVALID_CHAPTER_STATUS";
    private static final String REVIEW_STATE_INVALID = "REVIEW_STATE_INVALID";
    private static final String CALCULATE_OR_SELECT_REQUIRED_FACTS = "CALCULATE_OR_SELECT_REQUIRED_FACTS";
    private static final String RETRY_FAILED_CHAPTER = "RETRY_FAILED_CHAPTER";
    private static final String WAIT_FOR_GENERATION = "WAIT_FOR_GENERATION";
    private static final String REGENERATE_REPORT = "REGENERATE_REPORT";
    private static final String COMPUTED = MetricResultStatus.COMPUTED.name();
    private static final String NOT_CALCULABLE = MetricResultStatus.NOT_CALCULABLE.name();
    private static final String MISSING_INPUT_PREFIX = "MISSING_INPUT:";
    private static final String SCOPE_ALL = "ALL";
    private static final String MISSING_CHAPTER_STATUS = "MISSING";
    private static final String CITATION_ERROR = "AS_INVALID_CITATION";
    private static final Set<String> STRUCTURAL_BLOCKERS = Set.of(
            NO_VALID_FACT, NO_PERSPECTIVE, NO_CHAPTERS, PERIOD_CONFLICT,
            SNAPSHOT_CONFLICT, REPORT_NOT_GENERATED, REVIEW_STATE_INVALID);
    private static final Set<String> REVIEW_STATUSES = Set.of(STATUS_DRAFT, STATUS_REVIEWED, STATUS_PUBLISHED);

    private final ObjectMapper json;

    public ReportReleaseCheckService(ObjectMapper json) {
        this.json = json;
    }

    public ReportReviewVO check(Report report) {
        if (report == null) {
            return blocked(null, "", STATUS_DRAFT, SNAPSHOT_CONFLICT);
        }
        String generationStatus = normalize(report.getStatus());
        String reviewStatus = StringUtils.hasText(report.getReviewStatus())
                ? normalize(report.getReviewStatus()) : STATUS_DRAFT;
        List<String> blocking = new ArrayList<>();
        if (!REVIEW_STATUSES.contains(reviewStatus)) {
            add(blocking, REVIEW_STATE_INVALID);
        }

        MonthlySnapshot snapshot = read(report.getJsonBody());
        if (snapshot == null) {
            add(blocking, SNAPSHOT_CONFLICT);
            return result(report, generationStatus, reviewStatus, false, Collections.emptyList(), blocking);
        }

        List<String> sections = snapshot.sections();
        List<Chapter> chapters = snapshot.chapters();
        if (!StringUtils.hasText(snapshot.perspective())) {
            add(blocking, NO_PERSPECTIVE);
        }
        if (sections.isEmpty()) {
            add(blocking, NO_CHAPTERS);
        }
        if (!Objects.equals(report.getPeriod(), snapshot.period())) {
            add(blocking, PERIOD_CONFLICT);
        }
        if (!Objects.equals(report.getScope(), snapshot.scope())) {
            add(blocking, SNAPSHOT_CONFLICT);
        }
        if (sections.size() != chapters.size()) {
            add(blocking, SNAPSHOT_CONFLICT);
        }

        boolean validPerspective = validatePerspective(snapshot.perspective(), sections, blocking);
        Map<String, ReportMetric> facts = indexFacts(snapshot.metrics(), report, blocking);
        List<ReportReviewVO.ChapterReview> chapterChecks = new ArrayList<>();
        LinkedHashSet<String> requiredForReport = new LinkedHashSet<>();
        boolean processingChapter = false;
        for (int index = 0; index < sections.size(); index++) {
            String section = sections.get(index);
            List<String> required = validPerspective
                    ? requiredMetrics(snapshot.perspective(), section, sections, blocking)
                    : Collections.emptyList();
            requiredForReport.addAll(required);
            List<String> missing = required.stream()
                    .filter(code -> !available(facts.get(code)))
                    .toList();
            Chapter chapter = index < chapters.size() ? chapters.get(index) : null;
            ChapterReviewResult review = chapterResult(chapter, section, required, missing, blocking);
            processingChapter |= review.processing();
            chapterChecks.add(review.value());
        }

        boolean hasValidFacts = requiredForReport.stream()
                .map(facts::get)
                .anyMatch(ReportReleaseCheckService::available);
        if (!requiredForReport.isEmpty() && !hasValidFacts) {
            add(blocking, NO_VALID_FACT);
        }
        if (sections.isEmpty() || !validPerspective) {
            add(blocking, NO_VALID_FACT);
        }
        if (STATUS_GENERATING.equals(generationStatus)) {
            processingChapter = true;
            add(blocking, CHAPTER_IN_PROGRESS);
        } else if (!STATUS_DRAFT.equals(generationStatus) && !STATUS_FAILED.equals(generationStatus)
                && !STATUS_PUBLISHED.equals(generationStatus)) {
            add(blocking, REPORT_NOT_GENERATED);
        }
        if (STATUS_FAILED.equals(generationStatus) && chapters.stream()
                .noneMatch(chapter -> chapter.status() == ChapterStatus.FAILED)) {
            add(blocking, CHAPTER_FAILED);
        }
        if (processingChapter) {
            add(blocking, CHAPTER_IN_PROGRESS);
        }
        return result(report, generationStatus, reviewStatus, hasValidFacts, chapterChecks, blocking);
    }

    public void requireReviewable(Report report) {
        ReportReviewVO readiness = check(report);
        if (!readiness.canSubmitReview()) {
            throw new IllegalArgumentException(REPORT_NOT_READY + ":" + reasons(readiness.blockingReasons()));
        }
    }

    public void requirePublishable(Report report) {
        ReportReviewVO readiness = check(report);
        if (!STATUS_REVIEWED.equals(readiness.reviewStatus())) {
            throw new IllegalArgumentException(REPORT_NOT_REVIEWED);
        }
        if (!readiness.canPublish()) {
            throw new IllegalArgumentException(RELEASE_NOT_READY + ":" + reasons(readiness.blockingReasons()));
        }
    }

    private ReportReviewVO result(Report report, String generationStatus, String reviewStatus,
                                  boolean hasValidFacts, List<ReportReviewVO.ChapterReview> chapters,
                                  List<String> blocking) {
        String decision = decision(generationStatus, blocking);
        boolean ready = ReportReviewVO.Decision.READY.name().equals(decision);
        boolean canSubmitReview = ready && STATUS_DRAFT.equals(reviewStatus)
                && STATUS_DRAFT.equals(generationStatus);
        boolean canPublish = ready && STATUS_REVIEWED.equals(reviewStatus)
                && STATUS_DRAFT.equals(generationStatus);
        return new ReportReviewVO(report.getId(), generationStatus, reviewStatus, decision,
                hasValidFacts, canSubmitReview, canPublish, chapters, List.copyOf(blocking));
    }

    private static ReportReviewVO blocked(Long id, String generationStatus, String reviewStatus,
                                          String reason) {
        return new ReportReviewVO(id, generationStatus, reviewStatus,
                ReportReviewVO.Decision.BLOCKED.name(), false, false, false,
                Collections.emptyList(), List.of(reason));
    }

    private static String decision(String generationStatus, List<String> blocking) {
        if (STATUS_GENERATING.equals(generationStatus) || blocking.contains(CHAPTER_IN_PROGRESS)) {
            return ReportReviewVO.Decision.PROCESSING.name();
        }
        if (blocking.stream().anyMatch(STRUCTURAL_BLOCKERS::contains)) {
            return ReportReviewVO.Decision.BLOCKED.name();
        }
        return blocking.isEmpty() ? ReportReviewVO.Decision.READY.name()
                : ReportReviewVO.Decision.DRAFT_ONLY.name();
    }

    private static ChapterReviewResult chapterResult(Chapter chapter, String section, List<String> required,
                                                     List<String> missing, List<String> blocking) {
        if (chapter == null) {
            add(blocking, SNAPSHOT_CONFLICT);
            return new ChapterReviewResult(new ReportReviewVO.ChapterReview(section, MISSING_CHAPTER_STATUS,
                    required, missing, SNAPSHOT_CONFLICT, REGENERATE_REPORT), false);
        }
        String status = chapter.status() == null ? "" : chapter.status().name();
        if (chapter.status() == null) {
            add(blocking, INVALID_CHAPTER_STATUS);
            return new ChapterReviewResult(new ReportReviewVO.ChapterReview(section, status,
                    required, missing, INVALID_CHAPTER_STATUS, REGENERATE_REPORT), false);
        }
        if (chapter.status() == ChapterStatus.VERIFIED && !missing.isEmpty()) {
            add(blocking, SNAPSHOT_CONFLICT);
            return new ChapterReviewResult(new ReportReviewVO.ChapterReview(section, status,
                    required, missing, SNAPSHOT_CONFLICT, REGENERATE_REPORT), false);
        }
        if (chapter.status() == ChapterStatus.MISSING_INPUT) {
            add(blocking, MISSING_REQUIRED_FACT);
            List<String> explicit = errorMetricCodes(chapter.error());
            List<String> missingCodes = explicit.isEmpty() ? missing : explicit;
            return new ChapterReviewResult(new ReportReviewVO.ChapterReview(section, status,
                    required, missingCodes, chapter.error(), CALCULATE_OR_SELECT_REQUIRED_FACTS), false);
        }
        if (chapter.status() == ChapterStatus.FAILED) {
            String reason = CITATION_ERROR.equals(chapter.error()) ? CITATION_INVALID : CHAPTER_FAILED;
            add(blocking, reason);
            return new ChapterReviewResult(new ReportReviewVO.ChapterReview(section, status,
                    required, missing, chapter.error(), RETRY_FAILED_CHAPTER), false);
        }
        if (chapter.status() == ChapterStatus.PENDING) {
            add(blocking, CHAPTER_IN_PROGRESS);
            return new ChapterReviewResult(new ReportReviewVO.ChapterReview(section, status,
                    required, missing, CHAPTER_IN_PROGRESS, WAIT_FOR_GENERATION), true);
        }
        return new ChapterReviewResult(new ReportReviewVO.ChapterReview(section, status,
                required, missing, null, null), false);
    }

    private static boolean validatePerspective(String perspective, List<String> sections,
                                               List<String> blocking) {
        if (!StringUtils.hasText(perspective)) {
            return false;
        }
        try {
            var catalog = ReportPerspectiveCatalog.require(perspective);
            if (sections.stream().anyMatch(section -> !catalog.sections().contains(section))
                    || new LinkedHashSet<>(sections).size() != sections.size()) {
                add(blocking, SNAPSHOT_CONFLICT);
                return false;
            }
            return true;
        } catch (IllegalArgumentException invalid) {
            add(blocking, SNAPSHOT_CONFLICT);
            return false;
        }
    }

    private static List<String> requiredMetrics(String perspective, String section, List<String> sections,
                                                List<String> blocking) {
        try {
            return ReportPerspectiveCatalog.metrics(perspective, section, sections);
        } catch (IllegalArgumentException invalid) {
            add(blocking, SNAPSHOT_CONFLICT);
            return Collections.emptyList();
        }
    }

    private Map<String, ReportMetric> indexFacts(List<ReportMetric> metrics, Report report,
                                                 List<String> blocking) {
        Map<String, ReportMetric> facts = new LinkedHashMap<>();
        if (metrics == null) {
            add(blocking, SNAPSHOT_CONFLICT);
            return facts;
        }
        for (ReportMetric metric : metrics) {
            if (metric == null || !StringUtils.hasText(metric.code())) {
                add(blocking, SNAPSHOT_CONFLICT);
                continue;
            }
            facts.putIfAbsent(metric.code(), metric);
            if (!Objects.equals(report.getDatasetVersionId(), metric.datasetVersionId())
                    || !Objects.equals(report.getPeriod(), metric.period())
                    || !Objects.equals(report.getScope(), metric.scopeType())
                    || (SCOPE_ALL.equals(report.getScope()) && metric.scopeKey() != null)) {
                add(blocking, SNAPSHOT_CONFLICT);
            }
        }
        return facts;
    }

    private MonthlySnapshot read(String body) {
        if (!StringUtils.hasText(body)) {
            return null;
        }
        try {
            return json.readValue(body, MonthlySnapshot.class);
        } catch (JsonProcessingException | IllegalArgumentException invalid) {
            return null;
        }
    }

    private static boolean available(ReportMetric metric) {
        return metric != null && ((COMPUTED.equals(metric.status()) && metric.value() != null)
                || NOT_CALCULABLE.equals(metric.status()));
    }

    private static List<String> errorMetricCodes(String error) {
        if (error == null || !error.startsWith(MISSING_INPUT_PREFIX)) {
            return Collections.emptyList();
        }
        return Arrays.stream(error.substring(MISSING_INPUT_PREFIX.length()).split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .map(value -> value.split("=", 2)[0].trim())
                .filter(StringUtils::hasText)
                .toList();
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }

    private static void add(List<String> values, String value) {
        if (!values.contains(value)) {
            values.add(value);
        }
    }

    private static String reasons(List<String> reasons) {
        return reasons.isEmpty() ? REPORT_NOT_GENERATED : String.join(",", reasons);
    }

    private record ChapterReviewResult(ReportReviewVO.ChapterReview value, boolean processing) {
    }
}
