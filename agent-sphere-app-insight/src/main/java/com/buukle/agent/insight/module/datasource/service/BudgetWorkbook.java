package com.buukle.agent.insight.module.datasource.service;

import com.buukle.agent.insight.module.datasource.dto.SalesMapping;
import com.buukle.agent.insight.module.datasource.dto.WorkbookPreviewVO.FinanceSummary;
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
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.Collections;

import static com.buukle.agent.insight.module.datasource.service.SalesWorkbook.DATE;

/** Reads reviewed budget target rows without treating totals as targets. */
final class BudgetWorkbook {
    static final String METRIC = "budget_metric";
    static final String TARGET = "budget_target";
    static final List<String> MONEY = List.of(TARGET);
    private static final List<String> FIELDS = List.of(METRIC, TARGET);
    private static final int MAX_ROWS = 20_000;

    private BudgetWorkbook() {
    }

    record Result(SalesPreview review, List<FinanceSummary> summaries,
                  Map<String, List<Map<String, String>>> rowsByMonth) {
    }

    static String suggestTable(List<String> headers) {
        boolean metric = headers.stream().anyMatch(label -> METRIC.equals(field(label)));
        boolean target = headers.stream().anyMatch(label -> TARGET.equals(field(label)));
        return metric && target ? SalesMapping.BUDGET : null;
    }

    static boolean header(String label) {
        String key = field(label);
        return METRIC.equals(key) || TARGET.equals(key);
    }

    static Result read(SalesWorkbook.Candidate selected, List<String> headers, List<String> sheets,
                       SalesMapping request, boolean reused, String period,
                       DataFormatter formatter, FormulaEvaluator evaluator) {
        var issues = new ArrayList<Issue>();
        String layout = SalesWorkbook.layout(selected, headers);
        var mapping = request == null || request.columns() == null
                ? suggest(selected, headers, layout) : request;
        validate(mapping, headers, layout, issues);
        var dates = BusinessDateResolver.resolve(selected.sheet(), selected.row(), headers,
                mapping.columns().get(DATE), mapping.columns().containsKey(DATE), period);
        dates.issues().stream().filter(issue -> !BusinessDateResolver.MULTIPLE_MONTHS.equals(issue.code()))
                .forEach(issues::add);
        Map<String, List<Map<String, String>>> rowsByMonth = new TreeMap<>();
        Map<String, List<Integer>> sourceRows = new TreeMap<>();
        Map<String, BigDecimal> totals = new TreeMap<>();
        int acceptedRows = 0;
        if (issues.isEmpty()) {
            for (Row row : selected.sheet()) {
                int number = row.getRowNum() + 1;
                String month = dates.rowPeriods().get(number);
                if (month == null) continue;
                var values = readRow(mapping, row, formatter, evaluator, number, issues);
                if (dates.rowDates().containsKey(number)) {
                    values.put(DATE, dates.rowDates().get(number).toString());
                }
                if (values.isEmpty()) continue;
                if (acceptedRows >= MAX_ROWS) {
                    issues.add(new Issue("TOO_MANY_ROWS", null, number));
                    break;
                }
                acceptedRows++;
                rowsByMonth.computeIfAbsent(month, ignored -> new ArrayList<>()).add(values);
                sourceRows.computeIfAbsent(month, ignored -> new ArrayList<>()).add(number);
                BigDecimal amount = new BigDecimal(values.get(TARGET));
                totals.merge(month, amount, BigDecimal::add);
            }
        }
        if (issues.isEmpty() && rowsByMonth.isEmpty()) {
            issues.add(new Issue("EMPTY", null, null));
        }
        var review = new SalesPreview(true, reused, sheets, mapping, issues, null, dates.review());
        if (!issues.isEmpty()) return new Result(review, List.of(), Collections.emptyMap());
        List<FinanceSummary> summaries = rowsByMonth.keySet().stream().map(month ->
                new FinanceSummary(month, rowsByMonth.get(month).size(), totals.get(month),
                        sourceRows.get(month))).toList();
        Map<String, List<Map<String, String>>> immutableRows = new LinkedHashMap<>();
        rowsByMonth.forEach((month, rows) -> immutableRows.put(month, List.copyOf(rows)));
        return new Result(new SalesPreview(true, reused, sheets, mapping, issues, null, dates.review()),
                summaries, Map.copyOf(immutableRows));
    }

    private static SalesMapping suggest(SalesWorkbook.Candidate selected, List<String> headers,
                                        String layout) {
        var columns = new LinkedHashMap<String, Integer>();
        var units = new LinkedHashMap<String, String>();
        var duplicates = new HashSet<String>();
        for (int index = 0; index < headers.size(); index++) {
            String key = field(headers.get(index));
            if (key == null && !DATE.equals(key)) continue;
            if (columns.putIfAbsent(key, index + 1) != null) duplicates.add(key);
            if (MONEY.contains(key)) {
                String unit = SalesWorkbook.unit(headers.get(index) + " " + selected.unitNotes());
                if (unit != null) units.put(key, unit);
            }
        }
        duplicates.forEach(columns::remove);
        return new SalesMapping(selected.sheet().getSheetName(), selected.row(), columns, units, layout,
                SalesMapping.BUDGET);
    }

