package com.buukle.agent.insight.module.metric;

import java.util.List;

/** A topic analysis tab: KPI metrics with drills plus a list of typed charts. */
public record LedgerTopicSpec(String key, String name, List<Kpi> kpis, List<Kpi> minis, List<Chart> charts) {
    public LedgerTopicSpec {
        kpis = kpis == null ? List.of() : List.copyOf(kpis);
        minis = minis == null ? List.of() : List.copyOf(minis);
        charts = charts == null ? List.of() : List.copyOf(charts);
    }
    public record Kpi(String code, String drill, String basis, String name) {
    }
    /**
     * Chart declaration. bar/donut use groupField+valueField; dualbar adds comparePrior;
     * heatmap uses groupField(row)+groupField2(col)+numField/denField; waterfall uses sheet only;
     * contrib lists per-customer margin/fee/contribution; planbar uses valueField(actual)+
     * numField(plan); abnormal uses colLabels(raw type -> short label)+totalLabel.
     * drillPrefix builds per-row/per-cell drill keys.
     */
    public record Chart(String type, String title, String sheet, String groupField,
                        String valueField, String monthColumn, String drill,
                        String groupField2, String numField, String denField, boolean comparePrior,
                        String drillPrefix, String code, Integer window, String note,
                        boolean joinCustomer, java.util.List<String> codes,
                        java.util.Map<String, String> colLabels, String totalLabel, String unit,
                        boolean complement, java.util.List<String> colors,
                        java.util.List<String> groupOrder, boolean wide,
                        boolean countRows, java.util.Map<String, String> groupLabels) {
    }
}
