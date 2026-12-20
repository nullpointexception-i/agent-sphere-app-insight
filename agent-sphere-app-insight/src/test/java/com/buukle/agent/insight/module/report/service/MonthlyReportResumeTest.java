package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.config.AsChapterProperties;
import com.buukle.agent.insight.module.audit.service.AuditService;
import com.buukle.agent.insight.module.dataset.service.DatasetService;
import com.buukle.agent.insight.module.job.service.JobService;
import com.buukle.agent.insight.module.metric.service.MetricComparisonService;
import com.buukle.agent.insight.module.metric.service.MetricResultService;
import com.buukle.agent.insight.module.report.entity.Report;
import com.buukle.agent.insight.module.report.mapper.ReportMapper;
import com.buukle.agent.insight.module.report.service.MonthlySnapshot.Chapter;
import com.buukle.agent.insight.module.report.service.MonthlySnapshot.ChapterStatus;
import com.buukle.agent.insight.module.report.service.ReportService.ReportMetric;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A reclaimed job resumes the persisted AS tasks instead of submitting duplicates. */
class MonthlyReportResumeTest {
    private static final long REPORT_ID = 51L;
    private static final long TENANT = 9L;
    private static final long USER = 7L;
    private static final long JOB_ID = 81L;
    private static final long TASK_ID = 80L;
    private static final String SUBJECT = "confirmed-subject";
    private static final String RESULT_JSON = "{\"analysis\":\"a\",\"verification\":\"v\","
            + "\"recommendation\":\"r\",\"citation\":{}}";

    private final ReportService reports = mock(ReportService.class);
    private final ReportMapper mapper = mock(ReportMapper.class);
    private final JobService jobs = mock(JobService.class);
    private final AsTaskClient asTasks = mock(AsTaskClient.class);
    private final OrderValueChapter orderValue = mock(OrderValueChapter.class);
    private final ObjectMapper json = new ObjectMapper();
    private final AsChapterProperties config = new AsChapterProperties(TENANT, "approved", "approved-chapter",
            true, true, 600, Duration.ofMinutes(15), Duration.ofMillis(1));
    private MonthlyReportService service;

    @BeforeEach
    void setUp() {
        service = new MonthlyReportService(reports, mapper, mock(ReportOutlineService.class),
                mock(ReportTemplateService.class), mock(DatasetService.class), mock(MetricResultService.class),
                mock(MetricComparisonService.class), jobs, asTasks, config, orderValue,
                mock(MonthlyNarrativeChapter.class), mock(CostExpenseChapter.class),
                mock(SalesRankingService.class), mock(CostRankingService.class), mock(ExpenseRankingService.class),
                mock(AuditService.class), json);
    }

    @Test
    void resumePollsThePersistedTaskWithoutResubmitting() throws Exception {
        report(snapshot(Chapter.processing(TASK_ID, System.currentTimeMillis())));
        when(asTasks.get(TASK_ID, SUBJECT))
                .thenReturn(new AsTaskClient.TaskView(AsTaskClient.TaskStatus.COMPLETED, RESULT_JSON));
        service.generate(REPORT_ID, TENANT, USER, JOB_ID);
        verify(asTasks, never()).submit(anyString(), anyString(), any(), any(), any());
        verify(asTasks).get(TASK_ID, SUBJECT);
        verify(jobs).progress(JOB_ID, 100, "chapter generation completed");
        assertThat(lastUpdate().getStatus()).isEqualTo("DRAFT");
    }

    @Test
    void resumeKeepsPollingWhileTheTaskIsStillRunning() throws Exception {
        report(snapshot(Chapter.processing(TASK_ID, System.currentTimeMillis())));
        when(asTasks.get(TASK_ID, SUBJECT))
                .thenReturn(new AsTaskClient.TaskView(AsTaskClient.TaskStatus.RUNNING, null))
                .thenReturn(new AsTaskClient.TaskView(AsTaskClient.TaskStatus.COMPLETED, RESULT_JSON));
        service.generate(REPORT_ID, TENANT, USER, JOB_ID);
        verify(asTasks, never()).submit(anyString(), anyString(), any(), any(), any());
        verify(asTasks, times(2)).get(TASK_ID, SUBJECT);
        verify(jobs).heartbeat(JOB_ID);
    }