    private static void validate(SalesMapping mapping, List<String> headers, String layout,
                                 List<Issue> issues) {
        if (!layout.equals(mapping.layout())) issues.add(new Issue("LAYOUT_CHANGED", null, null));
        if (!SalesMapping.BUDGET.equals(mapping.tableType())) {
            issues.add(new Issue("INVALID_TABLE", null, null));
            return;
        }
        var used = new HashSet<Integer>();
        for (var entry : mapping.columns().entrySet()) {
            String key = entry.getKey();
            Integer column = entry.getValue();
            if (!FIELDS.contains(key) && !DATE.equals(key) || column == null || column < 1
                    || column > headers.size()) {
                issues.add(new Issue("INVALID_COLUMN", key, null));
                continue;
            }
            if (!used.add(column)) issues.add(new Issue("DUPLICATE", key, null));
            String label = headers.get(column - 1);
            String known = field(label);
            boolean genericAmount = TARGET.equals(key) && "amount".equals(known);
            if (label.isBlank() || known != null && !key.equals(known) && !genericAmount
                    || TARGET.equals(key) && label.matches("(?i).*(?:合计|总计|小计|total).*")) {
                issues.add(new Issue("INVALID_COLUMN", key, null));
            }
            if (MONEY.contains(key) && !SalesWorkbook.validUnit(
                    mapping.units() == null ? null : mapping.units().get(key))) {
                issues.add(new Issue("AMBIGUOUS_UNIT", key, null));
            }
        }
        for (String key : FIELDS) {
            if (!mapping.columns().containsKey(key)) issues.add(new Issue("MISSING", key, null));
        }
        if (headers.stream().anyMatch(label -> DATE.equals(field(label)))
                && !mapping.columns().containsKey(DATE)) {
            issues.add(new Issue("MISSING", DATE, null));
        }
    }

    private static Map<String, String> readRow(SalesMapping mapping, Row row, DataFormatter formatter,
                                               FormulaEvaluator evaluator, int rowNumber,
                                               List<Issue> issues) {
        var values = new LinkedHashMap<String, String>();
        String metric = text(row, mapping.columns().get(METRIC), formatter, evaluator);
        String target = text(row, mapping.columns().get(TARGET), formatter, evaluator);
        if (metric.isBlank() && target.isBlank()) return values;
        if (WorkbookNotes.matches(metric)) return values;
        String normalized = canonicalMetric(metric);
        if (normalized == null) {
            issues.add(new Issue("INVALID_BUDGET_METRIC", METRIC, rowNumber));
        } else {
            values.put(METRIC, normalized);
        }
        try {
            if (target.isBlank()) throw new IllegalArgumentException();
            var cell = row.getCell(mapping.columns().get(TARGET) - 1);
            values.put(TARGET, SalesWorkbook.amount(cell, target, mapping.units().get(TARGET)).toPlainString());
        } catch (IllegalArgumentException exception) {
            issues.add(new Issue("INVALID", TARGET, rowNumber));
        }
        return values;
    }

    private static String text(Row row, Integer column, DataFormatter formatter, FormulaEvaluator evaluator) {
        if (column == null) return "";
        String value = formatter.formatCellValue(row.getCell(column - 1), evaluator);
        return value == null ? "" : value.trim();
    }

    static String canonicalMetric(String value) {
        String key = SalesWorkbook.compact(value == null ? "" : value)
                .toLowerCase(Locale.ROOT);
        // The approved sample labels carry a parenthesized metric annotation;
        // compact() removes the parentheses, so both annotated and bare forms
        // of the spec target names must be accepted.
        return switch (key) {
            case "sales_revenue", "salesrevenue", "sales", "收入", "收入目标", "销售收入", "销售收入目标",
                 "营业收入", "营业收入目标", "销售业绩", "销售业绩目标",
                 "预算收入目标", "预算收入目标营业收入" -> "SALES_REVENUE";
            case "operating_profit", "operatingprofit", "profit", "利润", "利润目标", "经营利润",
                 "经营利润目标", "预算利润目标", "预算利润目标经营利润" -> "OPERATING_PROFIT";
            default -> null;
        };
    }

    private static String field(String label) {
        return switch (SalesWorkbook.compact(label == null ? "" : label)) {
            case "目标项", "预算项目", "预算指标", "指标", "目标名称", "metric", "budgetmetric" -> METRIC;
            case "目标金额", "预算金额", "预算目标", "目标值", "金额", "target", "budgettarget", "budgetvalue",
                 "amount" -> TARGET;
            case "业务日期", "核算日期", "统计年月", "业务月", "年月", "date", "businessdate", "period" -> DATE;
            default -> null;
        };
    }
}
