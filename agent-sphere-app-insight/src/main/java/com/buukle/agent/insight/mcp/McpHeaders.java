package com.buukle.agent.insight.mcp;

/** Service-to-service auth headers used by AgentSphere when calling this MCP server. */
public final class McpHeaders {

    public static final String SERVICE_TOKEN = "X-AS-Service-Token";
    public static final String TENANT = "X-AS-Tenant";
    public static final String USER = "X-AS-User";
    public static final String TIMESTAMP = "X-AS-Ts";
    public static final String SIGNATURE = "X-AS-Signature";

    private McpHeaders() {
    }
}
