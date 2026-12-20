package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.report.dto.ReportPerspectiveVO;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The approved monthly-report perspectives, chapter order and metric dependencies. */
public final class ReportPerspectiveCatalog {

    public static final String ENTERPRISE = "ENTERPRISE";
    public static final String SALES = "SALES";
    public static final String ORDER_VALUE = "ORDER_VALUE";
    public static final String MANUFACTURING = "MANUFACTURING";
    public static final String ENTERPRISE_SCOPE = "ALL";

    public static final String SALES_REVENUE = "SALES_REVENUE";
    public static final String DIRECT_COST = "DIRECT_COST";
    public static final String GROSS_MARGIN = "GROSS_MARGIN";
    public static final String VARIABLE_COST = "VARIABLE_COST";
    public static final String EXPENSE_RATE = "EXPENSE_RATE";
    public static final String OPERATING_PROFIT = "OPERATING_PROFIT";
    public static final String REFUND_RATE = "REFUND_RATE";
    public static final String REPURCHASE_RATE = "REPURCHASE_RATE";
    public static final String INVENTORY_TURNOVER_DAYS = "INVENTORY_TURNOVER_DAYS";
    public static final String PICKING_ACCURACY = "PICKING_ACCURACY";
    public static final String SKU_AVG_CONTRIBUTION = "SKU_AVG_CONTRIBUTION";
    public static final String SALES_REVENUE_ATTAINMENT = "SALES_REVENUE_ATTAINMENT";
    public static final String OPERATING_PROFIT_ATTAINMENT = "OPERATING_PROFIT_ATTAINMENT";

    private static final String OPERATIONS_OVERVIEW = "OPERATIONS_OVERVIEW";
    private static final String PROFIT_BREAKDOWN = "PROFIT_BREAKDOWN";
    private static final String BUDGET_ATTAINMENT = "BUDGET_ATTAINMENT";
    private static final String ORDERS_AND_USERS = "ORDERS_AND_USERS";
    private static final String INVENTORY_AND_FULFILLMENT = "INVENTORY_AND_FULFILLMENT";
    private static final String KEY_CHANGES = "KEY_CHANGES";
    private static final String REVENUE_AND_BUDGET = "REVENUE_AND_BUDGET";
    private static final String REFUNDS_AND_REPURCHASE = "REFUNDS_AND_REPURCHASE";
    private static final String PRODUCT_CONTRIBUTION = "PRODUCT_CONTRIBUTION";
    private static final String SALES_REVIEW = "SALES_REVIEW";
    private static final String COST_OVERVIEW = "COST_OVERVIEW";
    private static final String COST_COMPONENTS = "COST_COMPONENTS";
    private static final String COST_AND_MARGIN = "COST_AND_MARGIN";
    private static final String INVENTORY_AND_PICKING = "INVENTORY_AND_PICKING";
    private static final String EXCEPTION_REVIEW = "EXCEPTION_REVIEW";
    private static final String ORDER_VALUE_METRIC = "AOV";

    private static final List<ReportPerspectiveVO> PERSPECTIVES = List.of(
            new ReportPerspectiveVO(ENTERPRISE, List.of(OPERATIONS_OVERVIEW, PROFIT_BREAKDOWN,
                    BUDGET_ATTAINMENT, ORDERS_AND_USERS, INVENTORY_AND_FULFILLMENT, KEY_CHANGES)),
            new ReportPerspectiveVO(SALES, List.of(REVENUE_AND_BUDGET, ORDER_VALUE,
                    REFUNDS_AND_REPURCHASE, PRODUCT_CONTRIBUTION, SALES_REVIEW)),
            new ReportPerspectiveVO(MANUFACTURING, List.of(COST_OVERVIEW, COST_COMPONENTS,
                    COST_AND_MARGIN, INVENTORY_AND_PICKING, EXCEPTION_REVIEW)));

    private static final Map<String, Map<String, List<String>>> METRICS = metrics();
    private static final Set<String> SUMMARY_CHAPTERS = Set.of(KEY_CHANGES, SALES_REVIEW, EXCEPTION_REVIEW);

    private ReportPerspectiveCatalog() {
    }

    public static List<ReportPerspectiveVO> perspectives() {
        return PERSPECTIVES;
    }

    /** Summary chapters aggregate every selected chapter's metrics and cap their KPI row. */
    public static boolean isSummary(String section) {
        return SUMMARY_CHAPTERS.contains(section);
    }

