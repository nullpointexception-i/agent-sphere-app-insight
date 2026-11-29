package com.buukle.agent.insight.mcp;

/** Shared constants for the Insight MCP endpoint. */
public final class McpConstants {

    /** Standard HTTP header carrying the caller's AgentSphere opaque token. */
    public static final String HEADER_AUTHORIZATION = "Authorization";
    public static final String BEARER_PREFIX = "Bearer ";

    /** Transport-context key holding the raw Authorization header value. */
    public static final String CTX_KEY_AUTHORIZATION = "authorization";

    private McpConstants() {
    }
}
