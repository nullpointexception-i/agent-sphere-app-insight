package com.buukle.agent.insight.module.datasource.service;

import com.buukle.agent.insight.module.datasource.dto.SalesMapping;
import com.buukle.agent.insight.module.datasource.dto.WorkbookPreviewVO.FulfillmentSummary;
import com.buukle.agent.insight.module.datasource.dto.WorkbookPreviewVO.Issue;
import com.buukle.agent.insight.module.datasource.dto.WorkbookPreviewVO.SalesPreview;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaEvaluator;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.buukle.agent.insight.module.dataset.dto.FulfillmentFields.*;
import static com.buukle.agent.insight.module.datasource.dto.SalesMapping.INVENTORY;
import static com.buukle.agent.insight.module.datasource.dto.SalesMapping.PICKING;
import static com.buukle.agent.insight.module.datasource.service.SalesWorkbook.DATE;

/** Revalidates the confirmed sheet against the same period groups used in review. */
final class FulfillmentWorkbook {
    static final int HEADER_MATCHES = 2;
    private static final int MAX_ROWS = 20_000;

    private FulfillmentWorkbook() {}

    record Result(SalesPreview review, List<FulfillmentSummary> summaries,
                  Map<String, List<Map<String, String>>> rowsByPeriod) {}

    static String measure(String header) {
        return switch (SalesWorkbook.compact(header)) {
            case "期初存货", "期初库存", "期初存货金额", "期初库存金额", "期初存货余额", "期初库存余额", "月初存货", "月初库存",
                    "openinginventory", "beginninginventory", "openingstock" -> OPENING;
            case "期末存货", "期末库存", "期末存货金额", "期末库存金额", "期末存货余额", "期末库存余额", "月末存货", "月末库存",
                    "closinginventory", "endinginventory", "closingstock" -> CLOSING;
            case "总拣货行数", "拣货总行数", "拣货行数", "拣货总行", "总拣货行", "总行数", "总行",
                    "pickinglines", "totalpickinglines", "totallines" -> LINES;
            case "错误行数", "拣货错误行数", "错误拣货行数", "拣货错误行", "错拣行数", "错拣行", "错误行",
                    "pickingerrorlines", "errorlines" -> ERRORS;
            default -> null;
        };
    }

    static String suggestType(List<String> headers) {
        for (var header : headers) {
            String key = measure(header);
            if (key != null) return BALANCES.contains(key) ? INVENTORY : PICKING;
        }
        return null;
    }

    private static List<String> required(String type) {
        return INVENTORY.equals(type) ? BALANCES : COUNTS;
    }

    private static String field(String header) {
        String key = measure(header);
        if (key != null) return key;
        return switch (SalesWorkbook.compact(header)) {
            case "拣货日期", "库存日期", "盘点日期", "日期", "统计日期", "统计年月", "业务月", "年月", "period", "date",
                    "pickingdate", "inventorydate" -> DATE;
            default -> SalesWorkbook.field(header);
        };
    }

