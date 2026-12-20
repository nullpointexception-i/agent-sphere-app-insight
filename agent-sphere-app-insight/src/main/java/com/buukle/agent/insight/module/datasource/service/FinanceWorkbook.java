package com.buukle.agent.insight.module.datasource.service;

import com.buukle.agent.insight.module.dataset.dto.ExpenseCategory;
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
import java.util.Map;
import java.util.TreeMap;

import static com.buukle.agent.insight.module.datasource.service.SalesWorkbook.DATE;

/** Review money in yuan and preserve the selected worksheet's original row numbers. */
final class FinanceWorkbook {
    static final String SUBJECT = "expense_subject";
    static final String TYPE = "expense_type";
    static final String AMOUNT = "expense_amount";
    static final String SERVICE_FEE = ExpenseCategory.SERVICE_FEE;
    private static final String SERVICE_NO = "service_no";
    static final List<String> MONEY = List.of(AMOUNT, SERVICE_FEE);
    private static final List<String> EXPENSE_FIELDS = List.of(SUBJECT, TYPE, AMOUNT);
    private static final List<String> SERVICE_FIELDS = List.of(SERVICE_FEE, SERVICE_NO);
    private static final int MAX_ROWS = 20_000;

    private FinanceWorkbook() {}

    record Result(SalesPreview review, List<FinanceSummary> summaries, Map<String, List<Map<String, String>>> byMonth) {}

    static String suggestTable(List<String> headers) {
        if (headers.stream().anyMatch(label -> SERVICE_FEE.equals(field(label)))) return SalesMapping.AFTER_SALES;
        return headers.stream().anyMatch(FinanceWorkbook::header) ? SalesMapping.EXPENSE : null;
    }

    static boolean header(String label) {
        String key = field(label);
        return SUBJECT.equals(key) || TYPE.equals(key) && !"类型".equals(label) || SERVICE_FEE.equals(key);
    }

    private static List<String> fields(String table) {
        return SalesMapping.EXPENSE.equals(table) ? EXPENSE_FIELDS : SERVICE_FIELDS;
    }

    private static String field(String label) {
        return switch (SalesWorkbook.compact(label)) {
            case "售后费用", "售后费", "售后成本", "售后金额", "售后服务费用", "售后服务费", "售后费用金额",
                 "aftersalesfee", "aftersalescost", "servicefee" -> SERVICE_FEE;
            case "工单编号", "工单号", "售后单号", "serviceno", "ticketno" -> SERVICE_NO;
            case "服务日期", "售后日期", "登记日期", "servicedate" -> DATE;
            case "费用科目", "科目", "科目名称", "费用项目", "expensesubject", "expenseaccount" -> SUBJECT;
            case "科目类型", "费用类型", "类型", "expensetype", "accounttype" -> TYPE;
            case "费用金额", "金额", "发生金额", "本月金额", "expenseamount", "amount" -> AMOUNT;
            case "费用日期", "核算日期", "发生日期", "业务日期", "日期", "统计年月", "业务月", "年月",
                 "date", "businessdate", "period" -> DATE;
            default -> null;
        };
    }

