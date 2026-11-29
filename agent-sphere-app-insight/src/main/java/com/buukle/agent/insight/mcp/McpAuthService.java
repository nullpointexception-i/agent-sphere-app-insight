package com.buukle.agent.insight.mcp;

import com.buukle.agent.insight.security.AsIntrospectPort;
import com.buukle.agent.insight.security.IntrospectUnavailableException;
import com.buukle.agent.insight.security.dto.AsClaims;
import io.modelcontextprotocol.common.McpTransportContext;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * Authenticates MCP callers by introspecting the AgentSphere user token they forward.
 *
 * <p>The token is the caller's own opaque AS token; introspection resolves tenant and user, so the
 * MCP server needs no shared secret and no identity headers that AgentSphere would have to forge.
 * Used by both the transport security validator (initialize / tools/list / tools/call) and the tool
 * methods (depth-in-depth identity resolution).
 */
@Service
public class McpAuthService {

    private final AsIntrospectPort introspectPort;

    public McpAuthService(AsIntrospectPort introspectPort) {
        this.introspectPort = introspectPort;
    }

    /** Resolves the caller from the per-request MCP transport context. */
    public McpIdentity authenticate(McpTransportContext context) {
        Object raw = context == null ? null : context.get(McpConstants.CTX_KEY_AUTHORIZATION);
        return authenticateHeader(raw == null ? null : String.valueOf(raw));
    }

    /** Resolves the caller from a raw {@code Authorization} header value. */
    public McpIdentity authenticateHeader(String authorization) {
        if (!StringUtils.hasText(authorization) || !authorization.startsWith(McpConstants.BEARER_PREFIX)) {
            throw new McpAuthException("missing bearer token");
        }
        String token = authorization.substring(McpConstants.BEARER_PREFIX.length()).trim();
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