    static Result read(String type, SalesWorkbook.Candidate selected, List<String> headers, List<String> sheets,
                       SalesMapping request, boolean reused, String period,
                       DataFormatter formatter, FormulaEvaluator evaluator) {
        var issues = new ArrayList<Issue>();
        String layout = SalesWorkbook.layout(selected, headers);
        var mapping = request == null || request.columns() == null
                ? suggest(type, selected, headers, layout) : request;
        validate(mapping, headers, layout, issues);
        var dates = BusinessDateResolver.resolve(selected.sheet(), selected.row(), headers,
                mapping.columns().get(DATE), mapping.columns().containsKey(DATE), period);
        dates.issues().stream().filter(issue -> !BusinessDateResolver.MULTIPLE_MONTHS.equals(issue.code()))
                .forEach(issues::add);
        if (dates.rowPeriods().isEmpty() && issues.isEmpty()) issues.add(new Issue("EMPTY", null, null));
        if (dates.rowPeriods().size() > MAX_ROWS) issues.add(new Issue("TOO_MANY_ROWS", null, null));
        var summaries = new ArrayList<FulfillmentSummary>();
        var grouped = new LinkedHashMap<String, List<Map<String, String>>>();
        if (issues.isEmpty()) {
            for (var month : dates.periods()) {
                var rows = new ArrayList<Map<String, String>>();
                var totals = new LinkedHashMap<String, BigDecimal>();
                for (int number : month.sourceRows()) {
                    var row = selected.sheet().getRow(number - 1);
                    var values = new LinkedHashMap<String, String>();
                    for (String key : required(type)) {
                        var cell = row.getCell(mapping.columns().get(key) - 1);
                        String text = formatter.formatCellValue(cell, evaluator).trim();
                        try {
                            var value = INVENTORY.equals(type) ? SalesWorkbook.amount(cell, text, mapping.units().get(key))
                                    : SalesWorkbook.decimal(cell, text).setScale(0);
                            if (PICKING.equals(type) && value.signum() < 0) {
                                issues.add(new Issue("INVALID", key, number));
                                continue;
                            }
                            values.put(key, value.toPlainString());
                            totals.merge(key, value, BigDecimal::add);
                        } catch (IllegalArgumentException | ArithmeticException ex) {
                            issues.add(new Issue("INVALID", key, number));
                        }
                    }
                    if (values.containsKey(ERRORS) && values.containsKey(LINES)
                            && new BigDecimal(values.get(ERRORS)).compareTo(new BigDecimal(values.get(LINES))) > 0) {
                        issues.add(new Issue("INVALID", ERRORS, number));
                    }
                    if (dates.rowDates().containsKey(number)) values.put(DATE, dates.rowDates().get(number).toString());
                    rows.add(values);
                }
                summaries.add(new FulfillmentSummary(month.period(), rows.size(), totals, month.sourceRows()));
                grouped.put(month.period(), rows);
            }
        }
        var review = new SalesPreview(true, reused, sheets, mapping, issues, null, dates.review());
        return issues.isEmpty() ? new Result(review, summaries, grouped)
                : new Result(review, List.of(), java.util.Collections.emptyMap());
    }

    private static SalesMapping suggest(String type, SalesWorkbook.Candidate selected, List<String> headers,
                                        String layout) {
        var columns = new LinkedHashMap<String, Integer>();
        var units = new LinkedHashMap<String, String>();
        Set<String> duplicates = new HashSet<>();
        for (int i = 0; i < headers.size(); i++) {
            String key = field(headers.get(i));
            if (key == null || !required(type).contains(key) && !DATE.equals(key)) continue;
            if (columns.putIfAbsent(key, i + 1) != null) duplicates.add(key);
            if (BALANCES.contains(key)) {
                String unit = SalesWorkbook.unit(headers.get(i) + " " + selected.unitNotes());
                if (unit != null) units.put(key, unit);
            }
        }
        duplicates.forEach(columns::remove);
        return new SalesMapping(selected.sheet().getSheetName(), selected.row(), columns, units, layout, type);
    }

    private static void validate(SalesMapping mapping, List<String> headers, String layout, List<Issue> issues) {
        if (!layout.equals(mapping.layout())) issues.add(new Issue("LAYOUT_CHANGED", null, null));
        Set<Integer> used = new HashSet<>();
        var allowed = new ArrayList<>(required(mapping.tableType()));
        allowed.add(DATE);
        mapping.columns().forEach((key, column) -> {
            if (column == null || column < 1 || column > headers.size() || headers.get(column - 1).isBlank()
                    || !allowed.contains(key)) {
                issues.add(new Issue("INVALID_COLUMN", key, null));
                return;
            }
            if (!used.add(column)) issues.add(new Issue("DUPLICATE", key, null));
            String header = headers.get(column - 1);
            String known = field(header);
            if (known != null && !known.equals(key)
                    || header.matches("(?i).*(?:平均|率|%|％|周次|week|average|accuracy|rate).*")) {
                issues.add(new Issue("INVALID_COLUMN", key, null));
            }
            if (BALANCES.contains(key) && (mapping.units() == null || !SalesWorkbook.validUnit(mapping.units().get(key)))) {
                issues.add(new Issue("AMBIGUOUS_UNIT", key, null));
            }
        });
        for (String key : allowed) {
            if (mapping.columns().containsKey(key)) continue;
            long matches = headers.stream().filter(header -> key.equals(field(header))).count();
            if (!DATE.equals(key) || matches > 0) issues.add(new Issue(matches > 1 ? "DUPLICATE" : "MISSING", key, null));
        }
    }
}
