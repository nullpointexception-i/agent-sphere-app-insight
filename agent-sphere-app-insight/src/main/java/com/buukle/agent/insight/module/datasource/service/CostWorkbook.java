package com.buukle.agent.insight.module.datasource.service;

import com.buukle.agent.insight.module.dataset.dto.CostComponents;
import com.buukle.agent.insight.module.datasource.dto.SalesMapping;
import com.buukle.agent.insight.module.datasource.dto.WorkbookPreviewVO.CostSummary;
import com.buukle.agent.insight.module.datasource.dto.WorkbookPreviewVO.Issue;
import com.buukle.agent.insight.module.datasource.dto.WorkbookPreviewVO.SalesPreview;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.buukle.agent.insight.module.dataset.dto.CostComponents.LABOR;
import static com.buukle.agent.insight.module.dataset.dto.CostComponents.MATERIAL;
import static com.buukle.agent.insight.module.dataset.dto.CostComponents.OVERHEAD;
import static com.buukle.agent.insight.module.datasource.service.SalesWorkbook.DATE;
import static com.buukle.agent.insight.module.datasource.service.SalesWorkbook.PRODUCT;

/** Uses the workbook review protocol, but never treats a sales or total column as a cost component. */
final class CostWorkbook {
    static final List<String> MONEY = CostComponents.FIELDS;
    private static final List<String> REQUIRED = List.of(PRODUCT, MATERIAL, LABOR, OVERHEAD);
    private static final int MAX_ROWS = 20_000;

    private CostWorkbook() {}

    record Result(SalesPreview review, CostSummary summary, List<Map<String, String>> rows) {}

    static String component(String header) {
        return switch (SalesWorkbook.compact(header)) {
            case "材料成本", "材料费", "直接材料", "直接材料成本", "材料", "materialcost", "materials" -> MATERIAL;
            case "人工成本", "人工费", "直接人工", "直接人工成本", "人工", "laborcost", "labourcost" -> LABOR;
            case "制造费用", "制造费", "制造间接费", "manufacturingoverhead", "overhead" -> OVERHEAD;
            default -> null;
        };
    }

    private static String field(String header) {
        String money = component(header);
        if (money != null) return money;
        return switch (SalesWorkbook.compact(header)) {
            case "产品", "产品编号", "product" -> PRODUCT;
            case "生产日期", "核算日期", "统计年月", "业务月", "年月", "period", "date" -> DATE;
            default -> SalesWorkbook.field(header);
        };
    }

    static Result read(SalesWorkbook.Candidate selected, List<String> headers, List<String> sheets,
                       SalesMapping request, boolean reused, String period,
                       DataFormatter formatter, FormulaEvaluator evaluator) {
        var issues = new ArrayList<Issue>();
        var layout = SalesWorkbook.layout(selected, headers);
        var mapping = request == null || request.columns() == null ? suggest(selected, headers, layout) : request;
        validate(mapping, headers, layout, issues);
        var dates = BusinessDateResolver.resolve(selected.sheet(), selected.row(), headers,
                mapping.columns().get(DATE), mapping.columns().containsKey(DATE), period);
        issues.addAll(dates.issues());
        var rows = new ArrayList<Map<String, String>>();
        var sourceRows = new ArrayList<Integer>();
        if (issues.isEmpty()) {
            for (Row row : selected.sheet()) {
                int number = row.getRowNum() + 1;
                if (!dates.rowPeriods().containsKey(number)) continue;
                if (rows.size() >= MAX_ROWS) {
                    issues.add(new Issue("TOO_MANY_ROWS", null, number));
                    break;
                }
                var values = readRow(mapping, row, formatter, evaluator, issues);
                if (dates.rowDates().containsKey(number)) values.put(DATE, dates.rowDates().get(number).toString());
                rows.add(values);
                sourceRows.add(number);
            }
            if (rows.isEmpty()) issues.add(new Issue("EMPTY", null, null));
        }
        var summary = issues.isEmpty() ? new CostSummary(dates.period(), rows.size(), sum(rows, MATERIAL),
                sum(rows, LABOR), sum(rows, OVERHEAD), sourceRows) : null;
        return new Result(new SalesPreview(true, reused, sheets, mapping, issues, null, dates.review()), summary, rows);
    }

    private static SalesMapping suggest(SalesWorkbook.Candidate selected, List<String> headers, String layout) {
        var columns = new LinkedHashMap<String, Integer>();
        var units = new LinkedHashMap<String, String>();
        Set<String> duplicates = new HashSet<>();
        for (int index = 0; index < headers.size(); index++) {
            var header = headers.get(index);
            String key = field(header);
            if (key == null || !REQUIRED.contains(key) && !DATE.equals(key)) continue;
            if (columns.putIfAbsent(key, index + 1) != null) duplicates.add(key);
            if (MONEY.contains(key)) {
                String unit = SalesWorkbook.unit(header + " " + selected.unitNotes());
                if (unit != null) units.put(key, unit);
            }
        }
        duplicates.forEach(columns::remove);
        return new SalesMapping(selected.sheet().getSheetName(), selected.row(), columns, units, layout, SalesMapping.COST);
    }

    private static void validate(SalesMapping mapping, List<String> headers, String layout, List<Issue> issues) {
        if (!layout.equals(mapping.layout())) issues.add(new Issue("LAYOUT_CHANGED", null, null));
        Set<Integer> used = new HashSet<>();
        for (var entry : mapping.columns().entrySet()) {
            String key = entry.getKey();
            Integer column = entry.getValue();
            if (column == null || column < 1 || column > headers.size() || headers.get(column - 1).isBlank()
                    || !REQUIRED.contains(key) && !DATE.equals(key)) {
                issues.add(new Issue("INVALID_COLUMN", key, null));
                continue;
            }
            if (!used.add(column)) issues.add(new Issue("DUPLICATE", key, null));
            String header = headers.get(column - 1);
            String known = field(header);
            if (known != null && !known.equals(key) || header.matches("(?i).*(?:合计|总计|总成本|total).*")) {
                issues.add(new Issue("INVALID_COLUMN", key, null));
            }
            if (MONEY.contains(key) && (mapping.units() == null || !SalesWorkbook.validUnit(mapping.units().get(key)))) {
                issues.add(new Issue("AMBIGUOUS_UNIT", key, null));
            }
        }
        for (String key : List.of(PRODUCT, MATERIAL, LABOR, OVERHEAD, DATE)) {
            if (mapping.columns().containsKey(key)) continue;
            long matches = headers.stream().filter(header -> key.equals(field(header))).count();
            if (!DATE.equals(key) || matches > 0) issues.add(new Issue(matches > 1 ? "DUPLICATE" : "MISSING", key, null));
        }
    }

    private static Map<String, String> readRow(SalesMapping mapping, Row row, DataFormatter formatter,
                                               FormulaEvaluator evaluator, List<Issue> issues) {
        var values = new LinkedHashMap<String, String>();
        for (String key : REQUIRED) {
            var cell = row.getCell(mapping.columns().get(key) - 1);
            String text = formatter.formatCellValue(cell, evaluator).trim();
            try {
                if (text.isEmpty()) throw new IllegalArgumentException();
                values.put(key, MONEY.contains(key) ? SalesWorkbook.amount(cell, text, mapping.units().get(key))
                        .toPlainString() : text);
            } catch (IllegalArgumentException e) {
                issues.add(new Issue("INVALID", key, row.getRowNum() + 1));
            }
        }
        return values;
    }

    private static BigDecimal sum(List<Map<String, String>> rows, String key) {
        return rows.stream().map(row -> new BigDecimal(row.get(key))).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
