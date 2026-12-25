package com.buukle.agent.insight.pack;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Guards the report-input bindings added for monthly report generation (ticket 01). */
class ReportInputBindingsTest {

    private static final List<String> REPORT_INPUT_CODES = List.of(
            "improvement_action_track", "sim_improvement_item", "issue_evidence", "management_meeting_minute",
            "annual_department_goal", "sales_budget", "rolling_forecast_assumption",
            "forecast_actual_basis", "forecast_model_recompute", "forecast_backtest_detail",
            "next_month_deviation_check", "model_selection_eval", "promotion_conversion", "supplier_monthly_assessment",
            "forecast_actual_compare", "attendance_shift_record", "three_scenario_assumption", "working_capital_indicator", "collection_commitment_sim",
            "revenue_gap_sim_attribution", "sales_expense_collection", "channel_attribution_ledger",
            "energy_collection_budget", "quality_expense_detail", "full_inventory_batch",
            "inventory_disposal_plan", "material_stock_param", "stocking_plan_compare",
            "sales_forecast_version", "production_schedule_plan", "plan_adjustment",
            "maintenance_downtime", "equipment_upkeep",
            "product_sales_budget_bridge", "customer_lifecycle", "delivery_completion_ledger",
            "trial_lifecycle", "manufacturing_management_settlement", "unit_cost_driver",
            "signoff_material_driver", "material_saving_method", "saving_project_ledger",
            "project_benefit_monthly", "equipment_operation_log", "oee_sim_target_compare",
            "six_big_losses", "abnormal_hours_supplement", "work_order_abnormal_class");

    private static final List<String> PHASE23_LEDGER_CODES = List.of(
            "receivable_invoice_collection", "finished_goods_inventory_flow", "material_issue_standard",
            "batch_aging_disposal", "incoming_inspection", "engineering_change");

    private static final List<String> EXCLUDED_SHEETS = List.of(
            "月度管理损益", "单位制造成本依据", "月报章节索引", "月报计算底稿",
            "指标复算", "指标月值", "原版预测存档", "原版回测存档");

    private PackManifest manifest;

    @BeforeEach
    void setUp() {
        PackRegistry registry = new PackRegistry(new DefaultResourceLoader());
        registry.load();
        manifest = registry.require("operations-ledger");
    }

    @Test
    void bindsAllReportInputSheetsWithDeclaredNature() {
        assertThat(manifest.datasets()).hasSize(100);
        Set<String> codes = new HashSet<>();
        for (PackManifest.DatasetBinding binding : manifest.datasets()) {
            assertThat(codes.add(binding.objectType())).isTrue();
            assertThat(binding.natureOrDefault()).isNotNull();
        }
        for (String code : concat(REPORT_INPUT_CODES, PHASE23_LEDGER_CODES)) {
            PackManifest.DatasetBinding binding = manifest.datasets().stream()
                    .filter(candidate -> code.equals(candidate.objectType()))
                    .findFirst().orElse(null);
            assertThat(binding).as(code).isNotNull();
            assertThat(manifest.objectTypes().stream()
                    .anyMatch(type -> code.equals(type.code()))).as(code).isTrue();
        }
    }

    @Test
    void marksSimulatedAndVerificationSheetsAwayFromBusinessFacts() {
        assertThat(natureOf("sim_improvement_item")).isEqualTo(PackDataNature.SIMULATED_SUPPLEMENT);
        assertThat(natureOf("sales_budget")).isEqualTo(PackDataNature.SIMULATED_SUPPLEMENT);
        assertThat(natureOf("three_scenario_assumption")).isEqualTo(PackDataNature.SIMULATED_SUPPLEMENT);
        assertThat(natureOf("forecast_backtest_detail")).isEqualTo(PackDataNature.MODEL_VERIFICATION);
        assertThat(natureOf("improvement_action_track")).isEqualTo(PackDataNature.REGISTRATION);
        assertThat(natureOf("annual_department_goal")).isEqualTo(PackDataNature.REGISTRATION);
        assertThat(natureOf("promotion_conversion")).isEqualTo(PackDataNature.BUSINESS);
        assertThat(natureOf("sales_order_detail")).isEqualTo(PackDataNature.BUSINESS);
        assertThat(natureOf("unit_cost_driver")).isEqualTo(PackDataNature.SIMULATED_SUPPLEMENT);
        assertThat(natureOf("delivery_completion_ledger")).isEqualTo(PackDataNature.SIMULATED_SUPPLEMENT);
        assertThat(natureOf("receivable_invoice_collection")).isEqualTo(PackDataNature.BUSINESS);
        assertThat(natureOf("incoming_inspection")).isEqualTo(PackDataNature.BUSINESS);
    }

    @Test
    void bindsForecastByCutoffMonthAndMapsForecastCodes() {
        PackManifest.DatasetBinding forecast = manifest.datasets().stream()
                .filter(binding -> "forecast_model_recompute".equals(binding.objectType()))
                .findFirst().orElseThrow();
        assertThat(forecast.periodField()).isEqualTo("截止月");
        assertThat(manifest.forecastMetricCodes())
                .containsEntry("OUTPUT", "MFG_OUTPUT")
                .containsEntry("UNIT_COST", "UNIT_MFG")
                .containsEntry("OTIF", "DUE_LINE_OTIF");
    }

    @Test
    void namespacesSpecialtyAndSectorComponentKeys() {
        assertThat(componentKeys("dept_D06")).containsExactly(
                "mfg-overview", "mfg-production", "mfg-margin", "mfg-quality", "mfg-actions");
        assertThat(componentKeys("sector_sales")).containsExactly(
                "sector-revenue", "sector-contribution", "sector-cash", "sector-overdue", "sector-review");
        assertThat(componentKeys("sector_rd")).containsExactly(
                "sector-investment", "sector-trial", "sector-review");
        assertThat(componentKeys("sector_production")).containsExactly(
                "sector-output", "sector-cost", "sector-power", "sector-review");
        assertThat(componentKeys("dept_D01")).containsExactly(
                "sales-overview", "sales-products", "sales-margin", "sales-expense",
                "sales-ar", "sales-inventory", "sales-forecast", "sales-plan");
    }

    private List<String> componentKeys(String perspective) {
        return manifest.reportTemplates().stream()
                .filter(template -> perspective.equals(template.code()))
                .findFirst().orElseThrow().chapters().stream()
                .map(PackManifest.ReportChapter::componentKey)
                .toList();
    }

    private static List<String> concat(List<String> a, List<String> b) {
        java.util.List<String> all = new java.util.ArrayList<>(a);
        all.addAll(b);
        return all;
    }

    @Test
    void keepsPrecomputedAndDevSheetsOutOfTheMart() {
        Set<String> sheets = new HashSet<>();
        for (PackManifest.DatasetBinding binding : manifest.datasets()) {
            assertThat(sheets.add(binding.sheetName())).isTrue();
        }
        for (String excluded : EXCLUDED_SHEETS) {
            assertThat(sheets).doesNotContain(excluded);
        }
    }

    private PackDataNature natureOf(String code) {
        return manifest.datasets().stream()
                .filter(binding -> code.equals(binding.objectType()))
                .findFirst().orElseThrow().natureOrDefault();
    }
}
