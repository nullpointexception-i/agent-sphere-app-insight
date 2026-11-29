package com.buukle.agent.insight.mcp;

import com.buukle.agent.insight.security.AsIntrospectPort;
import com.buukle.agent.insight.security.IntrospectUnavailableException;
import com.buukle.agent.insight.security.dto.AsClaims;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * Verifies the AgentSphere user token forwarded by AgentSphere when it calls this MCP server.
 *
 * <p>The token is the caller's own opaque AS token; introspection resolves tenant and user, so the
 * MCP server never needs a shared secret or identity headers that AgentSphere would have to forge.
 */
@Service
public class McpAuthService {

    private static final String BEARER_PREFIX = "Bearer ";

    private final AsIntrospectPort introspectPort;

    public McpAuthService(AsIntrospectPort introspectPort) {
        this.introspectPort = introspectPort;
    }

    public McpIdentity authenticate(HttpServletRequest request) {
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (!StringUtils.hasText(authorization) || !authorization.startsWith(BEARER_PREFIX)) {
            throw new McpAuthException("missing bearer token");
        }
        String token = authorization.substring(BEARER_PREFIX.length()).trim();
        if (!StringUtils.hasText(token)) {
            throw new McpAuthException("missing bearer token");
        }
        AsClaims claims;
        try {
            claims = introspectPort.introspect(token);
        } catch (IntrospectUnavailableException e) {
            throw new McpAuthException("identity unavailable");
        }
        if (claims == null || !claims.active()) {
            throw new McpAuthException("invalid token");
        }
        if (!claims.tenantActive()) {
            throw new McpAuthException("tenant inactive");
        }
        if (claims.tenantId() == null || !StringUtils.hasText(claims.username())) {
            throw new McpAuthException("incomplete identity");
        }
        return new McpIdentity(claims.tenantId(), claims.username());
    }

    /** Tenant and user resolved from the forwarded user token. */
    public record McpIdentity(Long tenantId, String username) {
    }

    /** Raised when an MCP call cannot be authenticated. */
    public static class McpAuthException extends RuntimeException {
        public McpAuthException(String message) {
            super(message);
        }
    }
}
