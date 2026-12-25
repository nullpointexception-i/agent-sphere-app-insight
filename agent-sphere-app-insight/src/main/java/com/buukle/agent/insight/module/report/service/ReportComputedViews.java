package com.buukle.agent.insight.module.report.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Deterministic computed drill views of the monthly report. The prototype synthesizes these
 * datasets at runtime from landed ledger and simulated-supplement tables; this engine recomputes
 * them from the frozen facts on demand. Nothing is landed into the mart and no value is invented:
 * missing inputs stay null and zero denominators stay uncomputable (ADR 0003/0005).
 */
final class ReportComputedViews {

    private static final String SHEET_WORK_ORDER = "生产工单与成本";
    private static final String SHEET_ENERGY = "能源消耗";
    private static final String SHEET_ENERGY_BUDGET = "能源归集与预算";
    private static final String SHEET_MFG_SETTLEMENT = "制造管理结算";
    private static final String SHEET_SELLING_EXPENSE = "销售费用归集";
    private static final String SHEET_WORKING_CAPITAL = "营运资金指标";
    private static final String SHEET_RECEIVABLE = "月末应收账龄";
    private static final String SHEET_INVENTORY = "月末库存快照";
    private static final String SHEET_EQUIPMENT = "设备运行日志";
    private static final String SHEET_ROLLING_FORECAST = "滚动预测与假设";
    private static final String SHEET_SCENARIO = "三情景假设";
    private static final String SHEET_ACTUAL_BASIS = "预测实绩依据";
    private static final String SHEET_BACKTEST = "预测回测明细";
    private static final String SHEET_SELECTION = "模型选型评估";
    private static final String SHEET_DEVIATION = "次月偏差验证";
    private static final String SHEET_CASH = "现金收支流水";
    private static final String ENERGY_ELECTRICITY = "电";
    private static final String CASH_BUSINESS_COLLECTION = "销售回款";
    private static final String NO_MATCH_LABEL = "本期无匹配到账";
    private static final String NATURE_SIMULATED = "模拟补充";
    private static final String BASIS_LABEL = "底账与模拟补充复算";
    private static final int CALC_SCALE = 10;
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal ZERO = BigDecimal.ZERO;

    /** Wide-table column order of the monthly accounting basis view. */
    static final List<String> BASIS_COLUMNS = List.of(
            "月份", "基础来源期", "历史口径", "产量", "材料", "人工", "制造费", "单台材料", "单台人工",
            "单台成本", "电费", "水费", "气费", "电费单台", "制造域收入", "制造域毛利", "收入", "毛利",
            "成本", "经营利润", "销售费用", "管理费用剩余", "研发费用", "回款", "应收", "逾期", "库存",
            "DSO", "库存天数", "年化周转率", "OEE");

    private ReportComputedViews() {
    }

    /** One month of the 31-column accounting basis; null cells mark missing inputs. */
    static Map<String, BigDecimal> wideRow(ReportChapterComposer.FactReader reader,
                                         Map<String, BigDecimal> metrics, String month) {
        Map<String, BigDecimal> row = new LinkedHashMap<>();
        BigDecimal output = reader.sum(SHEET_WORK_ORDER, "最终合格产量_台", month);
        BigDecimal material = reader.sum(SHEET_WORK_ORDER, "实际材料成本_元", month);
        BigDecimal labor = reader.sum(SHEET_WORK_ORDER, "实际人工成本_元", month);
        BigDecimal overhead = reader.sum(SHEET_WORK_ORDER, "实际制造费用_元", month);
        row.put("产量", output);
        row.put("材料", material);
        row.put("人工", labor);
        row.put("制造费", overhead);
        row.put("单台材料", ratio(material, output));
        row.put("单台人工", ratio(labor, output));
        row.put("单台成本", ratio(sum(material, labor, overhead), output));
        BigDecimal electricity = reader.sum(SHEET_ENERGY, "费用_元", month,
                new ReportChapterComposer.FactFilter("能源类型", ENERGY_ELECTRICITY));
        row.put("电费", electricity);
        row.put("水费", energyBudget(reader, month, "水"));
        row.put("气费", energyBudget(reader, month, "气"));
        row.put("电费单台", ratio(electricity, output));
        row.put("制造域收入", reader.sum(SHEET_MFG_SETTLEMENT, "内部结算收入", month));
        row.put("制造域毛利", reader.sum(SHEET_MFG_SETTLEMENT, "制造域毛利", month));
        row.put("收入", metrics.get("REV"));
        row.put("毛利", metrics.get("GM"));
        row.put("成本", metrics.get("COGS"));
        row.put("经营利润", metrics.get("OP"));
        row.put("销售费用", reader.sum(SHEET_SELLING_EXPENSE, "实际", month));
        row.put("管理费用剩余", metrics.get("ADMIN"));
        row.put("研发费用", metrics.get("RD"));
        Map<String, String> capital = firstRow(reader, SHEET_WORKING_CAPITAL, month);
        row.put("回款", num(capital.get("本月回款")));
        row.put("应收", num(capital.get("期末应收")));
        row.put("逾期", reader.sum(SHEET_RECEIVABLE, "逾期余额_元", month));
        row.put("库存", reader.sum(SHEET_INVENTORY, "结存金额_元", month));
        row.put("DSO", num(capital.get("DSO")));
        row.put("库存天数", num(capital.get("库存周转天数")));
        row.put("年化周转率", num(capital.get("年化周转率")));
        BigDecimal theoretical = reader.sum(SHEET_EQUIPMENT, "理论合格产量时间", month);
        BigDecimal planned = reader.sum(SHEET_EQUIPMENT, "计划生产时间", month);
        row.put("OEE", theoretical == null ? null : ratio(theoretical.multiply(HUNDRED), planned));
        return row;
    }

