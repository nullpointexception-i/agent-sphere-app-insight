package com.buukle.agent.insight.module.datasource.service;

import com.buukle.agent.insight.module.dataset.dto.FieldMappingVO;
import com.buukle.agent.insight.module.dataset.dto.FulfillmentFields;
import com.buukle.agent.insight.module.dataset.service.DatasetImportService;
import com.buukle.agent.insight.module.datasource.dto.SalesMapping;
import com.buukle.agent.insight.module.datasource.dto.WorkbookPreviewVO.SalesSummary;
import com.buukle.agent.insight.module.datasource.dto.ImportResultVO;
import com.buukle.agent.insight.module.datasource.entity.Datasource;
import com.buukle.agent.insight.module.datasource.mapper.DatasourceMapper;
import lombok.RequiredArgsConstructor;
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
@RequiredArgsConstructor
public class ExcelImportService {

    private static final long MAX_FILE_BYTES = 20L * 1024 * 1024;
    private static final int MAX_ROWS = 20_000;
    private static final int MAX_COLUMNS = 100;
    private static final Pattern PERIOD = Pattern.compile("^\\d{4}-\\d{2}$");

    private static final String SOURCE_EXCEL = "EXCEL";
    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String DATA_TYPE_NUMBER = "NUMBER";
    private static final String DATA_TYPE_DATE = "DATE";
    private static final String DATA_TYPE_TEXT = "TEXT";
    private static final String ENTITY_UPLOAD = "upload";

    private final DatasourceMapper datasourceMapper;
    private final DatasetImportService datasetImportService;
    private final ExcelPreviewService previewService;
    private final SemanticFieldResolver semanticFieldResolver;
    private final DerivedFieldService derivedFieldService;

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

        ParsedSheet parsed = parse(content, sheetName, effectivePeriod);
        if (parsed.rows().isEmpty()) {
            throw new IllegalArgumentException("sheet has no data rows");
        }

