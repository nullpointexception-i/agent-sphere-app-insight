package com.buukle.agent.insight.module.datasource.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.dataset.entity.Dataset;
import com.buukle.agent.insight.module.dataset.entity.DatasetRow;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.entity.FieldMapping;
import com.buukle.agent.insight.module.dataset.mapper.DatasetMapper;
import com.buukle.agent.insight.module.dataset.mapper.DatasetRowMapper;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.dataset.mapper.FieldMappingMapper;
import com.buukle.agent.insight.module.datasource.dto.ImportResultVO;
import com.buukle.agent.insight.module.datasource.dto.JdbcConfig;
import com.buukle.agent.insight.module.datasource.entity.Datasource;
import com.buukle.agent.insight.module.datasource.mapper.DatasourceMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Copies a read-only JDBC table into dataset rows. */
@Service
public class JdbcSyncService {

    private static final int MAX_ROWS = 20_000;
    private static final int MAX_COLUMNS = 100;
    private static final int BATCH_SIZE = 500;
    private static final String SOURCE_JDBC = "JDBC";
    private static final String ENTITY_JDBC = "jdbc";
    private static final String GRAIN_ROW = "row";
    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String STATUS_RELEASED = "RELEASED";
    private static final String DATA_TYPE_TEXT = "TEXT";
    private static final String URL_PREFIX = "jdbc:";
    private static final Pattern IDENTIFIER = Pattern.compile("^[A-Za-z_][A-Za-z0-9_]*$");
    private static final Pattern ENV_NAME = Pattern.compile("^[A-Za-z_][A-Za-z0-9_]*$");

    private final DatasourceMapper datasourceMapper;
    private final DatasetMapper datasetMapper;
    private final DatasetVersionMapper datasetVersionMapper;
    private final FieldMappingMapper fieldMappingMapper;
    private final DatasetRowMapper datasetRowMapper;
    private final ObjectMapper objectMapper;

    public JdbcSyncService(DatasourceMapper datasourceMapper, DatasetMapper datasetMapper,
                           DatasetVersionMapper datasetVersionMapper,
                           FieldMappingMapper fieldMappingMapper,
                           DatasetRowMapper datasetRowMapper, ObjectMapper objectMapper) {
        this.datasourceMapper = datasourceMapper;
        this.datasetMapper = datasetMapper;
        this.datasetVersionMapper = datasetVersionMapper;
        this.fieldMappingMapper = fieldMappingMapper;
        this.datasetRowMapper = datasetRowMapper;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public ImportResultVO sync(Long datasourceId, Long tenantId, Long userId, String username) {
        Datasource datasource = datasourceMapper.selectOne(Wrappers.<Datasource>lambdaQuery()
                .eq(Datasource::getId, datasourceId)
                .eq(Datasource::getTenantId, tenantId)
                .eq(Datasource::getSourceType, SOURCE_JDBC)
                .eq(Datasource::getDeleteFlag, false));
        if (datasource == null) {
            throw new IllegalArgumentException("jdbc datasource not found");
        }
        JdbcConfig config = parse(datasource.getConfig());
        validate(config);
        List<Map<String, String>> rows = read(config);
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("jdbc table has no data rows");
        }

        Dataset dataset = new Dataset();
        dataset.setTenantId(tenantId);
        dataset.setDatasourceId(datasource.getId());
        dataset.setName(datasource.getName());
        dataset.setEntity(ENTITY_JDBC);
        dataset.setGrain(GRAIN_ROW);
        dataset.setStatus(STATUS_ACTIVE);
        dataset.setCreatedBy(userId);
        dataset.setCreatedByName(username);
        datasetMapper.insert(dataset);

        String version = "jdbc-" + Long.toString(System.currentTimeMillis(), 36);
        DatasetVersion datasetVersion = new DatasetVersion();
        datasetVersion.setTenantId(tenantId);
        datasetVersion.setDatasetId(dataset.getId());
        datasetVersion.setVersion(version);
        datasetVersion.setStatus(STATUS_RELEASED);
        datasetVersion.setAsOf(asOf(config.period()));
        datasetVersion.setRowCount((long) rows.size());
        datasetVersion.setCreatedBy(userId);
        datasetVersion.setCreatedByName(username);
        datasetVersionMapper.insert(datasetVersion);

        insertMappings(tenantId, datasetVersion.getId(), config.columns());
        insertRows(tenantId, datasetVersion.getId(), rows);
        return new ImportResultVO(dataset.getId(), datasetVersion.getId(), version,
                rows.size(), config.columns());
    }