    /** Single-row drill table of the accounting basis for one month. */
    static List<Map<String, String>> monthlyBasis(ReportChapterComposer.FactReader reader,
                                                 Map<String, BigDecimal> metrics, String month) {
        Map<String, BigDecimal> values = wideRow(reader, metrics, month);
        Map<String, String> row = new LinkedHashMap<>();
        for (String column : BASIS_COLUMNS) {
            switch (column) {
                case "月份", "基础来源期" -> row.put(column, month);
                case "历史口径" -> row.put(column, BASIS_LABEL);
                default -> row.put(column, text(values.get(column)));
            }
        }
        return List.of(row);
    }

    /** Long-form period sources behind one KPI: the requested basis fields of one month. */
    static List<Map<String, String>> periodSources(ReportChapterComposer.FactReader reader,
                                                   Map<String, BigDecimal> metrics, String month,
                                                   List<String> fields) {
        Map<String, BigDecimal> values = wideRow(reader, metrics, month);
        List<Map<String, String>> rows = new ArrayList<>();
        for (String field : fields) {
            Map<String, String> row = new LinkedHashMap<>();
            row.put("期间", month);
            row.put("字段", field);
            row.put("数值", text(values.get(field)));
            rows.add(row);
        }
        return rows;
    }

    /**
     * Scenario forecast ledger for one future month. Baseline revenue comes from the rolling
     * forecast version; the current cost ratio is the report month's COGS/REV. The collection
     * column uses the trailing three-month average collection ratio of the working-capital
     * supplement (documented caliber; the prototype demo ratio is not recoverable).
     */
    static List<Map<String, String>> forecastLedger(ReportChapterComposer.FactReader reader,
                                                    Map<String, BigDecimal> metrics, String period,
                                                    String forecastMonth, List<String> months) {
        Map<String, String> rolling = firstRow(reader, SHEET_ROLLING_FORECAST, forecastMonth);
        BigDecimal baseline = num(rolling.get("预测收入_元"));
        BigDecimal costRatio = ratio(metrics.get("COGS"), metrics.get("REV"));
        BigDecimal collectionRatio = trailingCollectionRatio(reader, period, months);
        String monthEnd = YearMonth.parse(period).atEndOfMonth().toString();
        List<Map<String, String>> rows = new ArrayList<>();
        for (Map<String, String> scenario : reader.rows(SHEET_SCENARIO, period)) {
            BigDecimal volume = num(scenario.get("销量乘数"));
            BigDecimal price = num(scenario.get("价格乘数"));
            BigDecimal cost = num(scenario.get("成本乘数"));
            BigDecimal revenue = money(multiply(baseline, volume, price));
            BigDecimal costValue = money(multiply(revenue, costRatio, cost));
            BigDecimal gross = revenue == null || costValue == null ? null : revenue.subtract(costValue);
            BigDecimal collection = money(multiply(revenue, collectionRatio));
            Map<String, String> row = new LinkedHashMap<>();
            row.put("记录编号", "CV-" + period + "-" + forecastMonth + "-" + scenario.get("情景"));
            row.put("期间", period);
            row.put("数据性质", NATURE_SIMULATED);
            row.put("情景", scenario.get("情景"));
            row.put("预测月份", forecastMonth);
            row.put("形成日期", monthEnd);
            row.put("输入截止日", monthEnd);
            row.put("基准收入", text(baseline));
            row.put("当前成本率", text(costRatio));
            row.put("收入", text(revenue));
            row.put("成本", text(costValue));
            row.put("毛利", text(gross));
            row.put("回款", text(collection));
            row.put("销量乘数", text(volume));
            row.put("价格乘数", text(price));
            row.put("成本乘数", text(cost));
            row.put("预测版本", rolling.get("预测版本"));
            row.put("依据", rolling.get("依据") + "；回款按近三月平均回款率估算");
            row.put("来源预测编号", rolling.get("预测版本") + "-" + forecastMonth);
            rows.add(row);
        }
        return rows;
    }

