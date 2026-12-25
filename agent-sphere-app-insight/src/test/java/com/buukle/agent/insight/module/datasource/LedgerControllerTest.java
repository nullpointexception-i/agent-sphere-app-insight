package com.buukle.agent.insight.module.datasource;

import com.buukle.agent.insight.module.audit.service.AuditService;
import com.buukle.agent.insight.module.dataset.dto.LedgerReleaseVO;
import com.buukle.agent.insight.module.dataset.dto.LedgerReleaseVO.Review;
import com.buukle.agent.insight.module.dataset.service.LedgerReleaseService;
import com.buukle.agent.insight.module.metric.service.LedgerDrillService;
import com.buukle.agent.insight.module.metric.service.LedgerOverviewService;
import com.buukle.agent.insight.module.metric.service.LedgerLibraryService;
import com.buukle.agent.insight.module.metric.service.LedgerTopicService;
import com.buukle.agent.insight.module.datasource.controller.LedgerController;
import com.buukle.agent.insight.module.datasource.dto.LedgerImportResultVO;
import com.buukle.agent.insight.module.datasource.service.LedgerWorkbookImportService;
import com.buukle.agent.insight.security.dto.AsClaims;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class LedgerControllerTest {

    private final LedgerWorkbookImportService importService = mock(LedgerWorkbookImportService.class);
    private final LedgerReleaseService releaseService = mock(LedgerReleaseService.class);
    private final LedgerOverviewService overviewService = mock(LedgerOverviewService.class);
    private final LedgerDrillService drillService = mock(LedgerDrillService.class);
    private final LedgerTopicService topicService = mock(LedgerTopicService.class);
    private final LedgerLibraryService libraryService = mock(LedgerLibraryService.class);
    private final AuditService audit = mock(AuditService.class);
    private MockMvc api;

    private static AsClaims claims() {
        return new AsClaims(true, 9L, "tester", 1L, "tenant-a", "ACTIVE", List.of("USER"), Instant.now());
    }

    @BeforeEach
    void setup() {
        api = MockMvcBuilders.standaloneSetup(new LedgerController(importService, releaseService, overviewService, drillService, topicService, libraryService, audit))
                .setMessageConverters(new MappingJackson2HttpMessageConverter())
                .build();
    }

    @Test
    void importReturnsLandedTables() throws Exception {
        when(importService.importWorkbook(any(), eq(1L), eq(9L), eq("tester")))
                .thenReturn(new LedgerImportResultVO("ledger.xlsx", 2, 3, 4, List.of()));
        MockMultipartFile file = new MockMultipartFile("file", "ledger.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", new byte[]{1});
        api.perform(multipart("/api/v1/insight/ledger/import").file(file)
                        .requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.versionsCreated").value(3));
    }

    @Test
    void importRejectsInvalidWorkbookWithBadRequest() throws Exception {
        when(importService.importWorkbook(any(), anyLong(), anyLong(), any()))
                .thenThrow(new IllegalArgumentException("ledger workbook rejected: bad period"));
        MockMultipartFile file = new MockMultipartFile("file", "ledger.xlsx",
                "application/octet-stream", new byte[]{1});
        api.perform(multipart("/api/v1/insight/ledger/import").file(file)
                        .requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("rejected")));
    }

    @Test
    void reviewAndPublishUseClaimsTenant() throws Exception {
        when(releaseService.review(1L, "2026-10"))
                .thenReturn(new Review("2026-10", List.of("2026-10"), List.of(), null, List.of()));
        when(releaseService.publish(1L, "2026-10", 9L, "tester"))
                .thenReturn(new LedgerReleaseVO(50L, "2026-10-v1", "2026-10", 0L, List.of()));
        api.perform(get("/api/v1/insight/ledger/releases/review").param("period", "2026-10")
                        .requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.period").value("2026-10"));
        api.perform(post("/api/v1/insight/ledger/releases").param("period", "2026-10")
                        .requestAttr(AsClaims.REQUEST_ATTRIBUTE, claims()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value("2026-10-v1"));
    }
}