    public static ReportPerspectiveVO require(String code) {
        if (code == null) {
            throw new IllegalArgumentException("select a monthly report perspective");
        }
        return PERSPECTIVES.stream()
                .filter(item -> item.code().equals(code.trim().toUpperCase()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("select a monthly report perspective"));
    }

    /** Return the metric dependencies for one chapter and the final selected outline. */
    public static List<String> metrics(String perspective, String section, List<String> selectedSections) {
        ReportPerspectiveVO view = require(perspective);
        if (!view.sections().contains(section)) {
            throw new IllegalArgumentException("chapter does not belong to the selected perspective");
        }
        Map<String, List<String>> byChapter = METRICS.get(view.code());
        if (!SUMMARY_CHAPTERS.contains(section)) {
            return byChapter.getOrDefault(section, List.of());
        }
        LinkedHashSet<String> required = new LinkedHashSet<>();
        List<String> selected = selectedSections == null ? List.of() : selectedSections;
        for (String selectedSection : selected) {
            if (!section.equals(selectedSection)) {
                required.addAll(byChapter.getOrDefault(selectedSection, List.of()));
            }
        }
        return List.copyOf(required);
    }

    /** Return all metric dependencies required by the final, ordered outline. */
    public static List<String> requiredMetrics(String perspective, List<String> sections) {
        LinkedHashSet<String> required = new LinkedHashSet<>();
        List<String> selected = sections == null ? List.of() : sections;
        for (String section : selected) {
            required.addAll(metrics(perspective, section, selected));
        }
        return List.copyOf(required);
    }

    private static Map<String, Map<String, List<String>>> metrics() {
        Map<String, Map<String, List<String>>> result = new LinkedHashMap<>();
        result.put(ENTERPRISE, chapterMap(
                entry(OPERATIONS_OVERVIEW, SALES_REVENUE, OPERATING_PROFIT, GROSS_MARGIN, EXPENSE_RATE),
                entry(PROFIT_BREAKDOWN, SALES_REVENUE, DIRECT_COST, VARIABLE_COST, OPERATING_PROFIT),
                entry(BUDGET_ATTAINMENT, SALES_REVENUE_ATTAINMENT, OPERATING_PROFIT_ATTAINMENT),
                entry(ORDERS_AND_USERS, ORDER_VALUE_METRIC, REFUND_RATE, REPURCHASE_RATE, SKU_AVG_CONTRIBUTION),
                entry(INVENTORY_AND_FULFILLMENT, INVENTORY_TURNOVER_DAYS, PICKING_ACCURACY),
                entry(KEY_CHANGES)));
        result.put(SALES, chapterMap(
                entry(REVENUE_AND_BUDGET, SALES_REVENUE, SALES_REVENUE_ATTAINMENT),
                entry(ORDER_VALUE, ORDER_VALUE_METRIC),
                entry(REFUNDS_AND_REPURCHASE, REFUND_RATE, REPURCHASE_RATE),
                entry(PRODUCT_CONTRIBUTION, SKU_AVG_CONTRIBUTION),
                entry(SALES_REVIEW, SALES_REVENUE, ORDER_VALUE_METRIC, REFUND_RATE, REPURCHASE_RATE,
                        SKU_AVG_CONTRIBUTION, SALES_REVENUE_ATTAINMENT)));
        result.put(MANUFACTURING, chapterMap(
                entry(COST_OVERVIEW, DIRECT_COST),
                entry(COST_COMPONENTS, DIRECT_COST),
                entry(COST_AND_MARGIN, DIRECT_COST, GROSS_MARGIN),
                entry(INVENTORY_AND_PICKING, INVENTORY_TURNOVER_DAYS, PICKING_ACCURACY),
                entry(EXCEPTION_REVIEW, DIRECT_COST, GROSS_MARGIN, INVENTORY_TURNOVER_DAYS, PICKING_ACCURACY)));
        return Collections.unmodifiableMap(result);
    }

    @SafeVarargs
    private static Map<String, List<String>> chapterMap(Map.Entry<String, List<String>>... entries) {
        Map<String, List<String>> result = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> entry : entries) {
            result.put(entry.getKey(), entry.getValue());
        }
        return Collections.unmodifiableMap(result);
    }

    private static Map.Entry<String, List<String>> entry(String chapter, String... metrics) {
        List<String> values = new ArrayList<>(List.of(metrics));
        return Map.entry(chapter, List.copyOf(values));
    }
}
