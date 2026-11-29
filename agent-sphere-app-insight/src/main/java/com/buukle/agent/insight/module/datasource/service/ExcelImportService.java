package com.buukle.agent.insight.module.datasource.service;

import com.buukle.agent.insight.module.dataset.entity.Dataset;
import com.buukle.agent.insight.module.dataset.entity.DatasetRow;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.entity.FieldMapping;
import com.buukle.agent.insight.module.dataset.mapper.DatasetMapper;
import com.buukle.agent.insight.module.dataset.mapper.DatasetRowMapper;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.dataset.mapper.FieldMappingMapper;
import com.buukle.agent.insight.module.datasource.dto.ImportResultVO;
import com.buukle.agent.insight.module.datasource.entity.Datasource;
import com.buukle.agent.insight.module.datasource.mapper.DatasourceMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Persists a workbook sheet as a dataset version, one JSONB row per Excel row. */
@Service
public class ExcelImportService {

    private static final long MAX_FILE_BYTES = 20L * 1024 * 1024;
    private static final int MAX_ROWS = 20_000;
    private static final int MAX_COLUMNS = 100;
    private static final int BATCH_SIZE = 500;
    private static final Pattern PERIOD = Pattern.compile("^\\d{4}-\\d{2}$");

    private static final String SOURCE_EXCEL = "EXCEL";
    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String STATUS_RELEASED = "RELEASED";
    private static final String DATA_TYPE_TEXT = "TEXT";
    private static final String ENTITY_UPLOAD = "upload";
    private static final String GRAIN_ROW = "row";

    private final DatasourceMapper datasourceMapper;
    private final DatasetMapper datasetMapper;
    private final DatasetVersionMapper datasetVersionMapper;
    private final FieldMappingMapper fieldMappingMapper;
    private final DatasetRowMapper datasetRowMapper;
    private final ObjectMapper objectMapper;
    private final SemanticFieldResolver semanticFieldResolver;
    private final DerivedFieldService derivedFieldService;

    public ExcelImportService(DatasourceMapper datasourceMapper, DatasetMapper datasetMapper,
                              DatasetVersionMapper datasetVersionMapper,
                              FieldMappingMapper fieldMappingMapper,
                              DatasetRowMapper datasetRowMapper, ObjectMapper objectMapper,
                              SemanticFieldResolver semanticFieldResolver,
                              DerivedFieldService derivedFieldService) {
        this.datasourceMapper = datasourceMapper;
        this.datasetMapper = datasetMapper;
        this.datasetVersionMapper = datasetVersionMapper;
        this.fieldMappingMapper = fieldMappingMapper;
        this.datasetRowMapper = datasetRowMapper;
        this.objectMapper = objectMapper;
        this.semanticFieldResolver = semanticFieldResolver;
        this.derivedFieldService = derivedFieldService;
    }

    @Transactional
    public ImportResultVO importWorkbook(MultipartFile file, String datasetName, String sheetName,
                                         String period, Long tenantId, Long userId, String username) {
        return importWorkbook(file, datasetName, sheetName, period, tenantId, userId,
                username, null);
    }

    @Transactional
    public ImportResultVO importWorkbook(MultipartFile file, String datasetName, String sheetName,
                                         String period, Long tenantId, Long userId,
                                         String username, String packCode) {
        validate(file, tenantId);
        try {
            return importWorkbook(file.getBytes(), file.getOriginalFilename(), datasetName,
                    sheetName, period, tenantId, userId, username, packCode);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to read workbook: " + e.getMessage());
        }
    }

    /**
     * Imports one worksheet from raw bytes. The batch job calls this method per
     * sheet so a single bad sheet cannot roll back the rest of the workbook.
     */
    @Transactional
    public ImportResultVO importWorkbook(byte[] content, String fileName, String datasetName,
                                         String sheetName, String period, Long tenantId,
                                         Long userId, String username) {
        return importWorkbook(content, fileName, datasetName, sheetName, period,
                tenantId, userId, username, null);
    }