        var fields = fieldMappings(parsed, packCode);
        parsed.rows().forEach(row -> derivedFieldService.enrich(packCode, parsed.sheetName(), row));
        var sheet = new DatasetImportService.Sheet(name, ENTITY_UPLOAD,
                parsed.period() == null ? null : YearMonth.parse(parsed.period()).atDay(1), sha256(content),
                fields, parsed.rows(), parsed.sourceRows());
        return persist(sheet, parsed.columns(), tenantId, userId, username);
    }

    public record SalesImport(ImportResultVO version, SalesSummary summary) {
    }

    public record MonthlySalesImport(ImportResultVO version, SalesSummary summary) {
    }

    @Transactional
    public SalesImport importSales(byte[] content, String fileName, SalesMapping mapping, Long tenantId,
                                   Long userId, String username) {
        return importSales(content, fileName, mapping, null, tenantId, userId, username);
    }

    @Transactional
    public SalesImport importSales(byte[] content, String fileName, SalesMapping mapping, String importPeriod,
                                   Long tenantId, Long userId, String username) {
        List<MonthlySalesImport> imports = importSalesByMonth(content, fileName, mapping, importPeriod,
                tenantId, userId, username);
        if (imports.size() != 1) {
            throw new IllegalArgumentException("sales workbook contains multiple business months; use batch import");
        }
        MonthlySalesImport imported = imports.getFirst();
        return new SalesImport(imported.version(), imported.summary());
    }

    public List<MonthlySalesImport> importSalesByMonth(byte[] content, String fileName, SalesMapping mapping,
                                                        Long tenantId, Long userId, String username) {
        return importSalesByMonth(content, fileName, mapping, null, tenantId, userId, username);
    }

    @Transactional
    public List<MonthlySalesImport> importSalesByMonth(byte[] content, String fileName, SalesMapping mapping,
                                                        String importPeriod, Long tenantId, Long userId,
                                                        String username) {
        if (mapping != null && !SalesMapping.SALES.equals(mapping.tableType())) {
            throw new IllegalArgumentException("expected sales mapping");
        }
        var inspection = inspectConfirmed(content, fileName, mapping, importPeriod, tenantId);
        var review = inspection.preview().sales();
        var fields = confirmedFields(mapping, inspection);
        List<SalesSummary> summaries = review.monthlySummaries();
        if (summaries.isEmpty() && review.summary() != null) {
            summaries = List.of(review.summary());
        }
        String hash = sha256(content);
        List<MonthlySalesImport> imports = new ArrayList<>();
        for (SalesSummary summary : summaries) {
            List<Map<String, String>> rows = inspection.rowsByPeriod().get(summary.period());
            if (rows == null || rows.isEmpty() || rows.size() != summary.sourceRows().size()) {
                throw new IllegalArgumentException("sales month rows are incomplete: " + summary.period());
            }
            var sheet = new DatasetImportService.Sheet(stripExtension(fileName), mapping.tableType(),
                    YearMonth.parse(summary.period()).atDay(1), hash, fields, rows, summary.sourceRows());
            imports.add(new MonthlySalesImport(persist(sheet, List.copyOf(mapping.columns().keySet()),
                    tenantId, userId, username), summary));
        }
        if (imports.isEmpty()) {
            throw new IllegalArgumentException("sales workbook has no valid business month");
        }
        return List.copyOf(imports);
    }

    public record MonthlyFinanceImport(String period, ImportResultVO version) {}

    @Transactional
    public List<MonthlyFinanceImport> importFinanceByMonth(byte[] content, String fileName, SalesMapping mapping,
                                                          String importPeriod, Long tenantId, Long userId, String username) {
        if (mapping == null || !SalesMapping.finance(mapping.tableType())) {
            throw new IllegalArgumentException("expected a reviewed finance table");
        }
        var inspection = inspectConfirmed(content, fileName, mapping, importPeriod, tenantId);
        var fields = confirmedFields(mapping, inspection);
        var hash = sha256(content);
        var imports = new ArrayList<MonthlyFinanceImport>();
        for (var month : inspection.preview().financeSummaries()) {
            var sheet = new DatasetImportService.Sheet(stripExtension(fileName), mapping.tableType(),
                    YearMonth.parse(month.period()).atDay(1), hash, fields,
                    inspection.rowsByPeriod().get(month.period()), month.sourceRows());
            imports.add(new MonthlyFinanceImport(month.period(), persist(sheet, List.copyOf(mapping.columns().keySet()),
                    tenantId, userId, username)));
        }
        if (imports.isEmpty()) throw new IllegalArgumentException("finance workbook has no valid business month");
        return imports;
    }

    public record MonthlyFulfillmentImport(ImportResultVO version, String period) {}

    @Transactional
    public List<MonthlyFulfillmentImport> importFulfillment(byte[] content, String fileName, SalesMapping mapping,
                                                            String importPeriod, Long tenantId, Long userId,
                                                            String username) {
        if (mapping == null || !mapping.fulfillment()) throw new IllegalArgumentException("expected fulfillment mapping");
        var inspection = inspectConfirmed(content, fileName, mapping, importPeriod, tenantId);
        var fields = confirmedFields(mapping, inspection);
        var hash = sha256(content);
        var months = new ArrayList<MonthlyFulfillmentImport>();
        for (var summary : inspection.preview().fulfillmentSummaries()) {
            var sheet = new DatasetImportService.Sheet(stripExtension(fileName), mapping.tableType(),
                    YearMonth.parse(summary.period()).atDay(1), hash, fields,
                    inspection.rowsByPeriod().get(summary.period()), summary.sourceRows());
            var version = persist(sheet, List.copyOf(mapping.columns().keySet()), tenantId, userId, username);
            months.add(new MonthlyFulfillmentImport(version, summary.period()));
        }
        if (months.isEmpty()) throw new IllegalArgumentException("no valid fulfillment month");
        return months;
    }

    public List<MonthlyFinanceImport> importBudgetByMonth(byte[] content, String fileName, SalesMapping mapping,
                                                          String importPeriod, Long tenantId, Long userId,
                                                          String username) {
        if (mapping == null || !mapping.budget()) {
            throw new IllegalArgumentException("expected a reviewed budget table");
        }
        var inspection = inspectConfirmed(content, fileName, mapping, importPeriod, tenantId);
        var fields = confirmedFields(mapping, inspection);
        var hash = sha256(content);
        var imports = new ArrayList<MonthlyFinanceImport>();
        for (var month : inspection.preview().financeSummaries()) {
            var sheet = new DatasetImportService.Sheet(stripExtension(fileName), mapping.tableType(),
                    YearMonth.parse(month.period()).atDay(1), hash, fields,
                    inspection.rowsByPeriod().get(month.period()), month.sourceRows());
            imports.add(new MonthlyFinanceImport(month.period(), persist(sheet, List.copyOf(mapping.columns().keySet()),
                    tenantId, userId, username)));
        }
        if (imports.isEmpty()) throw new IllegalArgumentException("budget workbook has no valid business month");
        return imports;
    }

    @Transactional
    public ImportResultVO importCost(byte[] content, String fileName, SalesMapping mapping, String importPeriod,
                                     Long tenantId, Long userId, String username) {
        if (mapping == null || !mapping.cost()) throw new IllegalArgumentException("expected cost mapping");
        var inspection = inspectConfirmed(content, fileName, mapping, importPeriod, tenantId);
        var cost = inspection.preview().costSummary();
        var sheet = new DatasetImportService.Sheet(stripExtension(fileName), mapping.tableType(),
                YearMonth.parse(cost.period()).atDay(1), sha256(content), confirmedFields(mapping, inspection),
                inspection.rows(), cost.sourceRows());
        return persist(sheet, List.copyOf(mapping.columns().keySet()), tenantId, userId, username);
    }

    private ExcelPreviewService.Inspection inspectConfirmed(byte[] content, String fileName, SalesMapping mapping,
                                                            String importPeriod, Long tenantId) {
        validateContent(content, fileName, tenantId);
        if (mapping == null || mapping.columns() == null || mapping.headerRow() == null || mapping.layout() == null) {
            throw new IllegalArgumentException("confirmed workbook mapping is required");
        }
        ExcelPreviewService.Inspection inspection;
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(content))) {
            inspection = previewService.inspect(workbook, fileName, mapping, tenantId, importPeriod);
        } catch (java.io.IOException ex) {
            throw new IllegalArgumentException("unable to read workbook", ex);
        }
        var review = inspection.preview().sales();
        if (!review.issues().isEmpty()) {
            var issue = review.issues().getFirst();
            throw new IllegalArgumentException("invalid workbook mapping: " + issue.code()
                    + (issue.field() == null ? "" : " " + issue.field())
                    + (issue.row() == null ? "" : " row " + issue.row())
                    + (issue.reason() == null ? "" : " " + issue.reason()));
        }
        return inspection;
    }

    private static List<FieldMappingVO> confirmedFields(SalesMapping mapping, ExcelPreviewService.Inspection inspection) {
        return mapping.columns().entrySet().stream().map(entry -> {
            String key = entry.getKey();
            String label = SemanticFields.label(inspection.headers().get(entry.getValue() - 1));
            boolean money = FulfillmentFields.BALANCES.contains(key) || FinanceWorkbook.MONEY.contains(key)
                    || BudgetWorkbook.MONEY.contains(key)
                    || (mapping.cost() ? CostWorkbook.MONEY : SalesWorkbook.MONEY).contains(key);
            boolean count = FulfillmentFields.COUNTS.contains(key);
            String type = money || count ? DATA_TYPE_NUMBER : SalesWorkbook.DATE.equals(key) ? DATA_TYPE_DATE : DATA_TYPE_TEXT;
            String unit = money ? SalesWorkbook.CNY : count ? FulfillmentFields.LINE_UNIT : null;
            return new FieldMappingVO(key, key, label, type, unit, SalesWorkbook.USER.equals(key));
        }).toList();
    }

    private ImportResultVO persist(DatasetImportService.Sheet sheet, List<String> columns,
                                   Long tenantId, Long userId, String username) {
        Datasource datasource = new Datasource();
        datasource.setTenantId(tenantId);
        datasource.setName(sheet.name());
        datasource.setSourceType(SOURCE_EXCEL);
        datasource.setConfig("{}");
        datasource.setStatus(STATUS_ACTIVE);
        datasource.setCreatedBy(userId);
        datasource.setCreatedByName(username);
        datasourceMapper.insert(datasource);
        var version = datasetImportService.save(tenantId, userId, username, datasource.getId(), sheet);
        return new ImportResultVO(version.datasetId(), version.id(), version.version(), sheet.rows().size(), columns);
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

    private ParsedSheet parse(byte[] content, String sheetName, String importPeriod) {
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
            List<Integer> sourceRows = new ArrayList<>();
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
                    sourceRows.add(index + 1);
                }
            }
            List<Integer> dateColumns = dateColumns(headers);
            if (dateColumns.size() > 1) {
                throw new IllegalArgumentException("business date column requires confirmation");
            }
            Integer dateColumn = dateColumns.isEmpty() ? null : dateColumns.getFirst();
            var dateReview = BusinessDateResolver.resolve(sheet, headerRowIndex + 1, headers,
                    dateColumn, dateColumn != null, importPeriod);
            if (!dateReview.issues().isEmpty()) {
                throw new IllegalArgumentException(formatDateIssues(dateReview.issues()));
            }
            return new ParsedSheet(sheet.getSheetName(), columns, headers, rows, dateReview.period(), sourceRows);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to read workbook: " + e.getMessage());
        }
    }

    private static List<Integer> dateColumns(List<String> headers) {
        List<Integer> columns = new ArrayList<>();
        for (int index = 0; index < headers.size(); index++) {
            String header = headers.get(index) == null ? "" : headers.get(index)
                    .toLowerCase(Locale.ROOT).replace(" ", "");
            if (header.contains("日期") || header.contains("期间") || header.contains("统计年月")
                    || header.equals("date") || header.equals("period") || header.equals("年月")) {
                columns.add(index + 1);
            }
        }
        return columns;
    }

    private static String formatDateIssues(List<com.buukle.agent.insight.module.datasource.dto.WorkbookPreviewVO.Issue> issues) {
        return issues.stream().map(issue -> issue.code()
                        + (issue.row() == null ? "" : " row " + issue.row()))
                .collect(java.util.stream.Collectors.joining(", "));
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

    private List<FieldMappingVO> fieldMappings(ParsedSheet parsed, String packCode) {
        List<FieldMappingVO> batch = new ArrayList<>();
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
            batch.add(new FieldMappingVO(semantic, physical, label, DATA_TYPE_TEXT, null, false));
        }
        for (String code : derivedFieldService.codes(packCode, parsed.sheetName())) {
            if (!seen.add(code)) {
                continue;
            }
            batch.add(new FieldMappingVO(code, code, code, DATA_TYPE_TEXT, null, false));
        }
        return batch;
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
                               List<Map<String, String>> rows, String period,
                               List<Integer> sourceRows) {
    }
}
