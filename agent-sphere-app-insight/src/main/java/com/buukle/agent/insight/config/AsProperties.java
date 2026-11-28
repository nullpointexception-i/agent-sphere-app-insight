package com.buukle.agent.insight.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** AgentSphere integration settings. */
@ConfigurationProperties(prefix = "insight.as")
public record AsProperties(
        String baseUrl,
        String serviceToken,
        String hmacSecret,
        long cacheTtlSeconds) {

    public AsProperties {
        baseUrl = baseUrl == null || baseUrl.isBlank() ? "http://localhost:8080" : baseUrl;
        serviceToken = serviceToken == null ? "" : serviceToken;
        hmacSecret = hmacSecret == null ? "" : hmacSecret;
        cacheTtlSeconds = cacheTtlSeconds <= 0 ? 60 : cacheTtlSeconds;
    }
}