    @Transactional
    public ImportResultVO importWorkbook(byte[] content, String fileName, String datasetName,
                                         String sheetName, String period, Long tenantId,
                                         Long userId, String username, String packCode) {
        validateContent(content, fileName, tenantId);
        String name = StringUtils.hasText(datasetName)
                ? datasetName.trim() : stripExtension(fileName);
        String effectivePeriod = StringUtils.hasText(period) && PERIOD.matcher(period.trim()).matches()
                ? period.trim() : null;

        ParsedSheet parsed = parse(content, sheetName);
        if (parsed.rows().isEmpty()) {
            throw new IllegalArgumentException("sheet has no data rows");
        }

        Datasource datasource = new Datasource();
        datasource.setTenantId(tenantId);
        datasource.setName(name);
        datasource.setSourceType(SOURCE_EXCEL);
        datasource.setConfig("{}");
        datasource.setStatus(STATUS_ACTIVE);
        datasource.setCreatedBy(userId);
        datasource.setCreatedByName(username);
        datasourceMapper.insert(datasource);

        Dataset dataset = new Dataset();
        dataset.setTenantId(tenantId);
        dataset.setDatasourceId(datasource.getId());
        dataset.setName(name);
        dataset.setEntity(ENTITY_UPLOAD);
        dataset.setGrain(GRAIN_ROW);
        dataset.setStatus(STATUS_ACTIVE);
        dataset.setCreatedBy(userId);
        dataset.setCreatedByName(username);
        datasetMapper.insert(dataset);

        String hash = sha256(content);
        String version = "v" + hash.substring(0, 12);
        LocalDate asOf = effectivePeriod == null ? null
                : YearMonth.parse(effectivePeriod).atDay(1);
        DatasetVersion datasetVersion = new DatasetVersion();
        datasetVersion.setTenantId(tenantId);
        datasetVersion.setDatasetId(dataset.getId());
        datasetVersion.setVersion(version);
        datasetVersion.setStatus(STATUS_RELEASED);
        datasetVersion.setAsOf(asOf);
        datasetVersion.setRowCount((long) parsed.rows().size());
        datasetVersion.setFileHash(hash);
        datasetVersion.setCreatedBy(userId);
        datasetVersion.setCreatedByName(username);
        datasetVersionMapper.insert(datasetVersion);

        insertFieldMappings(tenantId, datasetVersion.getId(), parsed, packCode);
        insertRows(tenantId, datasetVersion.getId(), parsed, packCode);

        return new ImportResultVO(dataset.getId(), datasetVersion.getId(), version,
                parsed.rows().size(), parsed.columns());
    }

    /** Lists visible, non-empty sheet names in workbook order. */
    public List<String> listDataSheets(byte[] content, boolean allSheets) {
        if (content == null || content.length == 0) {
            throw new IllegalArgumentException("file is required");
        }
        try (InputStream input = new ByteArrayInputStream(content);
             Workbook workbook = WorkbookFactory.create(input)) {
            List<String> names = new ArrayList<>();
            for (int index = 0; index < workbook.getNumberOfSheets(); index++) {
                if (workbook.isSheetHidden(index) || workbook.isSheetVeryHidden(index)) {
                    continue;
                }
                Sheet sheet = workbook.getSheetAt(index);
                if (!hasDataRows(sheet)) {
                    continue;
                }
                names.add(sheet.getSheetName());
                if (!allSheets) {
                    break;
                }
            }
            if (names.isEmpty()) {
                throw new IllegalArgumentException("workbook has no data sheets");
            }
            return names;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to read workbook: " + e.getMessage());
        }
    }

