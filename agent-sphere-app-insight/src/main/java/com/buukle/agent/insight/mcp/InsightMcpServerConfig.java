package com.buukle.agent.insight.mcp;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.json.jackson.JacksonMcpJsonMapper;
import io.modelcontextprotocol.server.transport.WebMvcStatelessServerTransport;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.mcp.server.common.autoconfigure.properties.McpServerStreamableHttpProperties;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Insight MCP server assembly (STATELESS / Streamable HTTP).
 *
 * <p>All insight tools are exposed by {@link InsightMcpTools} through {@code @McpTool} annotations;
 * this configuration only replaces the auto-configured transport to install the per-request context
 * extractor and the user-token security validator.
 *
 * <p>{@code @ConditionalOnProperty} must stay: the injected {@code mcpServerObjectMapper} is provided
 * by Spring AI's MCP auto-configuration, which is conditional on the same property. Without it, the
 * application fails to start when MCP is disabled.
 */
@Slf4j
@Configuration
@ConditionalOnProperty(prefix = "spring.ai.mcp.server", name = "enabled", havingValue = "true")
public class InsightMcpServerConfig {

    @Bean
    public WebMvcStatelessServerTransport webMvcStatelessServerTransport(
            @Qualifier("mcpServerObjectMapper") ObjectMapper mcpObjectMapper,
            McpServerStreamableHttpProperties streamableProperties,
            McpAuthService authService) {
        log.info("[MCP] Insight MCP server assembled, endpoint={}",
                streamableProperties.getMcpEndpoint());
        return WebMvcStatelessServerTransport.builder()
                .jsonMapper(new JacksonMcpJsonMapper(mcpObjectMapper))
                .messageEndpoint(streamableProperties.getMcpEndpoint())
                .contextExtractor(new InsightMcpContextExtractor())
                .securityValidator(new InsightMcpSecurityValidator(authService))
                .build();
    }
}
