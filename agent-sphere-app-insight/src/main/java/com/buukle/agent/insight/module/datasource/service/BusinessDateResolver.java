package com.buukle.agent.insight.module.datasource.service;

import com.buukle.agent.insight.module.datasource.dto.BusinessDateReview;
import com.buukle.agent.insight.module.datasource.dto.WorkbookPreviewVO.Issue;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Resolves a workbook's business month from explicit workbook evidence. */
public final class BusinessDateResolver {

    public static final String ROW_DATE = "ROW_DATE";
    public static final String INTERNAL_PERIOD = "INTERNAL_PERIOD";
    public static final String IMPORT_PERIOD = "IMPORT_PERIOD";
    public static final String MULTIPLE_MONTHS = "MULTIPLE_MONTHS";
    public static final String NONE = "NONE";

    private static final int FIRST_DATA_ROW_OFFSET = 1;
    private static final int MAX_DATE_COLUMN = 100;
    private static final String DATE_FIELD = "business_date";
    private static final String PERIOD_FIELD = "period";
    private static final Pattern PERIOD_HINT = Pattern.compile(
            "(?:统计|业务|核算|结算|数据|报表|月度|期间|成本表|制造成本|费用明细|费用表|售后服务|库存|存货|拣货|inventory|picking|manufacturing costs?|expenses?|after.sales|period)", Pattern.CASE_INSENSITIVE);
    private static final Pattern PERIOD_PATTERN = Pattern.compile(
            "(?<!\\d)(\\d{4})\\s*(?:[-/年.]\\s*)(\\d{1,2})(?:\\s*月)?(?!\\d)");
    private static final Pattern DATE_PATTERN = Pattern.compile(
            "^(\\d{4})[-/.年](\\d{1,2})[-/.月](\\d{1,2})日?$|^(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})$");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("uuuu-M-d", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);

    private BusinessDateResolver() {
    }

    /**
     * Resolves dates for one worksheet. The row and column arguments are one-based, as in Excel.
     * A selected date column is authoritative; a workbook period is only a fallback when no
     * selected date column exists.
     */
    public static Resolution resolve(Sheet sheet, int headerRow, List<String> headers,
                                     Integer dateColumn, boolean dateColumnSelected,
                                     String importPeriod) {
        if (sheet == null || headerRow < 1) {
            throw new IllegalArgumentException("worksheet and header row are required");
        }
        DataFormatter formatter = new DataFormatter(Locale.ROOT);
        FormulaEvaluator evaluator = sheet.getWorkbook().getCreationHelper().createFormulaEvaluator();
        List<Issue> issues = new ArrayList<>();
        String internalPeriod = internalPeriod(sheet, headerRow, formatter, issues);
        String normalizedImportPeriod = normalizePeriod(importPeriod);
        String source = NONE;
        Integer effectiveColumn = dateColumn;
        Map<Integer, String> rowPeriods = new LinkedHashMap<>();
        Map<Integer, LocalDate> rowDates = new LinkedHashMap<>();

        if (dateColumnSelected && dateColumn != null) {
            source = ROW_DATE;
            if (dateColumn < 1 || dateColumn > Math.min(headers.size(), MAX_DATE_COLUMN)) {
                issues.add(new Issue("INVALID_DATE_COLUMN", DATE_FIELD, null));
            } else {
                scanRowDates(sheet, headerRow, dateColumn, formatter, evaluator, internalPeriod,
                        rowPeriods, rowDates, issues);
            }
        } else if (internalPeriod != null) {
            source = INTERNAL_PERIOD;
        } else if (normalizedImportPeriod != null) {
            source = IMPORT_PERIOD;
        }

        if (source != ROW_DATE) {
            String fixedPeriod = source == INTERNAL_PERIOD ? internalPeriod : normalizedImportPeriod;
            if (fixedPeriod != null) {
                fillFixedPeriod(sheet, headerRow, fixedPeriod, formatter, evaluator, rowPeriods);
            }
        }
        Set<String> periods = new LinkedHashSet<>(rowPeriods.values());
        if (internalPeriod != null && rowPeriods.isEmpty()) {
            periods.add(internalPeriod);
        }
        if (rowPeriods.isEmpty() && internalPeriod == null && normalizedImportPeriod != null) {
            periods.add(normalizedImportPeriod);
        }
        if (internalPeriod != null && rowPeriods.isEmpty()) {
            effectiveColumn = null;
        }
        if (source == NONE) {
            issues.add(new Issue("MISSING_PERIOD", PERIOD_FIELD, null));
        }
        if (periods.size() > 1) {
            issues.add(new Issue(MULTIPLE_MONTHS, DATE_FIELD, null));
        }
        if (internalPeriod != null && dateColumnSelected && rowPeriods.isEmpty()) {
            issues.add(new Issue("INVALID_DATE", DATE_FIELD, null));
        }

        List<BusinessDateReview.PeriodSummary> summaries = periods.stream()
                .sorted(Comparator.naturalOrder())
                .map(period -> new BusinessDateReview.PeriodSummary(
                        period, countRows(rowPeriods, period), rowsFor(rowPeriods, period)))
                .toList();
        String period = periods.size() == 1 ? periods.iterator().next() : null;
        List<String> candidatePeriods = new ArrayList<>(periods);
        return new Resolution(source, effectiveColumn, period, candidatePeriods, summaries, issues,
                rowPeriods, rowDates);
    }

