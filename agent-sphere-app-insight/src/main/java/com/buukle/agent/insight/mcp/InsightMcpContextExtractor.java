package com.buukle.agent.insight.mcp;

import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.server.McpTransportContextExtractor;
import org.springframework.web.servlet.function.ServerRequest;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Copies the incoming Authorization header into the MCP transport context.
 *
 * <p>Only extraction/normalization happens here; validation is performed by
 * {@link InsightMcpSecurityValidator} before any tool executes.
 */
public class InsightMcpContextExtractor implements McpTransportContextExtractor<ServerRequest> {

    @Override
    public McpTransportContext extract(ServerRequest request) {
        Map<String, Object> values = new LinkedHashMap<>(2);
        header(request, McpConstants.HEADER_AUTHORIZATION)
                .ifPresent(value -> values.put(McpConstants.CTX_KEY_AUTHORIZATION, value));
        return new InsightMcpTransportContext(values);
    }

    private Optional<String> header(ServerRequest request, String name) {
        List<String> values = request.headers().header(name);
        if (values == null || values.isEmpty()) {
            return Optional.empty();
        }
        String value = values.get(0);
        return value == null || value.isBlank() ? Optional.empty() : Optional.of(value.trim());
    }
}
