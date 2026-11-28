package com.buukle.agent.insight.module.datasource.service;

import com.buukle.agent.insight.module.datasource.dto.JdbcConfig;
import com.buukle.agent.insight.module.datasource.dto.JdbcDatasourceDTO;
import com.buukle.agent.insight.module.datasource.entity.Datasource;
import com.buukle.agent.insight.module.datasource.mapper.DatasourceMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.regex.Pattern;

/** Registers and validates JDBC data sources without storing passwords. */
@Service
public class JdbcDatasourceService {

    private static final String SOURCE_JDBC = "JDBC";
    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String URL_PREFIX = "jdbc:";
    private static final Pattern IDENTIFIER = Pattern.compile("^[A-Za-z_][A-Za-z0-9_]*$");
    private static final Pattern ENV_NAME = Pattern.compile("^[A-Za-z_][A-Za-z0-9_]*$");
    private static final int MAX_COLUMNS = 100;

    private final DatasourceMapper datasourceMapper;
    private final ObjectMapper objectMapper;

    public JdbcDatasourceService(DatasourceMapper datasourceMapper, ObjectMapper objectMapper) {
        this.datasourceMapper = datasourceMapper;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public Long register(JdbcDatasourceDTO request, Long tenantId, Long userId, String username) {
        validate(request);
        JdbcConfig config = new JdbcConfig(request.url().trim(), request.username(),
                request.passwordEnv().trim(), request.table().trim(),
                request.columns().stream().map(String::trim).toList(), request.period());
        Datasource datasource = new Datasource();
        datasource.setTenantId(tenantId);
        datasource.setName(request.name().trim());
        datasource.setSourceType(SOURCE_JDBC);
        datasource.setConfig(writeConfig(config));
        datasource.setStatus(STATUS_ACTIVE);
        datasource.setCreatedBy(userId);
        datasource.setCreatedByName(username);
        datasourceMapper.insert(datasource);
        return datasource.getId();
    }

    private String writeConfig(JdbcConfig config) {
        try {
            return objectMapper.writeValueAsString(config);
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to store jdbc config");
        }
    }

    private static void validate(JdbcDatasourceDTO request) {
        if (request == null || !StringUtils.hasText(request.name())) {
            throw new IllegalArgumentException("name is required");
        }
        if (!StringUtils.hasText(request.url())
                || !request.url().trim().toLowerCase().startsWith(URL_PREFIX)) {
            throw new IllegalArgumentException("jdbc url is required");
        }
        if (!StringUtils.hasText(request.passwordEnv())
                || !ENV_NAME.matcher(request.passwordEnv().trim()).matches()) {
            throw new IllegalArgumentException("passwordEnv must be an environment variable name");
        }
        if (!StringUtils.hasText(request.table())
                || !IDENTIFIER.matcher(request.table().trim()).matches()) {
            throw new IllegalArgumentException("invalid table name");
        }
        List<String> columns = request.columns();
        if (columns == null || columns.isEmpty() || columns.size() > MAX_COLUMNS) {
            throw new IllegalArgumentException("columns are required");
        }
        for (String column : columns) {
            if (!StringUtils.hasText(column) || !IDENTIFIER.matcher(column.trim()).matches()) {
                throw new IllegalArgumentException("invalid column name: " + column);
            }
        }
    }
}
