package com.buukle.agent.insight.it;

import com.buukle.agent.insight.module.report.entity.Report;
import com.buukle.agent.insight.module.report.mapper.ReportMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Exercises the authenticated download entry against a real saved report row. */
@SpringBootTest(properties = "spring.ai.mcp.server.enabled=false")
@AutoConfigureMockMvc
@org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named = "INSIGHT_IT", matches = "true")
class ReportHtmlExportIT {

    private static final long TENANT = 924L;
    private static final String AUTH = "Bearer export-writer";
    private static final String REPORTER = "Delivery & <Owner>";
    private static final String SAVED_HTML = "<!doctype html><html><body><h1>Saved report</h1>"
            + "<p data-report-state=\"report\">月报草稿：内容仅供核验</p>"
            + "<p>Revenue basis: approved snapshot</p></body></html>";
    private static HttpServer as;

    @Autowired
    private MockMvc api;
    @Autowired
    private ReportMapper reports;

    @DynamicPropertySource
    static void asEndpoint(DynamicPropertyRegistry properties) throws IOException {
        as = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        as.createContext("/api/v1/auth/introspect", ReportHtmlExportIT::introspect);
        as.start();
        properties.add("insight.as.base-url", () -> "http://127.0.0.1:" + as.getAddress().getPort());
    }

    @BeforeEach
    void saveReport() {
        Report report = new Report();
        report.setTenantId(TENANT);
        report.setPeriod("2026-11");
        report.setScope("ALL");
        report.setStatus("DRAFT");
        report.setJsonBody("{\"metrics\":[{\"code\":\"REV\",\"value\":123}],"
                + "\"raw\":\"PRIVATE-ORDER PRIVATE-USER\"}");
        report.setHtmlBody(SAVED_HTML);
        report.setDeleteFlag(false);
        report.setCreatedBy(7L);
        report.setCreatedByName("writer");
        report.setCreatedAt(LocalDateTime.now());
        reports.insert(report);
    }

    @AfterAll
    static void closeAs() {
        if (as != null) as.stop(0);
    }

    @Test
    void downloadsAOneTimeSignedDraftWithoutRowsOrSnapshotMutation() throws Exception {
        Report report = reports.selectList(null).stream()
                .filter(item -> TENANT == item.getTenantId())
                .reduce((left, right) -> right)
                .orElseThrow();

        String unsigned = html(report.getId(), null);
        String signed = html(report.getId(), REPORTER);

        assertThat(unsigned).isEqualTo(SAVED_HTML);
        assertThat(signed).contains("汇报人：Delivery &amp; &lt;Owner&gt;")
                .contains("月报草稿")
                .doesNotContain("PRIVATE-ORDER", "PRIVATE-USER", "<script");
        assertThat(reports.selectById(report.getId()).getHtmlBody()).isEqualTo(SAVED_HTML);
        assertThat(html(report.getId(), null)).isEqualTo(unsigned);
    }

    @Test
    void keepsTheDownloadTenantScoped() throws Exception {
        Report report = reports.selectList(null).stream()
                .filter(item -> TENANT == item.getTenantId())
                .reduce((left, right) -> right)
                .orElseThrow();

        api.perform(get("/api/v1/insight/reports/{id}/html", report.getId())
                        .header("Authorization", "Bearer other-tenant"))
                .andExpect(status().isBadRequest());
        api.perform(get("/api/v1/insight/reports/{id}/html", report.getId()))
                .andExpect(status().isUnauthorized());
    }

    private String html(long id, String reporter) throws Exception {
        var request = get("/api/v1/insight/reports/{id}/html", id).header("Authorization", AUTH);
        if (reporter != null) request.param("reporter", reporter);
        return api.perform(request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private static void introspect(HttpExchange exchange) throws IOException {
        String authorization = exchange.getRequestHeaders().getFirst("Authorization");
        long tenant = "Bearer other-tenant".equals(authorization) ? TENANT + 1 : TENANT;
        byte[] body = ("{\"active\":true,\"userId\":7,\"username\":\"writer\",\"tenantId\":"
                + tenant + ",\"tenantStatus\":\"ACTIVE\",\"roles\":[\"ANALYST\"],"
                + "\"expiresAt\":\"2099-01-01T00:00:00Z\"}").getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, body.length);
        try (var output = exchange.getResponseBody()) {
            output.write(body);
        }
    }
}
