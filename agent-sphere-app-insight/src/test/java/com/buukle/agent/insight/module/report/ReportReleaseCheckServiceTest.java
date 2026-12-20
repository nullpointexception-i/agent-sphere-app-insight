package com.buukle.agent.insight.module.report;

import com.buukle.agent.insight.module.report.dto.ReportReviewVO;
import com.buukle.agent.insight.module.report.entity.Report;
import com.buukle.agent.insight.module.report.service.ReportReleaseCheckService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ReportReleaseCheckServiceTest {

    private final ReportReleaseCheckService checks = new ReportReleaseCheckService(new ObjectMapper());

    @Test
    void onlySelectedBudgetChapterBlocksReviewWhenOtherSelectedFactsAreReady() {
        Report report = report("""
                {
                  "requestId":"00000000-0000-0000-0000-000000000023",
                  "period":"2026-11","scope":"ALL","perspective":"ENTERPRISE",
                  "datasetVersion":"v1","sections":["ORDERS_AND_USERS","BUDGET_ATTAINMENT"],
                  "metrics":[
                    {"code":"AOV","resultId":72,"metricVersion":"1.0","datasetVersionId":31,
                     "period":"2026-11","asOf":"2026-11-30","scopeType":"ALL","status":"COMPUTED",
                     "value":6939,"unit":"CNY/ORDER"},
                    {"code":"REFUND_RATE","resultId":76,"metricVersion":"1.0","datasetVersionId":31,
                     "period":"2026-11","asOf":"2026-11-30","scopeType":"ALL","status":"NOT_CALCULABLE",
                     "reason":"ZERO_DENOMINATOR"},
                    {"code":"REPURCHASE_RATE","resultId":77,"metricVersion":"1.0","datasetVersionId":31,
                     "period":"2026-11","asOf":"2026-11-30","scopeType":"ALL","status":"NOT_CALCULABLE",
                     "reason":"ZERO_DENOMINATOR"},
                    {"code":"SKU_AVG_CONTRIBUTION","resultId":78,"metricVersion":"1.0","datasetVersionId":31,
                     "period":"2026-11","asOf":"2026-11-30","scopeType":"ALL","status":"NOT_CALCULABLE",
                     "reason":"ZERO_DENOMINATOR"},
                    {"code":"SALES_REVENUE_ATTAINMENT","resultId":73,"metricVersion":"1.0","datasetVersionId":31,
                     "period":"2026-11","asOf":"2026-11-30","scopeType":"ALL","status":"MISSING_INPUT",
                     "reason":"missing budget"},
                    {"code":"OPERATING_PROFIT_ATTAINMENT","resultId":74,"metricVersion":"1.0","datasetVersionId":31,
                     "period":"2026-11","asOf":"2026-11-30","scopeType":"ALL","status":"MISSING_INPUT",
                     "reason":"missing budget"}
                  ],
                  "chapters":[
                    {"status":"VERIFIED","analysis":"a","verification":"v","recommendation":"r"},
                    {"status":"MISSING_INPUT","error":"MISSING_INPUT:SALES_REVENUE_ATTAINMENT,OPERATING_PROFIT_ATTAINMENT"}
                  ]
                }
                """);

        ReportReviewVO result = checks.check(report);

        assertThat(result.decision()).isEqualTo(ReportReviewVO.Decision.DRAFT_ONLY.name());
        assertThat(result.hasValidFacts()).isTrue();
        assertThat(result.canSubmitReview()).isFalse();
        assertThat(result.canPublish()).isFalse();
        assertThat(result.blockingReasons()).containsExactly("MISSING_REQUIRED_FACT");
        assertThat(result.chapters()).extracting(ReportReviewVO.ChapterReview::section)
                .containsExactly("ORDERS_AND_USERS", "BUDGET_ATTAINMENT");
        assertThat(result.chapters().get(1).missingMetricCodes())
                .containsExactly("SALES_REVENUE_ATTAINMENT", "OPERATING_PROFIT_ATTAINMENT");
        assertThat(result.chapters().get(1).remediation())
                .isEqualTo("CALCULATE_OR_SELECT_REQUIRED_FACTS");
    }

    @Test
    void unselectedMissingFactAndNotCalculableRatioDoNotBlockAReadyReport() {
        Report report = report("""
                {
                  "requestId":"00000000-0000-0000-0000-000000000024",
                  "period":"2026-11","scope":"ALL","perspective":"SALES",
                  "datasetVersion":"v1","sections":["ORDER_VALUE","REFUNDS_AND_REPURCHASE"],
                  "metrics":[
                    {"code":"AOV","resultId":72,"metricVersion":"1.0","datasetVersionId":31,
                     "period":"2026-11","asOf":"2026-11-30","scopeType":"ALL","status":"COMPUTED",
                     "value":6939,"unit":"CNY/ORDER"},
                    {"code":"REFUND_RATE","resultId":73,"metricVersion":"1.0","datasetVersionId":31,
                     "period":"2026-11","asOf":"2026-11-30","scopeType":"ALL","status":"NOT_CALCULABLE",
                     "reason":"ZERO_DENOMINATOR"},
                    {"code":"REPURCHASE_RATE","resultId":74,"metricVersion":"1.0","datasetVersionId":31,
                     "period":"2026-11","asOf":"2026-11-30","scopeType":"ALL","status":"NOT_CALCULABLE",
                     "reason":"ZERO_DENOMINATOR"},
                    {"code":"SALES_REVENUE_ATTAINMENT","resultId":75,"metricVersion":"1.0","datasetVersionId":31,
                     "period":"2026-11","asOf":"2026-11-30","scopeType":"ALL","status":"MISSING_INPUT",
                     "reason":"missing budget"}
                  ],
                  "chapters":[
                    {"status":"VERIFIED","analysis":"a","verification":"v","recommendation":"r"},
                    {"status":"VERIFIED","analysis":"a","verification":"v","recommendation":"r"}
                  ]
                }
                """);

        ReportReviewVO result = checks.check(report);

        assertThat(result.decision()).isEqualTo(ReportReviewVO.Decision.READY.name());
        assertThat(result.hasValidFacts()).isTrue();
        assertThat(result.canSubmitReview()).isTrue();
        assertThat(result.canPublish()).isFalse();
        assertThat(result.blockingReasons()).isEmpty();
    }

    @Test
    void failedAndInProgressChaptersExposeDifferentRecoveryReasons() {
        Report failed = report("""
                {"requestId":"00000000-0000-0000-0000-000000000025","period":"2026-11","scope":"ALL",
                 "perspective":"SALES","datasetVersion":"v1","sections":["ORDER_VALUE"],
                 "metrics":[{"code":"AOV","resultId":72,"metricVersion":"1.0","datasetVersionId":31,
                 "period":"2026-11","asOf":"2026-11-30","scopeType":"ALL","status":"COMPUTED","value":6939}],
                 "chapters":[{"status":"FAILED","error":"AS_INVALID_CITATION"}]}
                """);
        Report processing = report("""
                {"requestId":"00000000-0000-0000-0000-000000000026","period":"2026-11","scope":"ALL",
                 "perspective":"SALES","datasetVersion":"v1","sections":["ORDER_VALUE"],
                 "metrics":[{"code":"AOV","resultId":72,"metricVersion":"1.0","datasetVersionId":31,
                 "period":"2026-11","asOf":"2026-11-30","scopeType":"ALL","status":"COMPUTED","value":6939}],
                 "chapters":[{"status":"PENDING"}]}
                """);
        processing.setStatus("GENERATING");

        ReportReviewVO failedResult = checks.check(failed);
        ReportReviewVO processingResult = checks.check(processing);

        assertThat(failedResult.decision()).isEqualTo(ReportReviewVO.Decision.DRAFT_ONLY.name());
        assertThat(failedResult.blockingReasons()).containsExactly("CITATION_INVALID");
        assertThat(failedResult.chapters().getFirst().remediation()).isEqualTo("RETRY_FAILED_CHAPTER");
        assertThat(processingResult.decision()).isEqualTo(ReportReviewVO.Decision.PROCESSING.name());
        assertThat(processingResult.blockingReasons()).containsExactly("CHAPTER_IN_PROGRESS");
        assertThat(processingResult.chapters().getFirst().remediation()).isEqualTo("WAIT_FOR_GENERATION");
    }

    private static Report report(String body) {
        Report report = new Report();
        report.setId(23L);
        report.setTenantId(9L);
        report.setDatasetVersionId(31L);
        report.setPeriod("2026-11");
        report.setScope("ALL");
        report.setStatus("DRAFT");
        report.setReviewStatus("DRAFT");
        report.setJsonBody(body);
        return report;
    }
}
