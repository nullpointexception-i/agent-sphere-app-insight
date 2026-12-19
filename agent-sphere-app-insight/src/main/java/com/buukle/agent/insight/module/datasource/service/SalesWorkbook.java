package com.buukle.agent.insight.module.datasource.service;

import com.buukle.agent.insight.module.datasource.dto.SalesMapping;
import com.buukle.agent.insight.module.datasource.dto.WorkbookPreviewVO.Issue;
import com.buukle.agent.insight.module.datasource.dto.WorkbookPreviewVO.SalesPreview;
import com.buukle.agent.insight.module.datasource.dto.WorkbookPreviewVO.SalesSummary;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Reads the confirmed columns from the original cells for both preview and import. */
final class SalesWorkbook {
    static final String ORDER = "order_no";
    static final String DATE = "business_date";
    static final String USER = "user_id";
    static final String PRODUCT = "product_code";
    static final String CHANNEL = "sales_channel";
    static final String GROSS = "gross_gmv";
    static final String REFUND = "refund_amount";
    static final String PAYMENT = "payment_status";
    static final String CNY = "CNY";
    static final List<String> MONEY = List.of(GROSS, REFUND);
    private static final List<String> REQUIRED = List.of(ORDER, USER, PRODUCT, GROSS, REFUND);
    private static final Map<String, Set<String>> ALIASES = Map.of(
            ORDER, Set.of("订单号", "订单编号", "订单id", "单号", "orderno", "orderid", "ordernumber"),
            DATE, Set.of("订单日期", "订单日", "业务日期", "下单日期", "下单时间", "支付日期", "支付时间",
                    "退款日期", "退款时间", "退货日期", "日期", "orderdate", "businessdate", "paymentdate", "refunddate"),
            USER, Set.of("用户id", "用户", "用户编号", "客户id", "客户编号", "买家id", "会员id", "userid", "customerid"),
            PRODUCT, Set.of("产品编码", "商品编码", "商品编号", "商品id", "sku", "sku编码", "productcode", "skucode", "productid"),
            CHANNEL, Set.of("平台", "渠道", "销售渠道", "销售平台", "channel", "saleschannel", "platform"),
            GROSS, Set.of("含税gmv", "gmv含税", "含税成交额", "成交额含税", "含税销售额", "销售额含税", "grossgmv", "taxinclusivegmv"),
            REFUND, Set.of("退款金额", "退款额", "退款", "退款合计", "refund", "refundamount"),
            PAYMENT, Set.of("支付状态", "付款状态", "订单状态", "是否支付", "是否已支付", "paymentstatus", "paid"));
    private static final String FEN = "FEN";
    private static final String WAN = "WAN_CNY";
    private static final Map<String, Integer> SCALES = Map.of(CNY, 0, FEN, -2, WAN, 4);
    private static final Set<String> PAID = Set.of("已支付", "支付成功", "已付款", "已完成", "交易成功", "已退款", "全额退款", "部分退款", "是", "paid", "refunded", "1", "true");
    private static final Set<String> UNPAID = Set.of("未支付", "未付款", "待支付", "待付款", "已取消", "已关闭", "否", "unpaid", "cancelled", "0", "false");
    private static final Pattern DECIMAL = Pattern.compile("[+-]?(?:\\d+|\\d{1,3}(?:,\\d{3})+)(?:\\.\\d+)?");
    private static final Pattern NOT_GROSS = Pattern.compile("净|扣退款|扣除退款|退款后|不含税|未税|税后|net|afterrefund|excl.*tax", Pattern.CASE_INSENSITIVE);
    private static final Pattern AMOUNT_HINT = Pattern.compile("gmv|金额|销售额|成交额|净额|实收|amount|revenue", Pattern.CASE_INSENSITIVE);
    private static final Pattern UNIT = Pattern.compile("万元|元|分|cny|rmb|人民币", Pattern.CASE_INSENSITIVE);
    private static final Pattern UNIT_NOTE = Pattern.compile(
            "(?:金额单位|单位|unit)\\s*[:：]?\\s*((?:(?:万元|元|分|cny|rmb|人民币)[ /、或]*)+)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DECORATION = Pattern.compile("[\\s_()（）/\\[\\]【】:-]");
    private static final int HEADER_SCAN = 50;
    private static final int MIN_MATCHES = 3;
    private static final int MAX_ROWS = 20_000;
    static final int MAX_COLUMNS = 100;

    private SalesWorkbook() {
    }

    record Candidate(Sheet sheet, int row, int score) {
        String unitNotes() {
            StringBuilder units = new StringBuilder();
            for (Row line : sheet) {
                if (line.getRowNum() + 1 >= row) break;
                for (Cell cell : line) {
                    if (cell.getCellType() != CellType.STRING) continue;
                    var notes = UNIT_NOTE.matcher(cell.getStringCellValue());
                    while (notes.find()) units.append(notes.group(1));
                }
            }
            return units.toString();
        }
    }

    record Result(SalesPreview preview, List<Map<String, String>> rows,
                  Map<String, List<Map<String, String>>> rowsByPeriod) {
        Result(SalesPreview preview, List<Map<String, String>> rows) {
            this(preview, rows, Collections.emptyMap());
        }
    }

    static Candidate suggest(Sheet sheet, DataFormatter formatter) {
        Candidate best = null;
        int examined = 0;
        for (Row row : sheet) {
            if (++examined > HEADER_SCAN) break;
            int score = 0;
            boolean nonEmpty = false;
            boolean fulfillment = false;
            for (Cell cell : row) {
                if (cell.getColumnIndex() >= MAX_COLUMNS) break;
                String value = formatter.formatCellValue(cell).trim();
                if (!value.isEmpty()) nonEmpty = true;
                if (FulfillmentWorkbook.measure(value) != null) {
                    fulfillment = true;
                    score++;
                } else if (field(value) != null || CostWorkbook.component(value) != null) score++;
                if (FinanceWorkbook.header(value) || BudgetWorkbook.header(value)) score += MIN_MATCHES;
            }
            int threshold = fulfillment ? FulfillmentWorkbook.HEADER_MATCHES : MIN_MATCHES;
            if (nonEmpty && (best == null || score >= threshold && score > best.score())) {
                best = new Candidate(sheet, row.getRowNum() + 1, score);
            }
        }
        return best == null ? new Candidate(sheet, 1, 0) : best;
    }

    static String compact(String label) {
        return UNIT.matcher(DECORATION.matcher(label.toLowerCase(Locale.ROOT)).replaceAll("")).replaceAll("");
    }

    static String field(String label) {
        String key = compact(label);
        for (var entry : ALIASES.entrySet()) {
            if (entry.getValue().contains(key)) return entry.getKey();
        }
        return null;
    }

    static Result read(Candidate candidate, List<String> headers, List<String> sheetNames, SalesMapping requested,
                       boolean reused, DataFormatter formatter, FormulaEvaluator evaluator) {
        return read(candidate, headers, sheetNames, requested, reused, null, formatter, evaluator);
    }

    static Result read(Candidate candidate, List<String> headers, List<String> sheetNames, SalesMapping requested,
                       boolean reused, String importPeriod, DataFormatter formatter, FormulaEvaluator evaluator) {
        List<Issue> issues = new ArrayList<>();
        String layout = layout(candidate, headers);
        boolean manual = requested != null && requested.columns() != null;
        SalesMapping mapping = manual ? requested : suggestMapping(candidate, headers, layout, issues);
        if (manual) validate(mapping, headers, layout, issues);
        Integer dateColumn = mapping.columns() == null ? null : mapping.columns().get(DATE);
        boolean dateColumnSelected = mapping.columns() != null && mapping.columns().containsKey(DATE);
        var dateReview = BusinessDateResolver.resolve(candidate.sheet(), mapping.headerRow(), headers,
                dateColumn, dateColumnSelected, importPeriod);
        for (Issue issue : dateReview.issues()) {
            if (!BusinessDateResolver.MULTIPLE_MONTHS.equals(issue.code())) {
                issues.add(issue);
            }
        }
        List<Map<String, String>> rows = new ArrayList<>();
        ReadResult read = issues.isEmpty()
                ? readRows(candidate.sheet(), mapping, dateReview, rows, issues, formatter, evaluator)
                : ReadResult.empty();
        SalesSummary summary = read.summaries().size() == 1 ? read.summaries().getFirst() : null;
        var preview = new SalesPreview(reused || candidate.score() >= MIN_MATCHES, reused, sheetNames,
                mapping, issues, summary, dateReview.review(), read.summaries());
        return new Result(preview, read.rows(), read.rowsByPeriod());
    }

    static String layout(Candidate candidate, List<String> headers) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            String key = candidate.sheet().getSheetName() + '\0' + candidate.row() + '\0'
                    + candidate.unitNotes() + '\0' + String.join("\0", headers);
            return HexFormat.of().formatHex(digest.digest(key.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static SalesMapping suggestMapping(Candidate candidate, List<String> headers, String layout,
                                               List<Issue> issues) {
        Map<String, Integer> columns = new LinkedHashMap<>();
        Map<String, String> units = new LinkedHashMap<>();
        Map<String, List<Integer>> matches = new LinkedHashMap<>();
        for (int i = 0; i < headers.size(); i++) {
            String field = field(headers.get(i));
            if (field != null) matches.computeIfAbsent(field, ignored -> new ArrayList<>()).add(i + 1);
        }
        for (var entry : matches.entrySet()) {
            String field = entry.getKey();
            if (entry.getValue().size() > 1) {
                issues.add(new Issue("DUPLICATE", field, null));
                continue;
            }
            int column = entry.getValue().getFirst();
            columns.put(field, column);
            if (MONEY.contains(field)) {
                String unit = unit(headers.get(column - 1) + " " + candidate.unitNotes());
                if (unit == null) issues.add(new Issue("AMBIGUOUS_UNIT", field, null));
                else units.put(field, unit);
            }
        }
        for (String field : REQUIRED) {
            if (matches.containsKey(field)) continue;
            boolean unclear = GROSS.equals(field) && headers.stream()
                    .anyMatch(header -> !REFUND.equals(field(header)) && AMOUNT_HINT.matcher(header).find());
            issues.add(new Issue(unclear ? "AMBIGUOUS_AMOUNT" : "MISSING", field, null));
        }
        return new SalesMapping(candidate.sheet().getSheetName(), candidate.row(), columns, units, layout);
    }

    private static void validate(SalesMapping mapping, List<String> headers, String layout, List<Issue> issues) {
        if (!layout.equals(mapping.layout())) {
            issues.add(new Issue("LAYOUT_CHANGED", null, null));
            return;
        }
        Set<Integer> used = new HashSet<>();
        for (var entry : mapping.columns().entrySet()) {
            String key = entry.getKey();
            Integer column = entry.getValue();
            if (!ALIASES.containsKey(key) || column == null || column < 1 || column > headers.size()
                    || headers.get(column - 1).isBlank()) {
                issues.add(new Issue("INVALID_COLUMN", key, null));
                continue;
            }
            if (!used.add(column)) issues.add(new Issue("DUPLICATE", key, null));
            String header = headers.get(column - 1);
            if (MONEY.contains(key)) {
                String known = field(header);
                if (NOT_GROSS.matcher(header).find() || known != null && !key.equals(known)) {
                    issues.add(new Issue("AMBIGUOUS_AMOUNT", key, null));
                }
                String unit = mapping.units() == null ? null : mapping.units().get(key);
                if (unit == null || !SCALES.containsKey(unit)) issues.add(new Issue("AMBIGUOUS_UNIT", key, null));
            }
        }
        for (String key : REQUIRED) {
            if (!mapping.columns().containsKey(key)) issues.add(new Issue("MISSING", key, null));
        }
        if (!mapping.columns().containsKey(PAYMENT) && headers.stream().anyMatch(h -> PAYMENT.equals(field(h)))) {
            issues.add(new Issue("MISSING", PAYMENT, null));
        }
    }

    static String unit(String header) {
        var matcher = UNIT.matcher(header);
        String unit = null;
        while (matcher.find()) {
            String next = switch (matcher.group()) {
                case "万元" -> WAN;
                case "分" -> FEN;
                default -> CNY;
            };
            if (unit != null && !unit.equals(next)) return null;
            unit = next;
        }
        return unit == null ? CNY : unit;
    }

    private static ReadResult readRows(Sheet sheet, SalesMapping mapping,
                                       BusinessDateResolver.Resolution dateReview,
                                       List<Map<String, String>> rows, List<Issue> issues,
                                       DataFormatter formatter, FormulaEvaluator evaluator) {
        Map<String, List<Map<String, String>>> rowsByPeriod = new LinkedHashMap<>();
        Map<String, List<Integer>> sourceRowsByPeriod = new LinkedHashMap<>();
        Map<String, BigDecimal> grossByPeriod = new LinkedHashMap<>();
        Map<String, BigDecimal> refundByPeriod = new LinkedHashMap<>();
        for (Row row : sheet) {
            int number = row.getRowNum() + 1;
            if (number <= mapping.headerRow()) continue;
            Map<String, String> values = new LinkedHashMap<>();
            mapping.columns().forEach((field, column) ->
                    values.put(field, formatter.formatCellValue(row.getCell(column - 1), evaluator).trim()));
            if (values.values().stream().allMatch(String::isBlank)
                    || isNote(row, values.get(ORDER), formatter, evaluator)) continue;
            List<Issue> rowIssues = new ArrayList<>();
            String status = values.get(PAYMENT);
            if (status != null && UNPAID.contains(status.toLowerCase(Locale.ROOT))) continue;
            if (status != null && !PAID.contains(status.toLowerCase(Locale.ROOT))) {
                rowIssues.add(new Issue("INVALID", PAYMENT, number));
            }
            for (String field : REQUIRED) {
                try {
                    String text = values.get(field);
                    if (text == null || text.isBlank()) throw new IllegalArgumentException();
                    Cell cell = row.getCell(mapping.columns().get(field) - 1);
                    if (MONEY.contains(field)) {
                        values.put(field, amount(cell, text, mapping.units().get(field)).toPlainString());
                    }
                } catch (IllegalArgumentException ex) {
                    rowIssues.add(new Issue("INVALID", field, number));
                }
            }
            var rowDate = dateReview.rowDates().get(number);
            String period = dateReview.rowPeriods().get(number);
            if (period == null) {
                rowIssues.add(new Issue("INVALID_DATE", DATE, number));
            }
            if (rowDate != null && mapping.columns().containsKey(DATE)) {
                values.put(DATE, rowDate.toString());
            } else {
                values.remove(DATE);
            }
            if (!rowIssues.isEmpty()) {
                issues.addAll(rowIssues);
                continue;
            }
            if (rows.size() >= MAX_ROWS) {
                issues.add(new Issue("TOO_MANY_ROWS", null, number));
                break;
            }
            BigDecimal gross = new BigDecimal(values.get(GROSS));
            BigDecimal refund = new BigDecimal(values.get(REFUND));
            rows.add(values);
            rowsByPeriod.computeIfAbsent(period, ignored -> new ArrayList<>()).add(values);
            sourceRowsByPeriod.computeIfAbsent(period, ignored -> new ArrayList<>()).add(number);
            grossByPeriod.merge(period, gross, BigDecimal::add);
            refundByPeriod.merge(period, refund, BigDecimal::add);
        }
        if (!issues.isEmpty() || rows.isEmpty()) {
            if (issues.isEmpty()) issues.add(new Issue("EMPTY", null, null));
            return ReadResult.empty();
        }
        Map<String, List<Map<String, String>>> orderedRows = new LinkedHashMap<>();
        List<SalesSummary> summaries = rowsByPeriod.keySet().stream().sorted()
                .map(period -> {
                    orderedRows.put(period, List.copyOf(rowsByPeriod.get(period)));
                    return new SalesSummary(period, rowsByPeriod.get(period).size(),
                            grossByPeriod.get(period), refundByPeriod.get(period),
                            sourceRowsByPeriod.get(period));
                }).toList();
        return new ReadResult(List.copyOf(rows), summaries, orderedRows);
    }

    private record ReadResult(List<Map<String, String>> rows, List<SalesSummary> summaries,
                              Map<String, List<Map<String, String>>> rowsByPeriod) {
        private static ReadResult empty() {
            return new ReadResult(Collections.emptyList(), Collections.emptyList(), Collections.emptyMap());
        }
    }

    private static boolean isNote(Row row, String order, DataFormatter formatter, FormulaEvaluator evaluator) {
        if (!order.isBlank()) return WorkbookNotes.matches(order);
        for (Cell cell : row) {
            if (cell.getColumnIndex() >= MAX_COLUMNS) break;
            if (WorkbookNotes.matches(formatter.formatCellValue(cell, evaluator).trim())) return true;
        }
        return false;
    }

    static boolean validUnit(String unit) {
        return unit != null && SCALES.containsKey(unit);
    }

    static BigDecimal amount(Cell cell, String text, String unit) {
        if (!validUnit(unit)) throw new IllegalArgumentException("invalid monetary unit");
        return decimal(cell, text).scaleByPowerOfTen(SCALES.get(unit));
    }

    static BigDecimal decimal(Cell cell, String text) {
        if (cell == null || !numeric(cell) && !DECIMAL.matcher(text).matches()) {
            throw new IllegalArgumentException("invalid numeric value");
        }
        return numeric(cell) ? BigDecimal.valueOf(cell.getNumericCellValue())
                : new BigDecimal(text.replace(",", ""));
    }

    private static boolean numeric(Cell cell) {
        return cell.getCellType() == CellType.NUMERIC || cell.getCellType() == CellType.FORMULA
                && cell.getCachedFormulaResultType() == CellType.NUMERIC;
    }
}