    static Result read(String table, SalesWorkbook.Candidate selected, List<String> headers, List<String> sheets,
                       SalesMapping request, boolean reused, String period,
                       DataFormatter formatter, FormulaEvaluator evaluator) {
        var issues = new ArrayList<Issue>();
        var layout = SalesWorkbook.layout(selected, headers);
        var mapping = request == null || request.columns() == null
                ? suggest(table, selected, headers, layout) : request;
        validate(mapping, headers, layout, issues);
        var dates = BusinessDateResolver.resolve(selected.sheet(), selected.row(), headers,
                mapping.columns().get(DATE), mapping.columns().containsKey(DATE), period);
        dates.issues().stream().filter(i -> !BusinessDateResolver.MULTIPLE_MONTHS.equals(i.code())).forEach(issues::add);
        var rows = new TreeMap<String, List<Map<String, String>>>();
        var numbers = new TreeMap<String, List<Integer>>();
        if (issues.isEmpty()) {
            if (dates.rowPeriods().isEmpty()) issues.add(new Issue("EMPTY", null, null));
            if (dates.rowPeriods().size() > MAX_ROWS) issues.add(new Issue("TOO_MANY_ROWS", null, null));
        }
        if (issues.isEmpty()) {
            for (Row row : selected.sheet()) {
                int number = row.getRowNum() + 1;
                String month = dates.rowPeriods().get(number);
                if (month == null) continue;
                var values = readRow(mapping, row, formatter, evaluator, issues);
                if (dates.rowDates().containsKey(number)) values.put(DATE, dates.rowDates().get(number).toString());
                rows.computeIfAbsent(month, ignored -> new ArrayList<>()).add(values);
                numbers.computeIfAbsent(month, ignored -> new ArrayList<>()).add(number);
            }
        }
        var review = new SalesPreview(true, reused, sheets, mapping, issues, null, dates.review());
        if (!issues.isEmpty()) return new Result(review, List.of(), java.util.Collections.emptyMap());
        var money = SalesMapping.EXPENSE.equals(table) ? AMOUNT : SERVICE_FEE;
        var summaries = rows.entrySet().stream().map(entry -> new FinanceSummary(entry.getKey(), entry.getValue().size(),
                entry.getValue().stream().map(row -> new BigDecimal(row.get(money))).reduce(BigDecimal.ZERO, BigDecimal::add),
                numbers.get(entry.getKey()))).toList();
        return new Result(review, summaries, rows);
    }

    private static SalesMapping suggest(String table, SalesWorkbook.Candidate selected, List<String> headers, String layout) {
        var columns = new LinkedHashMap<String, Integer>();
        var units = new LinkedHashMap<String, String>();
        var duplicates = new HashSet<String>();
        for (int i = 0; i < headers.size(); i++) {
            String key = field(headers.get(i));
            if (key == null || !fields(table).contains(key) && !DATE.equals(key)) continue;
            if (columns.putIfAbsent(key, i + 1) != null) duplicates.add(key);
            if (MONEY.contains(key)) {
                String unit = SalesWorkbook.unit(headers.get(i) + " " + selected.unitNotes());
                if (unit != null) units.put(key, unit);
            }
        }
        duplicates.forEach(columns::remove);
        return new SalesMapping(selected.sheet().getSheetName(), selected.row(), columns, units, layout, table);
    }

    private static void validate(SalesMapping mapping, List<String> headers, String layout, List<Issue> issues) {
        if (!layout.equals(mapping.layout())) issues.add(new Issue("LAYOUT_CHANGED", null, null));
        var used = new HashSet<Integer>();
        for (var entry : mapping.columns().entrySet()) {
            String key = entry.getKey();
            Integer column = entry.getValue();
            if (!fields(mapping.tableType()).contains(key) && !DATE.equals(key) || column == null || column < 1 || column > headers.size()) {
                issues.add(new Issue("INVALID_COLUMN", key, null));
                continue;
            }
            if (!used.add(column)) issues.add(new Issue("DUPLICATE", key, null));
            String label = headers.get(column - 1);
            String known = field(label);
            // A bare amount needs explicit service mapping and units; never infer it from a ticket number.
            boolean genericAmount = SERVICE_FEE.equals(key) && AMOUNT.equals(known);
            if (label.isBlank() || known != null && !key.equals(known) && !genericAmount
                    || MONEY.contains(key) && (SalesWorkbook.field(label) != null || CostWorkbook.component(label) != null)
                    || label.matches("(?i).*(?:合计|总计|小计|total).*")) {
                issues.add(new Issue("INVALID_COLUMN", key, null));
            }
            if (MONEY.contains(key) && (mapping.units() == null || !SalesWorkbook.validUnit(mapping.units().get(key)))) {
                issues.add(new Issue("AMBIGUOUS_UNIT", key, null));
            }
        }
        var required = new ArrayList<>(fields(mapping.tableType()));
        required.remove(SERVICE_NO);
        if (headers.stream().anyMatch(label -> DATE.equals(field(label)))) required.add(DATE);
        for (String key : required) {
            if (!mapping.columns().containsKey(key)) {
                long matches = headers.stream().filter(label -> key.equals(field(label))).count();
                issues.add(new Issue(matches > 1 ? "DUPLICATE" : "MISSING", key, null));
            }
        }
    }

