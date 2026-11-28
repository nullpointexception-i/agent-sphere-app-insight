package com.buukle.agent.insight.config;

import com.buukle.agent.insight.security.AsIntrospectClient;
import com.buukle.agent.insight.security.AsIntrospectPort;
import com.buukle.agent.insight.security.IntrospectCache;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AsClientConfig {

    @Bean
    public IntrospectCache introspectCache(AsProperties properties) {
        return new IntrospectCache(properties.cacheTtlSeconds());
    }

    @Bean
    public AsIntrospectPort asIntrospectPort(AsProperties properties,
                                             IntrospectCache cache,
                                             ObjectMapper objectMapper) {
        return new AsIntrospectClient(properties.baseUrl(), properties.serviceToken(),
                properties.hmacSecret(), cache, objectMapper);
    }
}