    /** History basis of one forecast model: landed actuals with numerator/denominator. */
    static List<Map<String, String>> historyBasis(ReportChapterComposer.FactReader reader,
                                                  String dept, String metric, List<String> months) {
        List<Map<String, String>> rows = new ArrayList<>();
        for (String month : months) {
            for (Map<String, String> raw : reader.rows(SHEET_ACTUAL_BASIS, month)) {
                if (!dept.equals(raw.get("部门")) || !metric.equals(raw.get("指标"))) continue;
                Map<String, String> row = new LinkedHashMap<>();
                row.put("业务月", raw.get("月份"));
                row.put("实绩", raw.get("实际"));
                row.put("分子或金额", raw.get("分子或金额"));
                row.put("分母", raw.get("分母"));
                row.put("倍数", raw.get("倍数"));
                rows.add(row);
            }
        }
        return rows;
    }

    /** Forward backtest folds of the selected method: one row per validated month. */
    static List<Map<String, String>> backtest(ReportChapterComposer.FactReader reader,
                                              String dept, String metric, List<String> months) {
        Map<String, Map<String, String>> byValidation = new LinkedHashMap<>();
        for (String month : months) {
            for (Map<String, String> raw : reader.rows(SHEET_BACKTEST, month)) {
                if (!dept.equals(raw.get("报告")) || !metric.equals(raw.get("指标"))) continue;
                if (!"是".equals(raw.get("入选"))) continue;
                String validation = raw.get("验证月");
                if (!previousMonth(validation).equals(raw.get("训练截止"))) continue;
                Map<String, String> row = new LinkedHashMap<>();
                row.put("方法", raw.get("候选方法"));
                row.put("入选", raw.get("入选"));
                row.put("训练截止", raw.get("训练截止"));
                row.put("验证月", validation);
                row.put("预测", raw.get("当时预测"));
                row.put("实际", raw.get("实际"));
                row.put("实际减预测", raw.get("误差"));
                byValidation.putIfAbsent(validation, row);
            }
        }
        return new ArrayList<>(byValidation.values());
    }

    /** Candidate comparison of one model: selected revision versus the carry-forward baseline. */
    static List<Map<String, String>> candidates(ReportChapterComposer.FactReader reader,
                                                String dept, String metric) {
        List<Map<String, String>> rows = new ArrayList<>();
        for (Map<String, String> raw : reader.rows(SHEET_SELECTION, null)) {
            if (!dept.equals(raw.get("部门")) || !metric.equals(raw.get("指标"))) continue;
            rows.add(candidateRow("新版（入选）", raw.get("新版MAE"), raw.get("有效期数")));
            rows.add(candidateRow("延续法", raw.get("延续MAE"), raw.get("有效期数")));
        }
        return rows;
    }

    /** Next-month deviation check: original versus optimized forecast against the actual. */
    static List<Map<String, String>> deviation(ReportChapterComposer.FactReader reader,
                                               String dept, String metric, List<String> months) {
        List<Map<String, String>> rows = new ArrayList<>();
        for (String month : months) {
            for (Map<String, String> raw : reader.rows(SHEET_DEVIATION, month)) {
                if (!dept.equals(raw.get("部门")) || !metric.equals(raw.get("指标"))) continue;
                Map<String, String> row = new LinkedHashMap<>();
                row.put("验证月", raw.get("验证月"));
                row.put("优化前", raw.get("原预测"));
                row.put("优化后", raw.get("新预测"));
                row.put("延续法", raw.get("延续法"));
                row.put("实际", raw.get("次月实际"));
                row.put("前绝对偏差", raw.get("原绝对偏差"));
                row.put("后绝对偏差", raw.get("绝对偏差"));
                rows.add(row);
            }
        }
        return rows;
    }

    /** Per-receivable recovery of prior-month overdue balances matched against current collections. */
    record Recovery(List<Map<String, String>> rows, Map<String, BigDecimal> byCustomer, BigDecimal total) {
    }