    private static Map<String, String> readRow(SalesMapping mapping, Row row, DataFormatter formatter,
                                               FormulaEvaluator evaluator, List<Issue> issues) {
        var values = new LinkedHashMap<String, String>();
        for (String key : fields(mapping.tableType())) {
            if (!mapping.columns().containsKey(key)) continue;
            var cell = row.getCell(mapping.columns().get(key) - 1);
            String text = formatter.formatCellValue(cell, evaluator).trim();
            try {
                if (text.isBlank() && SERVICE_NO.equals(key)) continue;
                if (text.isBlank()) throw new IllegalArgumentException();
                values.put(key, MONEY.contains(key) ? SalesWorkbook.amount(cell, text, mapping.units().get(key))
                        .toPlainString() : text);
            } catch (IllegalArgumentException e) {
                issues.add(new Issue("INVALID", key, row.getRowNum() + 1));
            }
        }
        if (values.containsKey(SUBJECT) && values.containsKey(TYPE)) {
            String category = classify(values.get(SUBJECT), values.get(TYPE));
            if (category == null) issues.add(new Issue("UNKNOWN_EXPENSE", SUBJECT, row.getRowNum() + 1));
            else values.put(ExpenseCategory.CATEGORY, category);
        }
        return values;
    }

    private static String classify(String subject, String type) {
        String account = normalize(subject);
        String category = switch (account) {
            case "平台扣费", "平台扣点", "平台手续费", "平台佣金", "平台服务费", "platformfee", "platformfees" -> ExpenseCategory.PLATFORM;
            case "推广投流", "推广投流费", "广告投流费", "推广费", "投流费", "promotion", "promotionfee" -> ExpenseCategory.PROMOTION;
            case "包装", "包装费", "包装费用", "包装材料费", "包装耗材", "packaging", "packagingfee" -> ExpenseCategory.PACKAGING;
            case "物流", "物流费用", "物流费", "物流运费", "运费", "logistics", "logisticsfee" -> ExpenseCategory.LOGISTICS;
            case "售后", "售后费", "售后费用", "售后服务费", "售后成本", "aftersales", "aftersalesexpense" -> ExpenseCategory.AFTER_SALES;
            case "销售费", "销售费用", "sellingexpense", "salesexpense", "sellingexpenses" -> ExpenseCategory.SELLING;
            case "管理费", "管理费用", "managementexpense", "administrativeexpense" -> ExpenseCategory.MANAGEMENT;
            case "研发", "研发费", "研发费用", "r&d" -> ExpenseCategory.EXCLUDED;
            default -> null;
        };
        return switch (normalize(type)) {
            case "可变", "可变类", "可变费用", "可变成本", "变动", "变动费用", "variable", "variableexpense" ->
                    category != null && ExpenseCategory.VARIABLE.contains(category) ? category : null;
            case "管理", "管理类", "管理费用", "管理费", "management", "administrative" ->
                    category == null || ExpenseCategory.MANAGEMENT.equals(category) ? ExpenseCategory.MANAGEMENT : null;
            case "固定", "固定费用", "fixed" -> ExpenseCategory.MANAGEMENT.equals(category)
                    ? ExpenseCategory.MANAGEMENT : ExpenseCategory.EXCLUDED;
            case "研发", "研发费用", "研发费", "r&d", "其他", "other" -> ExpenseCategory.EXCLUDED;
            default -> null;
        };
    }

    private static String normalize(String text) {
        return text.toLowerCase(java.util.Locale.ROOT).replaceAll("[\\s_/-]", "");
    }
}