    /** Reads the selected date column row by row; a selected column is authoritative. */
    private static void scanRowDates(Sheet sheet, int headerRow, int dateColumn,
                                     DataFormatter formatter, FormulaEvaluator evaluator,
                                     String internalPeriod, Map<Integer, String> rowPeriods,
                                     Map<Integer, LocalDate> rowDates, List<Issue> issues) {
        for (int index = headerRow; index <= sheet.getLastRowNum(); index++) {
            Row row = sheet.getRow(index);
            if (row == null || ignorable(row, formatter, evaluator)) {
                continue;
            }
            int rowNumber = index + FIRST_DATA_ROW_OFFSET;
            Cell cell = row.getCell(dateColumn - FIRST_DATA_ROW_OFFSET);
            try {
                LocalDate date = parseDate(cell, formatter, evaluator);
                String period = YearMonth.from(date).toString();
                rowPeriods.put(rowNumber, period);
                rowDates.put(rowNumber, date);
                if (internalPeriod != null && !internalPeriod.equals(period)) {
                    issues.add(new Issue("PERIOD_CONFLICT", DATE_FIELD, rowNumber));
                }
            } catch (DateTimeException | IllegalArgumentException exception) {
                issues.add(new Issue("INVALID_DATE", DATE_FIELD, rowNumber));
            }
        }
    }

    /** Without a selected date column every data row inherits the fixed workbook/import period. */
    private static void fillFixedPeriod(Sheet sheet, int headerRow, String fixedPeriod,
                                        DataFormatter formatter, FormulaEvaluator evaluator,
                                        Map<Integer, String> rowPeriods) {
        for (int index = headerRow; index <= sheet.getLastRowNum(); index++) {
            Row row = sheet.getRow(index);
            if (row == null || ignorable(row, formatter, evaluator)) {
                continue;
            }
            rowPeriods.put(index + FIRST_DATA_ROW_OFFSET, fixedPeriod);
        }
    }

    private static String internalPeriod(Sheet sheet, int headerRow, DataFormatter formatter,
                                         List<Issue> issues) {
        Set<String> candidates = new LinkedHashSet<>();
        for (int index = 0; index < headerRow - FIRST_DATA_ROW_OFFSET; index++) {
            Row row = sheet.getRow(index);
            if (row == null) {
                continue;
            }
            for (Cell cell : row) {
                String value = valueOf(cell, formatter, null);
                if (!value.isBlank() && (PERIOD_HINT.matcher(value).find() || isMonthOnly(value))) {
                    Matcher matcher = PERIOD_PATTERN.matcher(value);
                    while (matcher.find()) {
                        String normalized = normalizePeriod(matcher.group(1) + "-" + matcher.group(2));
                        if (normalized != null) {
                            candidates.add(normalized);
                        }
                    }
                }
            }
        }
        if (candidates.size() > 1) {
            issues.add(new Issue("PERIOD_CONFLICT", PERIOD_FIELD, null));
        }
        return candidates.stream().findFirst().orElse(null);
    }

