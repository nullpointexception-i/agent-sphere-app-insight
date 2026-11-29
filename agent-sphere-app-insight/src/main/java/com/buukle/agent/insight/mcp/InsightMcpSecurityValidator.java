package com.buukle.agent.insight.mcp;

import io.modelcontextprotocol.server.transport.ServerTransportSecurityException;
import io.modelcontextprotocol.server.transport.ServerTransportSecurityValidator;

import java.util.List;
import java.util.Map;

/**
 * Transport-level MCP security: every request (initialize / tools/list / tools/call) must carry a
 * valid AgentSphere user token.
 *
 * <p>Enforcing this at the transport layer avoids the "connectable but discoverable" state where
 * tool names and input schemas are exposed without authentication; the tool methods still resolve
 * identity themselves as defence in depth.
 */
public class InsightMcpSecurityValidator implements ServerTransportSecurityValidator {

    private static final int HTTP_UNAUTHORIZED = 401;

    private final McpAuthService authService;

    public InsightMcpSecurityValidator(McpAuthService authService) {
        this.authService = authService;
    }

    @Override
    public void validateHeaders(Map<String, List<String>> headers)
            throws ServerTransportSecurityException {
        try {
            authService.authenticateHeader(
                    firstHeader(headers, McpConstants.HEADER_AUTHORIZATION));
        } catch (McpAuthService.McpAuthException e) {
            throw new ServerTransportSecurityException(HTTP_UNAUTHORIZED, e.getMessage());
        }
    }

    /** HTTP header names are case-insensitive; different transports expose different capitalization. */
    private String firstHeader(Map<String, List<String>> headers, String name) {
        if (headers == null || headers.isEmpty()) {
            return null;
        }
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            if (entry.getKey() == null || !entry.getKey().equalsIgnoreCase(name)) {
                continue;
            }
            List<String> values = entry.getValue();
            if (values == null || values.isEmpty()) {
                return null;
            }
            String value = values.get(0);
            return value == null || value.isBlank() ? null : value.trim();
        }
        return null;
    }
}
