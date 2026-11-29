package com.buukle.agent.insight.mcp;

import io.modelcontextprotocol.common.McpTransportContext;

import java.util.Map;

/** Immutable per-request MCP transport context. */
public class InsightMcpTransportContext implements McpTransportContext {

    private final Map<String, Object> values;

    public InsightMcpTransportContext(Map<String, Object> values) {
        this.values = Map.copyOf(values);
    }

    @Override
    public Object get(String key) {
        return values.get(key);
    }
}