    private JdbcConfig parse(String json) {
        try {
            return objectMapper.readValue(json, JdbcConfig.class);
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to read jdbc datasource config");
        }
    }

    private static void validate(JdbcConfig config) {
        if (config == null || !StringUtils.hasText(config.url())
                || !config.url().trim().toLowerCase().startsWith(URL_PREFIX)) {
            throw new IllegalArgumentException("jdbc url is required");
        }
        if (!StringUtils.hasText(config.passwordEnv())
                || !ENV_NAME.matcher(config.passwordEnv().trim()).matches()) {
            throw new IllegalArgumentException("passwordEnv must be an environment variable name");
        }
        if (!StringUtils.hasText(config.table()) || !IDENTIFIER.matcher(config.table().trim()).matches()) {
            throw new IllegalArgumentException("invalid table name");
        }
        if (config.columns() == null || config.columns().isEmpty()
                || config.columns().size() > MAX_COLUMNS) {
            throw new IllegalArgumentException("columns are required");
        }
        for (String column : config.columns()) {
            if (!StringUtils.hasText(column) || !IDENTIFIER.matcher(column.trim()).matches()) {
                throw new IllegalArgumentException("invalid column name: " + column);
            }
        }
    }

    private List<Map<String, String>> read(JdbcConfig config) {
        String password = System.getenv(config.passwordEnv().trim());
        if (!StringUtils.hasText(password)) {
            throw new IllegalArgumentException(
                    "password environment variable is not set: " + config.passwordEnv());
        }
        String sql = selectSql(config);
        List<Map<String, String>> rows = new ArrayList<>();
        try (Connection connection = DriverManager.getConnection(
                config.url().trim(), config.username(), password);
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setMaxRows(MAX_ROWS);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    Map<String, String> row = new LinkedHashMap<>();
                    for (String column : config.columns()) {
                        row.put(column, resultSet.getString(column));
                    }
                    rows.add(row);
                }
            }
            return rows;
        } catch (Exception e) {
            throw new IllegalArgumentException("jdbc read failed: " + e.getMessage());
        }
    }

    private static String selectSql(JdbcConfig config) {
        String columns = config.columns().stream()
                .map(column -> "\"" + column.trim() + "\"")
                .reduce((left, right) -> left + ", " + right)
                .orElseThrow();
        return "SELECT " + columns + " FROM \"" + config.table().trim() + "\"";
    }

    private void insertMappings(Long tenantId, Long versionId, List<String> columns) {
        List<FieldMapping> batch = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int index = 0; index < columns.size(); index++) {
            String physical = columns.get(index).trim();
            String label = SemanticFields.label(physical);
            String semantic = SemanticFields.resolve(label);
            if (semantic == null || !seen.add(semantic)) {
                semantic = SemanticFields.unmapped(index + 1, seen);
            }
            FieldMapping mapping = new FieldMapping();
            mapping.setTenantId(tenantId);
            mapping.setDatasetVersionId(versionId);
            mapping.setEntity(ENTITY_JDBC);
            mapping.setSemanticField(semantic);
            mapping.setPhysicalColumn(physical);
            mapping.setLabel(label);
            mapping.setDataType(DATA_TYPE_TEXT);
            batch.add(mapping);
        }
        if (!batch.isEmpty()) {
            fieldMappingMapper.insertBatch(batch);
        }
    }

    private void insertRows(Long tenantId, Long versionId, List<Map<String, String>> rows) {
        List<DatasetRow> batch = new ArrayList<>();
        int rowNo = 1;
        for (Map<String, String> row : rows) {
            try {
                DatasetRow entity = new DatasetRow();
                entity.setTenantId(tenantId);
                entity.setDatasetVersionId(versionId);
                entity.setRowNo(rowNo++);
                entity.setData(objectMapper.writeValueAsString(row));
                batch.add(entity);
            } catch (Exception e) {
                throw new IllegalArgumentException("unable to serialize jdbc row " + rowNo);
            }
            if (batch.size() >= BATCH_SIZE) {
                datasetRowMapper.insertBatch(batch);
                batch.clear();
            }
        }
        if (!batch.isEmpty()) {
            datasetRowMapper.insertBatch(batch);
        }
    }

    private static LocalDate asOf(String period) {
        if (!StringUtils.hasText(period)) {
            return null;
        }
        try {
            return YearMonth.parse(period.trim()).atDay(1);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("period must be yyyy-MM");
        }
    }
}
