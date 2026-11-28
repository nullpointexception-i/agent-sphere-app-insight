package com.buukle.agent.insight.module.datasource.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/** Registers a read-only JDBC table as a data source. */
public record JdbcDatasourceDTO(
        @NotBlank String name,
        @NotBlank String url,
        String username,
        @NotBlank String passwordEnv,
        @NotBlank String table,
        @NotEmpty List<String> columns,
        String period) {
}
