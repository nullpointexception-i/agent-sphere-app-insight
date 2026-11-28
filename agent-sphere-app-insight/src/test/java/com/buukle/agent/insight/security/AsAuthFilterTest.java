package com.buukle.agent.insight.security;

import com.buukle.agent.insight.security.dto.AsClaims;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class AsAuthFilterTest {

    private static final String HEALTH = "/api/v1/insight/health";
    private static final String PROTECTED = "/api/v1/insight/overview";

    private static AsClaims claims(boolean active, String tenantStatus) {
        return new AsClaims(active, 7L, "tester", 3L, "tenant-3", tenantStatus,
                List.of("ANALYST"), Instant.now().plusSeconds(600));
    }

    private static AsClaims claimsWithRole(String... roles) {
        return new AsClaims(true, 7L, "tester", 3L, "tenant-3", "ACTIVE",
                List.of(roles), Instant.now().plusSeconds(600));
    }

    private static MockHttpServletRequest request(String path, String token) {
        return request("GET", path, token);
    }

    private static MockHttpServletRequest request(String method, String path, String token) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        if (token != null) {
            request.addHeader("Authorization", "Bearer " + token);
        }
        return request;
    }

    private static void run(AsAuthFilter filter, MockHttpServletRequest request,
                            MockHttpServletResponse response, FilterChain chain) throws Exception {
        filter.doFilter(request, response, chain);
    }

    @Test
    void healthIsPublic() throws Exception {
        AsAuthFilter filter = new AsAuthFilter(token -> null);
        MockHttpServletResponse response = new MockHttpServletResponse();
        run(filter, request(HEALTH, null), response, (req, res) -> {
        });
        assertEquals(200, response.getStatus());
    }

    @Test
    void missingTokenIsRejected() throws Exception {
        AsAuthFilter filter = new AsAuthFilter(token -> null);
        MockHttpServletResponse response = new MockHttpServletResponse();
        run(filter, request(PROTECTED, null), response, (req, res) -> {
        });
        assertEquals(401, response.getStatus());
    }

    @Test
    void invalidTokenIsRejected() throws Exception {
        AsAuthFilter filter = new AsAuthFilter(token -> null);
        MockHttpServletResponse response = new MockHttpServletResponse();
        run(filter, request(PROTECTED, "bad"), response, (req, res) -> {
        });
        assertEquals(401, response.getStatus());
    }

    @Test
    void inactiveOrSuspendedTenantIsRejected() throws Exception {
        AsAuthFilter inactive = new AsAuthFilter(token -> claims(false, "ACTIVE"));
        MockHttpServletResponse inactiveResponse = new MockHttpServletResponse();
        run(inactive, request(PROTECTED, "t"), inactiveResponse, (req, res) -> {
        });
        assertEquals(401, inactiveResponse.getStatus());

        AsAuthFilter suspended = new AsAuthFilter(token -> claims(true, "SUSPENDED"));
        MockHttpServletResponse suspendedResponse = new MockHttpServletResponse();
        run(suspended, request(PROTECTED, "t"), suspendedResponse, (req, res) -> {
        });
        assertEquals(403, suspendedResponse.getStatus());
    }

    @Test
    void validTokenPopulatesRequestAttribute() throws Exception {
        AsAuthFilter filter = new AsAuthFilter(token -> claims(true, "ACTIVE"));
        MockHttpServletRequest request = request(PROTECTED, "good");
        MockHttpServletResponse response = new MockHttpServletResponse();
        run(filter, request, response, (req, res) ->
                assertNotNull(req.getAttribute(AsClaims.REQUEST_ATTRIBUTE)));
        assertEquals(200, response.getStatus());
    }

    @Test
    void writeRequiresWriteRole() throws Exception {
        AsAuthFilter userFilter = new AsAuthFilter(token -> claimsWithRole("USER"));
        MockHttpServletResponse forbidden = new MockHttpServletResponse();
        run(userFilter, request("POST", "/api/v1/insight/findings/scan", "t"),
                forbidden, (req, res) -> {
                });
        assertEquals(403, forbidden.getStatus());

        AsAuthFilter analystFilter = new AsAuthFilter(token -> claimsWithRole("analyst"));
        MockHttpServletResponse allowed = new MockHttpServletResponse();
        run(analystFilter, request("POST", "/api/v1/insight/findings/scan", "t"),
                allowed, (req, res) -> {
                });
        assertEquals(200, allowed.getStatus());
    }

    @Test
    void introspectionFailureFailsClosed() throws Exception {
        AsAuthFilter filter = new AsAuthFilter(token -> {
            throw new IntrospectUnavailableException("down");
        });
        MockHttpServletResponse response = new MockHttpServletResponse();
        run(filter, request(PROTECTED, "t"), response, (req, res) -> {
        });
        assertEquals(503, response.getStatus());
    }
}
