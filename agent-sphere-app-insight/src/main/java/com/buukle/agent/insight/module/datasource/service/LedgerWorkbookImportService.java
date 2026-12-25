package com.buukle.agent.insight.module.datasource.service;

import com.buukle.agent.insight.module.dataset.dto.FieldMappingVO;
import com.buukle.agent.insight.module.dataset.service.DatasetImportService;
import com.buukle.agent.insight.module.datasource.dto.LedgerImportResultVO;
import com.buukle.agent.insight.module.datasource.dto.LedgerImportResultVO.LandedTable;
import com.buukle.agent.insight.pack.PackManifest;
import com.buukle.agent.insight.pack.PackRegistry;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Imports a multi-sheet operations ledger workbook into the generic mart.
 *
 * <p>Each bound sheet is split by business month and landed as one dataset version per
 * (object type, month). The whole file is rejected when any sheet fails validation, so a
 * partial ledger never reaches the mart. Month attribution prefers an explicit period
 * column, then a declared business-date column; archives without either land once.</p>
 */
@Service
public class LedgerWorkbookImportService {

    /** Pack whose dataset bindings describe the ledger workbook layout. */
    public static final String LEDGER_PACK = "operations-ledger";

    private static final long MAX_FILE_BYTES = 20L * 1024 * 1024;
    private static final int MAX_ROWS = 20_000;
    private static final int MAX_COLUMNS = 100;
    private static final Pattern PERIOD = Pattern.compile("^\\d{4}-\\d{2}$");
    private static final String DATA_TYPE_TEXT = "TEXT";
    private static final String NO_PERIOD = "";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("uuuu-M-d", Locale.ROOT);

    private final PackRegistry packRegistry;
    private final DatasetImportService datasetImportService;

    public LedgerWorkbookImportService(PackRegistry packRegistry,
                                       DatasetImportService datasetImportService) {
        this.packRegistry = packRegistry;
        this.datasetImportService = datasetImportService;
    }