    private static boolean hasDataRows(Sheet sheet) {
        DataFormatter formatter = new DataFormatter(Locale.ROOT);
        FormulaEvaluator evaluator = sheet.getWorkbook().getCreationHelper().createFormulaEvaluator();
        int headerRow = findHeaderRow(sheet, formatter);
        for (int index = headerRow + 1; index <= sheet.getLastRowNum(); index++) {
            Row row = sheet.getRow(index);
            if (row == null) {
                continue;
            }
            for (int column = 0; column < Math.min(row.getLastCellNum(), MAX_COLUMNS); column++) {
                if (!valueOf(row.getCell(column), formatter, evaluator).isBlank()) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void validate(MultipartFile file, Long tenantId) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("file is required");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new IllegalArgumentException("file exceeds 20 MB");
        }
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        validateFileName(file.getOriginalFilename());
    }

    private static void validateContent(byte[] content, String fileName, Long tenantId) {
        if (content == null || content.length == 0) {
            throw new IllegalArgumentException("file is required");
        }
        if (content.length > MAX_FILE_BYTES) {
            throw new IllegalArgumentException("file exceeds 20 MB");
        }
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        validateFileName(fileName);
    }

    private static void validateFileName(String name) {
        if (name == null) {
            throw new IllegalArgumentException("file name is required");
        }
        String lower = name.toLowerCase(Locale.ROOT);
        if (!lower.endsWith(".xlsx") && !lower.endsWith(".xls")) {
            throw new IllegalArgumentException("only .xlsx and .xls are supported");
        }
    }

    private ParsedSheet parse(byte[] content, String sheetName) {
        try (InputStream input = new ByteArrayInputStream(content);
             Workbook workbook = WorkbookFactory.create(input)) {
            Sheet sheet = selectSheet(workbook, sheetName);
            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
            DataFormatter formatter = new DataFormatter(Locale.ROOT);
            int headerRowIndex = findHeaderRow(sheet, formatter);
            Row headerRow = sheet.getRow(headerRowIndex);
            if (headerRow == null) {
                throw new IllegalArgumentException("header row is missing");
            }

            List<String> columns = new ArrayList<>();
            List<String> headers = new ArrayList<>();
            Set<String> used = new HashSet<>();
            int columnCount = Math.min(headerRow.getLastCellNum(), MAX_COLUMNS);
            for (int column = 0; column < columnCount; column++) {
                String header = valueOf(headerRow.getCell(column), formatter, evaluator);
                String key = StringUtils.hasText(header) && used.add(header)
                        ? header : "column_" + (column + 1);
                used.add(key);
                headers.add(header);
                columns.add(key);
            }

            List<Map<String, String>> rows = new ArrayList<>();
            int lastRow = Math.min(sheet.getLastRowNum(), headerRowIndex + MAX_ROWS);
            for (int index = headerRowIndex + 1; index <= lastRow; index++) {
                Row row = sheet.getRow(index);
                if (row == null) {
                    continue;
                }
                Map<String, String> values = new HashMap<>();
                boolean hasValue = false;
                for (int column = 0; column < columns.size(); column++) {
                    String value = valueOf(row.getCell(column), formatter, evaluator);
                    if (!value.isBlank()) {
                        values.put(columns.get(column), value);
                        hasValue = true;
                    }
                }
                if (hasValue) {
                    rows.add(values);
                }
            }
            return new ParsedSheet(sheet.getSheetName(), columns, headers, rows);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to read workbook: " + e.getMessage());
        }
    }

    private static Sheet selectSheet(Workbook workbook, String sheetName) {
        if (StringUtils.hasText(sheetName)) {
            Sheet named = workbook.getSheet(sheetName.trim());
            if (named == null) {
                throw new IllegalArgumentException("sheet not found: " + sheetName);
            }
            return named;
        }
        return workbook.getSheetAt(0);
    }

    private static int findHeaderRow(Sheet sheet, DataFormatter formatter) {
        int limit = Math.min(sheet.getLastRowNum(), 10);
        for (int index = 0; index <= limit; index++) {
            Row row = sheet.getRow(index);
            if (row == null) {
                continue;
            }
            for (int column = 0; column < Math.min(row.getLastCellNum(), MAX_COLUMNS); column++) {
                Cell cell = row.getCell(column);
                if (cell != null && !valueOf(cell, formatter, null).isBlank()) {
                    return index;
                }
            }
        }
        return 0;
    }

    private void insertFieldMappings(Long tenantId, Long versionId, ParsedSheet parsed,
                                     String packCode) {
        List<FieldMapping> batch = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int index = 0; index < parsed.columns().size(); index++) {
            String physical = parsed.columns().get(index);
            String header = parsed.headers().get(index);
            String label = SemanticFields.label(
                    StringUtils.hasText(header) ? header : physical);
            String semantic = semanticFieldResolver.resolve(
                    packCode, parsed.sheetName(), label);
            if (semantic == null || !seen.add(semantic)) {
                semantic = SemanticFields.unmapped(index + 1, seen);
            }
            FieldMapping mapping = new FieldMapping();
            mapping.setTenantId(tenantId);
            mapping.setDatasetVersionId(versionId);
            mapping.setEntity(ENTITY_UPLOAD);
            mapping.setSemanticField(semantic);
            mapping.setPhysicalColumn(physical);
            mapping.setLabel(label);
            mapping.setDataType(DATA_TYPE_TEXT);
            batch.add(mapping);
        }
        for (String code : derivedFieldService.codes(packCode, parsed.sheetName())) {
            if (!seen.add(code)) {
                continue;
            }
            FieldMapping mapping = new FieldMapping();
            mapping.setTenantId(tenantId);
            mapping.setDatasetVersionId(versionId);
            mapping.setEntity(ENTITY_UPLOAD);
            mapping.setSemanticField(code);
            mapping.setPhysicalColumn(code);
            mapping.setLabel(code);
            mapping.setDataType(DATA_TYPE_TEXT);
            batch.add(mapping);
        }
        if (!batch.isEmpty()) {
            fieldMappingMapper.insertBatch(batch);
        }
    }

    private void insertRows(Long tenantId, Long versionId, ParsedSheet parsed,
                            String packCode) {
        List<DatasetRow> batch = new ArrayList<>();
        int rowNo = 1;
        for (Map<String, String> row : parsed.rows()) {
            try {
                derivedFieldService.enrich(packCode, parsed.sheetName(), row);
                DatasetRow entity = new DatasetRow();
                entity.setTenantId(tenantId);
                entity.setDatasetVersionId(versionId);
                entity.setRowNo(rowNo++);
                entity.setData(objectMapper.writeValueAsString(row));
                batch.add(entity);
            } catch (Exception e) {
                throw new IllegalArgumentException("unable to serialize row " + rowNo);
            }
            if (batch.size() >= BATCH_SIZE) {
                flushRows(batch);
            }
        }
        flushRows(batch);
    }

    private void flushRows(List<DatasetRow> batch) {
        if (batch.isEmpty()) {
            return;
        }
        datasetRowMapper.insertBatch(batch);
        batch.clear();
    }

    private static String sha256(byte[] content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(content));
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to hash file");
        }
    }

    private static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static String valueOf(Cell cell, DataFormatter formatter, FormulaEvaluator evaluator) {
        if (cell == null) {
            return "";
        }
        String value = evaluator == null
                ? formatter.formatCellValue(cell)
                : formatter.formatCellValue(cell, evaluator);
        return value == null ? "" : value.trim();
    }

    private record ParsedSheet(String sheetName, List<String> columns, List<String> headers,
                               List<Map<String, String>> rows) {
    }
}
