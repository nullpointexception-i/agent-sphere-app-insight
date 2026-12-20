package com.buukle.agent.insight.module.report;

import com.buukle.agent.insight.module.audit.service.AuditService;
import com.buukle.agent.insight.module.report.controller.ReportController;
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

class ReportHtmlExportApiTest {

    private final ReportService reports = mock(ReportService.class);
    private final MockMvc api = MockMvcBuilders.standaloneSetup(
                    new ReportController(reports, mock(AuditService.class)))
            .addFilters(new AsAuthFilter(role -> new AsClaims(true, 7L, "reviewer", 9L,
                    "tenant", "ACTIVE", List.of(role), Instant.MAX)))
            .build();

    @Test
    void forwardsOneTimeReporterToTheTenantScopedHtmlDownload() throws Exception {
        when(reports.html(23L, 9L, "Alice")).thenReturn("<html><body>saved</body></html>");

        api.perform(get("/api/v1/insight/reports/23/html")
                        .param("reporter", "Alice")
                        .header("Authorization", "Bearer REVIEWER"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/html"))
                .andExpect(content().string("<html><body>saved</body></html>"));

        verify(reports).html(eq(23L), eq(9L), eq("Alice"));
    }
}
