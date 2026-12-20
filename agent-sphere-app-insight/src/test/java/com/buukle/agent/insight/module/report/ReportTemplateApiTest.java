package com.buukle.agent.insight.module.report;

import com.buukle.agent.insight.module.report.controller.ReportTemplateController;
import com.buukle.agent.insight.module.report.dto.ReportTemplateCreateDTO;
import com.buukle.agent.insight.module.report.dto.ReportTemplateDiffVO;
import com.buukle.agent.insight.module.report.dto.ReportTemplateVO;
import com.buukle.agent.insight.module.report.service.ReportTemplateService;
import com.buukle.agent.insight.security.AsAuthFilter;
import com.buukle.agent.insight.security.dto.AsClaims;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ReportTemplateApiTest {

    private final ReportTemplateService templates = mock(ReportTemplateService.class);
    private final MockMvc api = MockMvcBuilders.standaloneSetup(new ReportTemplateController(templates))
            .addFilters(new AsAuthFilter(role -> new AsClaims(true, 7L, "writer", 9L,
                    "tenant", "ACTIVE", List.of(role), Instant.MAX)))
            .build();

    @Test
    void listsTemplatesByTheSelectedPerspectiveAndKeepsOrderedVersionContent() throws Exception {
        when(templates.list(9L, "SALES")).thenReturn(List.of(template(42L, 2)));

        api.perform(get("/api/v1/insight/report-templates")
                        .param("perspective", "SALES")
                        .header("Authorization", "Bearer ANALYST"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"code":0,"message":"ok","data":[
                          {"id":42,"templateKey":"sales-key","name":"Sales","perspective":"SALES",
                           "scope":"ALL","sections":["ORDER_VALUE","PRODUCT_CONTRIBUTION"],
                           "sectionTitles":{"ORDER_VALUE":"Order value"},
                           "displayParams":{"rankLimit":5},"status":"PUBLISHED","version":2}
                        ]}
                        """));
        verify(templates).list(9L, "SALES");
    }

    @Test
    void previewsAnUpdateBeforeWritingAndReturnsConflictAsBadRequest() throws Exception {
        ReportTemplateDiffVO diff = new ReportTemplateDiffVO(42L, "sales-key", 2, 3,
                "Sales", "Sales revised", List.of("PRODUCT_CONTRIBUTION"), List.of(),
                true, Map.of("ORDER_VALUE", "Order value renamed"), Map.of());
        when(templates.previewUpdate(eq(42L), any(ReportTemplateCreateDTO.class), eq(9L)))
                .thenReturn(diff);
        api.perform(post("/api/v1/insight/report-templates/42/preview-update")
                        .header("Authorization", "Bearer ANALYST")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Sales revised","perspective":"SALES","scope":"ALL",
                                 "sections":["PRODUCT_CONTRIBUTION","ORDER_VALUE"],"expectedVersion":2}
                                """))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"code":0,"message":"ok","data":{"templateId":42,"currentVersion":2,
                         "proposedVersion":3,"orderChanged":true}}
                        """));

        doThrow(new IllegalArgumentException("template version conflict; reload the latest version"))
                .when(templates).update(eq(42L), any(ReportTemplateCreateDTO.class), eq(9L), eq(7L), eq("writer"));
        api.perform(put("/api/v1/insight/report-templates/42")
                        .header("Authorization", "Bearer ANALYST")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Sales stale","perspective":"SALES","scope":"ALL",
                                 "sections":["ORDER_VALUE"],"expectedVersion":1}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("template version conflict")));
    }

    private static ReportTemplateVO template(Long id, int version) {
        return new ReportTemplateVO(id, "sales-key", "Sales", "SALES", "ALL",
                List.of("ORDER_VALUE", "PRODUCT_CONTRIBUTION"),
                Map.of("ORDER_VALUE", "Order value"), Map.of("rankLimit", 5),
                ReportTemplateService.STATUS_PUBLISHED, version, null, null, 7L, "writer");
    }
}
