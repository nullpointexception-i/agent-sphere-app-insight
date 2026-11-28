package com.buukle.agent.insight.security;

import com.buukle.agent.insight.security.dto.AsClaims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** Requires a valid AS token for insight APIs and fails closed when AS is unavailable. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class AsAuthFilter extends OncePerRequestFilter {

    private static final String API_PREFIX = "/api/v1/insight/";
    private static final String HEALTH_PATH = "/api/v1/insight/health";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String READ_METHOD_GET = "GET";
    private static final String READ_METHOD_HEAD = "HEAD";
    private static final String READ_METHOD_OPTIONS = "OPTIONS";
    private static final String DEFAULT_WRITE_ROLES = "ADMIN,TENANT_ADMIN,ANALYST";

    @Value("${insight.security.write-roles:" + DEFAULT_WRITE_ROLES + "}")
    void setWriteRoles(String roles) {
        this.writeRoles = parseRoles(roles);
    }

    private Set<String> writeRoles = parseRoles(DEFAULT_WRITE_ROLES);

    private final AsIntrospectPort introspectPort;

    public AsAuthFilter(AsIntrospectPort introspectPort) {
        this.introspectPort = introspectPort;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String path = request.getRequestURI();
        return !path.startsWith(API_PREFIX)
                || HEALTH_PATH.equals(path)
                || path.startsWith("/actuator/")
                || path.startsWith("/error");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (!StringUtils.hasText(authorization) || !authorization.startsWith(BEARER_PREFIX)) {
            writeError(response, HttpStatus.UNAUTHORIZED, "unauthorized");
            return;
        }

        String token = authorization.substring(BEARER_PREFIX.length()).trim();
        AsClaims claims;
        try {
            claims = introspectPort.introspect(token);
        } catch (IntrospectUnavailableException e) {
            writeError(response, HttpStatus.SERVICE_UNAVAILABLE, "identity_unavailable");
            return;
        }

        if (claims == null || !claims.active()) {
            writeError(response, HttpStatus.UNAUTHORIZED, "unauthorized");
            return;
        }
        if (!claims.tenantActive()) {
            writeError(response, HttpStatus.FORBIDDEN, "tenant_inactive");
            return;
        }
        if (isWrite(request) && !canWrite(claims)) {
            writeError(response, HttpStatus.FORBIDDEN, "forbidden");
            return;
        }

        request.setAttribute(AsClaims.REQUEST_ATTRIBUTE, claims);
        try {
            filterChain.doFilter(request, response);
        } finally {
            request.removeAttribute(AsClaims.REQUEST_ATTRIBUTE);
        }
    }

    private static void writeError(HttpServletResponse response, HttpStatus status, String code)
            throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("{\"error\":\"" + code + "\"}");
    }

    private static boolean isWrite(HttpServletRequest request) {
        String method = request.getMethod();
        return !READ_METHOD_GET.equalsIgnoreCase(method)
                && !READ_METHOD_HEAD.equalsIgnoreCase(method)
                && !READ_METHOD_OPTIONS.equalsIgnoreCase(method);
    }

    private boolean canWrite(AsClaims claims) {
        return claims.roles().stream()
                .filter(role -> role != null)
                .map(role -> role.trim().toUpperCase(Locale.ROOT))
                .anyMatch(writeRoles::contains);
    }

    private static Set<String> parseRoles(String roles) {
        return Arrays.stream(roles.split(","))
                .map(String::trim)
                .filter(role -> !role.isEmpty())
                .map(role -> role.toUpperCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
    }
}