    private static boolean isMonthOnly(String value) {
        String compact = value.trim();
        return compact.matches("\\d{4}[-/.]\\d{1,2}")
                || compact.matches("\\d{4}年\\d{1,2}月?");
    }

    private static int countRows(Map<Integer, String> rowPeriods, String period) {
        int count = 0;
        for (String value : rowPeriods.values()) {
            if (period.equals(value)) {
                count++;
            }
        }
        return count;
    }

    private static List<Integer> rowsFor(Map<Integer, String> rowPeriods, String period) {
        return rowPeriods.entrySet().stream()
                .filter(entry -> period.equals(entry.getValue()))
                .map(Map.Entry::getKey)
                .toList();
    }

    private static LocalDate parseDate(Cell cell, DataFormatter formatter, FormulaEvaluator evaluator) {
        if (cell == null) {
            throw new DateTimeException("date is blank");
        }
        CellType type = cell.getCellType() == CellType.FORMULA
                ? cell.getCachedFormulaResultType() : cell.getCellType();
        if (type == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            return cell.getLocalDateTimeCellValue().toLocalDate();
        }
        String text = valueOf(cell, formatter, evaluator).replace('／', '/').replace('．', '.').trim();
        if (text.isBlank()) {
            throw new DateTimeException("date is blank");
        }
        Matcher matcher = DATE_PATTERN.matcher(text);
        if (matcher.matches()) {
            String year = matcher.group(1) == null ? matcher.group(4) : matcher.group(1);
            String month = matcher.group(2) == null ? matcher.group(5) : matcher.group(2);
            String day = matcher.group(3) == null ? matcher.group(6) : matcher.group(3);
            return LocalDate.parse(year + "-" + month + "-" + day, DAY);
        }
        String monthText = text.replace('年', '-').replace("月份", "").replace("月", "");
        try {
            return YearMonth.parse(monthText).atDay(1);
        } catch (DateTimeException ignored) {
            return LocalDate.parse(text.replace('/', '-'), DAY);
        }
    }

    private static boolean ignorable(Row row, DataFormatter formatter, FormulaEvaluator evaluator) {
        boolean hasValue = false;
        for (Cell cell : row) {
            String value = valueOf(cell, formatter, evaluator);
            if (value.isBlank()) {
                continue;
            }
            hasValue = true;
            if (WorkbookNotes.matches(value)) {
                return true;
            }
        }
        return !hasValue;
    }

    private static String valueOf(Cell cell, DataFormatter formatter, FormulaEvaluator evaluator) {
        if (cell == null) {
            return "";
        }
        String value = evaluator == null
                ? formatter.formatCellValue(cell) : formatter.formatCellValue(cell, evaluator);
        return value == null ? "" : value.trim();
    }

    private static String normalizePeriod(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return YearMonth.parse(value.trim()).toString();
        } catch (DateTimeException exception) {
            return null;
        }
    }

    public record Resolution(String source, Integer column, String period,
                             List<String> candidatePeriods,
                             List<BusinessDateReview.PeriodSummary> periods,
                             List<Issue> issues,
                             Map<Integer, String> rowPeriods,
                             Map<Integer, LocalDate> rowDates) {
        public Resolution {
            candidatePeriods = candidatePeriods == null ? List.of() : List.copyOf(candidatePeriods);
            periods = periods == null ? List.of() : List.copyOf(periods);
            issues = issues == null ? List.of() : List.copyOf(issues);
            rowPeriods = rowPeriods == null ? Collections.emptyMap() : Map.copyOf(rowPeriods);
            rowDates = rowDates == null ? Collections.emptyMap() : Map.copyOf(rowDates);
        }

        public BusinessDateReview review() {
            return new BusinessDateReview(source, column, period, candidatePeriods, periods, issues);
        }
    }
}
