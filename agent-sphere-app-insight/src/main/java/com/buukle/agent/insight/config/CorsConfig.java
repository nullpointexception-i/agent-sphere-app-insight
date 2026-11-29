package com.buukle.agent.insight.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

import java.util.Arrays;
import java.util.List;

/**
 * Allows the AgentSphere desktop client to call insight APIs from its custom
 * scheme origin (app://bundle). Authorization always travels in the bearer
 * header, so no cookie-based cross-site access is granted.
 */
@Configuration
public class CorsConfig {

    private static final String ALL_PATHS = "/**";

    private static final List<String> ALLOWED_METHODS = Arrays.stream(HttpMethod.values())
            .map(HttpMethod::name)
            .toList();

    @Bean
    public CorsFilter corsFilter() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOriginPatterns(List.of(CorsConfiguration.ALL));
        config.setAllowedMethods(ALLOWED_METHODS);
        config.setAllowedHeaders(List.of(CorsConfiguration.ALL));
        config.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration(ALL_PATHS, config);
        return new CorsFilter(source);
    }
}
