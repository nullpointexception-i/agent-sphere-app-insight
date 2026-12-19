package com.buukle.agent.insight.module.dataset.mapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Builds the monthly-source candidate query from one required-field definition.
 *
 * <p>The OR field list and the per-entity required-field counts are generated from the
 * same {@link #REQUIRED_FIELDS} table, so adding a required field edits one place only.</p>
 */
public final class MonthlySourceSql {

    /** One required semantic field, with optional unit and data-type constraints. */
    record RequiredField(String semanticField, String unit, String dataType) {

        String predicate() {
            StringBuilder predicate = new StringBuilder();
            if (unit != null) {
                predicate.append("m.unit = '").append(unit).append("' AND ");
            }
            if (dataType != null) {
                predicate.append("m.data_type = '").append(dataType).append("' AND ");
            }
            predicate.append("m.semantic_field = '").append(semanticField).append("'");
            return unit == null && dataType == null ? predicate.toString() : "(" + predicate + ")";
        }
    }

    private static final String CNY = "CNY";
    private static final String NUMBER = "NUMBER";

    /** Single source of truth: entity -> required identity-mapped fields. */
    static final Map<String, List<RequiredField>> REQUIRED_FIELDS = requiredFields();

    private MonthlySourceSql() {
    }

    private static Map<String, List<RequiredField>> requiredFields() {
        Map<String, List<RequiredField>> fields = new LinkedHashMap<>();
        fields.put("sales", List.of(
                new RequiredField("product_code", null, null),
                new RequiredField("order_no", null, null),
                new RequiredField("user_id", null, null),
                new RequiredField("gross_gmv", CNY, null),
                new RequiredField("refund_amount", CNY, null)));
        fields.put("cost", List.of(
                new RequiredField("product_code", null, null),
                new RequiredField("material_cost", CNY, null),
                new RequiredField("labor_cost", CNY, null),
                new RequiredField("manufacturing_overhead", CNY, null)));
        fields.put("expense", List.of(
                new RequiredField("expense_subject", null, null),
                new RequiredField("expense_type", null, null),
                new RequiredField("expense_amount", CNY, null)));
        fields.put("after_sales", List.of(
                new RequiredField("after_sales_fee", CNY, null)));
        fields.put("inventory", List.of(
                new RequiredField("opening_inventory", CNY, null),
                new RequiredField("closing_inventory", CNY, null)));
        fields.put("picking", List.of(
                new RequiredField("picking_lines", null, NUMBER),
                new RequiredField("picking_error_lines", null, NUMBER)));
        fields.put("budget", List.of(
                new RequiredField("budget_metric", null, null),
                new RequiredField("budget_target", CNY, null)));
        return fields;
    }

    /** OR disjuncts selecting the identity-mapped required fields of each entity. */
    static String requiredFieldConditions() {
        return REQUIRED_FIELDS.entrySet().stream()
                .map(entry -> "(d.entity = '" + entry.getKey() + "' AND ("
                        + entry.getValue().stream().map(RequiredField::predicate)
                        .collect(Collectors.joining(" OR ")) + "))")
                .collect(Collectors.joining(" OR\n                        "));
    }

    /** Required-field counts derived from the same definition as the OR list. */
    static String requiredFieldCounts() {
        return REQUIRED_FIELDS.entrySet().stream()
                .map(entry -> "WHEN '" + entry.getKey() + "' THEN " + entry.getValue().size())
                .collect(Collectors.joining(" "));
    }

    /** Candidate query for one tenant and month; parameters stay bound via #{tenant}/#{asOf}. */
    public static String candidates() {
        return """
                WITH candidates AS (
                    SELECT v.id, v.version, d.entity, v.row_count, f.batch_id, f.id AS file_id, f.file_name,
                           f.sales_mapping ->> 'sheet' AS sheet_name
                """ + MonthlySourceMapper.REVIEWED + """
                    AND v.as_of = #{asOf}
                    AND NOT EXISTS (SELECT 1 FROM insight_quality_check q WHERE q.tenant_id = v.tenant_id
                        AND q.dataset_version_id = v.id AND NOT q.delete_flag AND q.status <> 'PASS')
                    AND (SELECT COUNT(*) FROM insight_field_mapping m WHERE m.tenant_id = v.tenant_id
                        AND m.dataset_version_id = v.id AND NOT m.delete_flag AND m.entity = d.entity
                        AND m.semantic_field = m.physical_column AND (
                            """ + requiredFieldConditions() + """
                        )) = CASE d.entity """ + " " + requiredFieldCounts() + """
                     END
                )
                SELECT c.id, c.version, c.entity AS table_type, c.row_count, fact.amount,
                       c.batch_id, c.file_id, c.file_name, c.sheet_name,
                       NULL::bigint AS row_delta, NULL::numeric AS amount_delta, FALSE AS carried
                FROM candidates c
                JOIN LATERAL (
                    SELECT count(*) AS rows, count(total) AS complete, sum(total) AS amount FROM (
                        SELECT CASE c.entity
                            WHEN 'sales' THEN (data ->> 'gross_gmv')::numeric - (data ->> 'refund_amount')::numeric
                            WHEN 'cost' THEN (data ->> 'material_cost')::numeric + (data ->> 'labor_cost')::numeric
                                + (data ->> 'manufacturing_overhead')::numeric
                            WHEN 'inventory' THEN ((data ->> 'opening_inventory')::numeric
                                + (data ->> 'closing_inventory')::numeric) / 2
                            WHEN 'picking' THEN CASE WHEN (data ->> 'picking_error_lines')::numeric
                                BETWEEN 0 AND (data ->> 'picking_lines')::numeric THEN (data ->> 'picking_lines')::numeric END
                            WHEN 'expense' THEN (data ->> 'expense_amount')::numeric
                            WHEN 'after_sales' THEN (data ->> 'after_sales_fee')::numeric
                            WHEN 'budget' THEN (data ->> 'budget_target')::numeric
                            END AS total
                        FROM insight_dataset_row
                        WHERE tenant_id = #{tenant} AND dataset_version_id = c.id AND NOT delete_flag
                            AND CASE c.entity
                                WHEN 'expense' THEN NULLIF(data ->> 'expense_subject', '') IS NOT NULL
                                                 AND NULLIF(data ->> 'expense_type', '') IS NOT NULL
                                WHEN 'after_sales' THEN TRUE
                                WHEN 'inventory' THEN TRUE
                                WHEN 'picking' THEN TRUE
                                WHEN 'budget' THEN NULLIF(data ->> 'budget_metric', '') IS NOT NULL
                                ELSE NULLIF(data ->> 'product_code', '') IS NOT NULL END
                            AND (NOT jsonb_exists(data, 'business_date') OR
                                 substring(data ->> 'business_date', 1, 7) = to_char(#{asOf}::date, 'YYYY-MM'))
                    ) amounts
                ) fact ON fact.rows = c.row_count AND fact.complete = c.row_count
                ORDER BY c.entity, c.id DESC
                """;
    }
}
