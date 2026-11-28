package com.buukle.agent.insight.mcp;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Service token and HMAC settings for the MCP endpoint. */
@ConfigurationProperties(prefix = "insight.mcp")
public record McpProperties(String serviceToken, String hmacSecret, boolean requireSignature) {

    public McpProperties {
        serviceToken = serviceToken == null ? "" : serviceToken;
        hmacSecret = hmacSecret == null ? "" : hmacSecret;
    }
}