    @Transactional
    public LedgerImportResultVO importWorkbook(MultipartFile file, Long tenantId,
                                               Long userId, String username) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("file is required");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new IllegalArgumentException("workbook must be 20 MB or smaller");
        }
        String fileName = file.getOriginalFilename();
        if (fileName == null || !fileName.toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
            throw new IllegalArgumentException("only .xlsx ledger workbooks are supported");
        }
        try {
            return importBytes(file.getBytes(), fileName, tenantId, userId, username);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to read ledger workbook: " + e.getMessage());
        }
    }

    @Transactional
    public LedgerImportResultVO importBytes(byte[] content, String fileName, Long tenantId,
                                            Long userId, String username) {
        PackManifest manifest = packRegistry.require(LEDGER_PACK);
        String hash = sha256(content);
        List<ParsedTable> parsed = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(content))) {
            DataFormatter formatter = new DataFormatter(Locale.ROOT);
            for (PackManifest.DatasetBinding binding : manifest.datasets()) {
                Sheet sheet = workbook.getSheet(binding.sheetName());
                if (sheet == null) {
                    continue;
                }
                parsed.add(parseSheet(sheet, binding, formatter, errors));
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to read ledger workbook: " + e.getMessage());
        }
        if (parsed.isEmpty()) {
            throw new IllegalArgumentException("workbook contains no recognized ledger sheet");
        }
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException("ledger workbook rejected: "
                    + String.join("; ", errors.subList(0, Math.min(errors.size(), 20))));
        }
        List<LandedTable> landed = new ArrayList<>();
        long rowsImported = 0;
        for (ParsedTable table : parsed) {
            for (Map.Entry<String, MonthRows> entry : table.months().entrySet()) {
                MonthRows group = entry.getValue();
                if (group.rows().isEmpty()) {
                    continue;
                }
                String period = NO_PERIOD.equals(entry.getKey()) ? null : entry.getKey();
                LocalDate asOf = period == null ? null : YearMonth.parse(period).atDay(1);
                List<FieldMappingVO> fields = table.headers().stream()
                        .map(header -> new FieldMappingVO(header, header, header, DATA_TYPE_TEXT, null, false))
                        .toList();
                var sheet = new DatasetImportService.Sheet(table.sheetName(), table.objectType(),
                        asOf, hash, fields, group.rows(), group.sourceRows());
                var version = datasetImportService.save(tenantId, userId, username, null, sheet);
                landed.add(new LandedTable(table.objectType(), table.sheetName(), period,
                        version.datasetId(), version.id(), version.version(), group.rows().size(),
                        table.nature()));
                rowsImported += group.rows().size();
            }
        }
        return new LedgerImportResultVO(fileName, parsed.size(), landed.size(), rowsImported, landed);
    }

    private ParsedTable parseSheet(Sheet sheet, PackManifest.DatasetBinding binding,
                                   DataFormatter formatter, List<String> errors) {
        String sheetName = binding.sheetName();
        Row headerRow = sheet.getRow(0);
        List<String> headers = readHeaders(headerRow, formatter);
        if (headers.isEmpty()) {
            errors.add(sheetName + ": empty header row");
            return new ParsedTable(binding.objectType(), sheetName, headers, new TreeMap<>(),
                    binding.natureOrDefault().name());
        }
        int periodIndex = indexOf(headers, binding.periodField());
        int dateIndex = indexOf(headers, binding.dateField());
        if (StringUtils.hasText(binding.periodField()) && periodIndex < 0) {
            errors.add(sheetName + ": missing period column " + binding.periodField());
        }
        if (StringUtils.hasText(binding.dateField()) && dateIndex < 0) {
            errors.add(sheetName + ": missing date column " + binding.dateField());
        }
        Map<String, MonthRows> months = new TreeMap<>();
        int last = Math.min(sheet.getLastRowNum(), MAX_ROWS);
        for (int rowIndex = 1; rowIndex <= last; rowIndex++) {
            Row row = sheet.getRow(rowIndex);
            if (row == null) {
                continue;
            }
            Map<String, String> values = new LinkedHashMap<>();
            boolean any = false;
            for (int column = 0; column < headers.size(); column++) {
                String value = cellValue(row.getCell(column), formatter);
                values.put(headers.get(column), value);
                if (StringUtils.hasText(value)) {
                    any = true;
                }
            }
            if (!any) {
                continue;
            }
            String month = resolveMonth(row, periodIndex, dateIndex, formatter, sheetName,
                    rowIndex + 1, errors);
            MonthRows group = months.computeIfAbsent(month == null ? NO_PERIOD : month,
                    key -> new MonthRows(new ArrayList<>(), new ArrayList<>()));
            group.rows().add(values);
            group.sourceRows().add(rowIndex + 1);
        }
        return new ParsedTable(binding.objectType(), sheetName, headers, months,
                binding.natureOrDefault().name());
    }

    private String resolveMonth(Row row, int periodIndex, int dateIndex, DataFormatter formatter,
                                String sheetName, int rowNumber, List<String> errors) {
        if (periodIndex >= 0) {
            String raw = cellValue(row.getCell(periodIndex), formatter).trim();
            String normalized = normalizePeriod(raw);
            if (normalized == null) {
                errors.add(sheetName + " row " + rowNumber + ": invalid period '" + raw + "'");
                return NO_PERIOD;
            }
            return normalized;
        }
        if (dateIndex >= 0) {
            Cell cell = row.getCell(dateIndex);
            YearMonth month = monthOfDate(cell, formatter);
            if (month == null) {
                errors.add(sheetName + " row " + rowNumber + ": invalid business date");
                return NO_PERIOD;
            }
            return month.toString();
        }
        return null;
    }

    private static YearMonth monthOfDate(Cell cell, DataFormatter formatter) {
        if (cell == null) {
            return null;
        }
        if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            LocalDate date = cell.getLocalDateTimeCellValue().toLocalDate();
            return YearMonth.from(date);
        }
        String raw = formatter.formatCellValue(cell).trim();
        if (raw.isEmpty()) {
            return null;
        }
        String period = normalizePeriod(raw);
        if (period != null) {
            return YearMonth.parse(period);
        }
        try {
            String[] parts = raw.split("[-/.年]");
            if (parts.length >= 2) {
                int year = Integer.parseInt(parts[0].trim());
                int month = Integer.parseInt(parts[1].replace("月", "").trim());
                return YearMonth.of(year, month);
            }
        } catch (RuntimeException ignored) {
            return null;
        }
        return null;
    }

    private static String normalizePeriod(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (PERIOD.matcher(trimmed).matches()) {
            try {
                return YearMonth.parse(trimmed).toString();
            } catch (RuntimeException e) {
                return null;
            }
        }
        String[] parts = trimmed.split("[-/年]");
        if (parts.length >= 2) {
            try {
                int year = Integer.parseInt(parts[0].trim());
                int month = Integer.parseInt(parts[1].replace("月", "").trim());
                return YearMonth.of(year, month).toString();
            } catch (RuntimeException ignored) {
                return null;
            }
        }
        return null;
    }

    private static List<String> readHeaders(Row headerRow, DataFormatter formatter) {
        List<String> headers = new ArrayList<>();
        if (headerRow == null) {
            return headers;
        }
        int limit = Math.min(headerRow.getLastCellNum(), MAX_COLUMNS);
        for (int column = 0; column < limit; column++) {
            String value = cellValue(headerRow.getCell(column), formatter);
            headers.add(value);
        }
        while (!headers.isEmpty() && headers.get(headers.size() - 1).isEmpty()) {
            headers.remove(headers.size() - 1);
        }
        return headers;
    }

    private static int indexOf(List<String> headers, String name) {
        if (!StringUtils.hasText(name)) {
            return -1;
        }
        for (int index = 0; index < headers.size(); index++) {
            if (name.equals(headers.get(index))) {
                return index;
            }
        }
        return -1;
    }

    private static String cellValue(Cell cell, DataFormatter formatter) {
        if (cell == null) {
            return "";
        }
        CellType type = cell.getCellType() == CellType.FORMULA
                ? cell.getCachedFormulaResultType() : cell.getCellType();
        if (type == CellType.NUMERIC) {
            if (DateUtil.isCellDateFormatted(cell)) {
                return cell.getLocalDateTimeCellValue().toLocalDate().toString();
            }
            return BigDecimal.valueOf(cell.getNumericCellValue()).stripTrailingZeros().toPlainString();
        }
        String value = formatter.formatCellValue(cell);
        return value == null ? "" : value.trim();
    }

    private static String sha256(byte[] content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(content));
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to hash file");
        }
    }

    private record ParsedTable(String objectType, String sheetName, List<String> headers,
                               Map<String, MonthRows> months, String nature) {
    }

    private record MonthRows(List<Map<String, String>> rows, List<Integer> sourceRows) {
    }
}