    @Test
    void anExpiredChapterFailsAndStopsItsTaskWithoutResubmitting() throws Exception {
        long stale = System.currentTimeMillis() - Duration.ofMinutes(16).toMillis();
        report(snapshot(Chapter.processing(TASK_ID, stale)));
        assertThatThrownBy(() -> service.generate(REPORT_ID, TENANT, USER, JOB_ID))
                .isInstanceOf(ChapterFailure.class)
                .hasMessage(ChapterFailure.Reason.AS_TIMEOUT.name());
        verify(asTasks, never()).submit(anyString(), anyString(), any(), any(), any());
        verify(asTasks).stop(TASK_ID, SUBJECT);
        assertThat(lastUpdate().getStatus()).isEqualTo("FAILED");
        assertThat(lastUpdate().getJsonBody()).contains(ChapterFailure.Reason.AS_TIMEOUT.name());
    }

    @Test
    void aSnapshotWithoutASubjectFailsClosedInsteadOfSubmitting() throws Exception {
        MonthlySnapshot base = snapshot(Chapter.pending());
        MonthlySnapshot anonymous = new MonthlySnapshot(base.requestId(), base.period(), base.scope(),
                base.perspective(), base.datasetVersion(), null, base.template(), base.sections(), base.metrics(),
                base.jobId(), base.chapter(), base.salesRankings(), base.costRankings(), base.expenseRankings(),
                base.chapters());
        report(anonymous);
        assertThatThrownBy(() -> service.generate(REPORT_ID, TENANT, USER, JOB_ID))
                .isInstanceOf(ChapterFailure.class)
                .hasMessage(ChapterFailure.Reason.AS_NOT_CONFIGURED.name());
        verify(asTasks, never()).submit(anyString(), anyString(), any(), any(), any());
        verify(asTasks, never()).get(TASK_ID, SUBJECT);
    }

    private Report lastUpdate() {
        ArgumentCaptor<Report> captor = ArgumentCaptor.forClass(Report.class);
        verify(mapper, atLeastOnce()).update(captor.capture(), any());
        return captor.getValue();
    }

    private void report(MonthlySnapshot snapshot) throws Exception {
        Report report = new Report();
        report.setId(REPORT_ID);
        report.setTenantId(TENANT);
        report.setCreatedBy(USER);
        report.setStatus("GENERATING");
        report.setPeriod("2026-11");
        report.setDatasetVersionId(31L);
        report.setJsonBody(json.writeValueAsString(snapshot));
        when(reports.require(REPORT_ID, TENANT)).thenReturn(report);
        when(mapper.update(any(), any())).thenReturn(1);
        ReportMetric fact = snapshot.metrics().getFirst();
        when(orderValue.requireFact(any(), any())).thenReturn(fact);
        OrderValueChapter.Input input = new OrderValueChapter.Input(null, "instructions");
        when(orderValue.input(any())).thenReturn(input);
        when(orderValue.verify(any(), any())).thenReturn(
                new Chapter(ChapterStatus.VERIFIED, "analysis", "verification", "recommendation", null));
        when(orderValue.html(any(), any())).thenReturn("<html></html>");
    }

    private MonthlySnapshot snapshot(Chapter chapter) {
        ReportMetric metric = new ReportMetric("AOV", "CNY/ORDER", new BigDecimal("6939"), 11L, "manufacturing",
                "v1", 31L, "2026-11", "2026-11-01", "ALL", null, "formula", "COMPUTED", null, null,
                new BigDecimal("69390"), new BigDecimal("10"));
        var template = new MonthlySnapshot.Template(null, null, null, Map.of(), Map.of());
        return new MonthlySnapshot(UUID.randomUUID(), "2026-11", "ALL", "SALES", "v1", SUBJECT, template,
                List.of("ORDER_VALUE"), List.of(metric), JOB_ID, chapter, List.of());
    }
}