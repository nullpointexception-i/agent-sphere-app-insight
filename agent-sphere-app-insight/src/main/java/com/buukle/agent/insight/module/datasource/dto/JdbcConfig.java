package com.buukle.agent.insight.module.datasource.dto;

import java.util.List;

/** Stored JDBC connection settings; the password itself lives in an environment variable. */
public record JdbcConfig(
        String url,
        String username,
        String passwordEnv,
        String table,
        List<String> columns,
        String period) {
}