    static Recovery overdueRecovery(ReportChapterComposer.FactReader reader, String period) {
        String prior = previousMonth(period);
        Map<String, BigDecimal> collected = new LinkedHashMap<>();
        Map<String, String> collectionDate = new LinkedHashMap<>();
        for (Map<String, String> cash : reader.rows(SHEET_CASH, period)) {
            if (!CASH_BUSINESS_COLLECTION.equals(cash.get("业务类型"))) continue;
            String key = cash.get("应收记录编码");
            BigDecimal amount = num(cash.get("流入_元"));
            if (key == null || amount == null) continue;
            collected.merge(key, amount, BigDecimal::add);
            String date = cash.get("日期");
            if (date != null && date.compareTo(collectionDate.getOrDefault(key, "")) > 0) {
                collectionDate.put(key, date);
            }
        }
        List<Map<String, String>> rows = new ArrayList<>();
        Map<String, BigDecimal> byCustomer = new LinkedHashMap<>();
        BigDecimal total = ZERO;
        for (Map<String, String> aging : reader.rows(SHEET_RECEIVABLE, prior)) {
            BigDecimal overdue = num(aging.get("逾期余额_元"));
            if (overdue == null || overdue.compareTo(ZERO) <= 0) continue;
            String key = aging.get("应收记录编码");
            BigDecimal matched = collected.getOrDefault(key, ZERO);
            BigDecimal credited = overdue.min(matched);
            Map<String, String> row = new LinkedHashMap<>();
            row.put("应收记录编码", key);
            row.put("订单行编码", aging.get("订单行编码"));
            row.put("上月末逾期_元", text(overdue));
            row.put("本月匹配到账_元", text(matched));
            row.put("计入旧欠回收_元", text(credited));
            row.put("实际回款日", collectionDate.getOrDefault(key, NO_MATCH_LABEL));
            rows.add(row);
            String customer = aging.get("客户编码");
            byCustomer.merge(customer, credited, BigDecimal::add);
            total = total.add(credited);
        }
        return new Recovery(rows, byCustomer, total);
    }

    private static BigDecimal trailingCollectionRatio(ReportChapterComposer.FactReader reader,
                                                      String period, List<String> months) {
        List<String> eligible = months.stream().filter(month -> month.compareTo(period) <= 0)
                .sorted().toList();
        List<String> window = eligible.subList(Math.max(0, eligible.size() - 3), eligible.size());
        BigDecimal collected = ZERO;
        BigDecimal revenue = ZERO;
        int used = 0;
        for (String month : window) {
            Map<String, String> capital = firstRow(reader, SHEET_WORKING_CAPITAL, month);
            BigDecimal monthCollected = num(capital.get("本月回款"));
            BigDecimal monthRevenue = num(capital.get("确认收入"));
            if (monthCollected == null || monthRevenue == null) continue;
            collected = collected.add(monthCollected);
            revenue = revenue.add(monthRevenue);
            used++;
        }
        return used == 0 ? null : ratio(collected, revenue);
    }

    private static BigDecimal energyBudget(ReportChapterComposer.FactReader reader, String month,
                                           String energy) {
        for (Map<String, String> row : reader.rows(SHEET_ENERGY_BUDGET, month)) {
            if (energy.equals(row.get("能源"))) {
                return num(row.get("本月费用"));
            }
        }
        return null;
    }

    private static Map<String, String> firstRow(ReportChapterComposer.FactReader reader, String sheet,
                                                String month) {
        List<Map<String, String>> rows = reader.rows(sheet, month);
        return rows.isEmpty() ? Collections.emptyMap() : rows.getFirst();
    }

    private static Map<String, String> candidateRow(String method, String mae, String folds) {
        Map<String, String> row = new LinkedHashMap<>();
        row.put("候选方法", method);
        row.put("平均绝对误差", mae);
        row.put("验证月数", folds);
        return row;
    }

    private static BigDecimal money(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal multiply(BigDecimal... values) {
        BigDecimal result = BigDecimal.ONE;
        for (BigDecimal value : values) {
            if (value == null) return null;
            result = result.multiply(value);
        }
        return result;
    }

    private static BigDecimal sum(BigDecimal... values) {
        BigDecimal result = ZERO;
        for (BigDecimal value : values) {
            if (value == null) return null;
            result = result.add(value);
        }
        return result;
    }

    private static BigDecimal ratio(BigDecimal numerator, BigDecimal denominator) {
        if (numerator == null || denominator == null || denominator.compareTo(ZERO) == 0) {
            return null;
        }
        return numerator.divide(denominator, CALC_SCALE, RoundingMode.HALF_UP);
    }

    private static BigDecimal num(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return new BigDecimal(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String text(BigDecimal value) {
        return value == null ? "" : value.stripTrailingZeros().toPlainString();
    }

    private static String previousMonth(String period) {
        return YearMonth.parse(period).minusMonths(1).toString();
    }
}
