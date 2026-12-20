package com.buukle.agent.insight.module.report;

import com.buukle.agent.insight.module.audit.service.AuditService;
import com.buukle.agent.insight.module.report.controller.ReportController;
import com.buukle.agent.insight.module.report.dto.ReportReviewVO;
import com.buukle.agent.insight.module.report.service.ReportService;
import com.buukle.agent.insight.security.AsAuthFilter;
import com.buukle.agent.insight.security.dto.AsClaims;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ReportReviewApiTest {

    private final ReportService reports = mock(ReportService.class);
    private final MockMvc api = MockMvcBuilders.standaloneSetup(
                    new ReportController(reports, mock(AuditService.class)))
            .addFilters(new AsAuthFilter(role -> new AsClaims(true, 7L, "reviewer", 9L,
                    "tenant", "ACTIVE", List.of(role), Instant.MAX)))
            .build();

    @Test
    void exposesTheServerReleaseDecisionAndChapterRecoveryHints() throws Exception {
        var chapter = new ReportReviewVO.ChapterReview("BUDGET_ATTAINMENT", "MISSING_INPUT",
                List.of("SALES_REVENUE_ATTAINMENT"), List.of("SALES_REVENUE_ATTAINMENT"),
                "MISSING_INPUT:SALES_REVENUE_ATTAINMENT", "CALCULATE_OR_SELECT_REQUIRED_FACTS");
        var review = new ReportReviewVO(23L, "DRAFT", "DRAFT", "DRAFT_ONLY", true,
                false, false, List.of(chapter), List.of("MISSING_REQUIRED_FACT"));
        when(reports.reviewReadiness(23L, 9L)).thenReturn(review);

        api.perform(get("/api/v1/insight/reports/23/review").header("Authorization", "Bearer REVIEWER"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"code":0,"data":{"reportId":23,"generationStatus":"DRAFT",
                         "reviewStatus":"DRAFT","decision":"DRAFT_ONLY","hasValidFacts":true,
                         "canSubmitReview":false,"canPublish":false,
                         "chapters":[{"section":"BUDGET_ATTAINMENT","status":"MISSING_INPUT",
                          "requiredMetricCodes":["SALES_REVENUE_ATTAINMENT"],
                          "missingMetricCodes":["SALES_REVENUE_ATTAINMENT"],
                          "reason":"MISSING_INPUT:SALES_REVENUE_ATTAINMENT",
                          "remediation":"CALCULATE_OR_SELECT_REQUIRED_FACTS"}],
                         "blockingReasons":["MISSING_REQUIRED_FACT"]}}
                        """));
        verify(reports).reviewReadiness(eq(23L), eq(9L));
    }
}
