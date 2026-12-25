package com.buukle.agent.insight.module.dataset.mapper;

import java.util.Map;

/**
 * Builds parameterized JSONB aggregate statements for the ledger compute provider.
 *
 * <p>Rows are read from the published versions of one sheet (matched by dataset name) and
 * attributed to a business month by the leading seven characters of a month or ISO-date
 * column. Filter columns and values stay bound; the operator is chosen from a fixed whitelist.
 * Numeric sums guard the cast so text key columns never break a count aggregate.</p>
 */
public final class LedgerRowSql {

    private static final String EQ = "EQ";
    private static final String NE = "NE";
    private static final String NUMERIC = "^-?[0-9]+(\\.[0-9]+)?$";

    private LedgerRowSql() {
    }

    public static String aggregate(Map<String, Object> params) {
        return select(params, false);
    }

    public static String aggregateMonths(Map<String, Object> params) {
        return select(params, true);
    }

    private static String select(Map<String, Object> params, boolean months) {
        String op = operator(params.get("filterOp"));
        StringBuilder sb = new StringBuilder("<script>");
        sb.append("SELECT COUNT(*) AS rowCount, ");
        sb.append("COALESCE(SUM(CASE WHEN r.data ->> #{field} ~ '" + NUMERIC + "' ");
        sb.append("THEN CAST(r.data ->> #{field} AS numeric) END), 0) AS sum, ");
        sb.append("COUNT(DISTINCT NULLIF(r.data ->> #{field}, '')) AS distinctCount ");
        sb.append(from());
        sb.append("WHERE r.tenant_id = #{tenant} AND NOT r.delete_flag ");
        sb.append(monthFilter(months));
        sb.append(filter(params, op));
        sb.append("</script>");
        return sb.toString();
    }

    public static String groupSum(Map<String, Object> params) {
        StringBuilder sb = new StringBuilder("<script>");
        sb.append("SELECT r.data ->> #{groupField} AS name, ");
        sb.append("COALESCE(SUM(CAST(NULLIF(r.data ->> #{valueField}, '') AS numeric)), 0) AS value ");
        sb.append(from());
        sb.append("WHERE r.tenant_id = #{tenant} AND NOT r.delete_flag ");
        sb.append(monthFilter(false));
        sb.append("GROUP BY 1 ORDER BY 2 DESC");
        sb.append("</script>");
        return sb.toString();
    }

    /** Row counts grouped by a dimension column for one business month (batch counts). */
    public static String groupCount(Map<String, Object> params) {
        StringBuilder sb = new StringBuilder("<script>");
        sb.append("SELECT r.data ->> #{groupField} AS name, COUNT(*) AS value ");
        sb.append(from());
        sb.append("WHERE r.tenant_id = #{tenant} AND NOT r.delete_flag ");
        sb.append(monthFilter(false));
        sb.append("GROUP BY 1 ORDER BY 2 DESC");
        sb.append("</script>");
        return sb.toString();
    }

    public static String drillRows(Map<String, Object> params) {
        String op = operator(params.get("filterOp"));
        StringBuilder sb = new StringBuilder("<script>");
        sb.append("SELECT r.data::text ");
        sb.append(from());
        sb.append("WHERE r.tenant_id = #{tenant} AND NOT r.delete_flag ");
        sb.append(monthFilter(false));
        sb.append(filter(params, op));
        sb.append("ORDER BY r.row_no");
        sb.append("</script>");
        return sb.toString();
    }

    public static String maxRatio(Map<String, Object> params) {
        StringBuilder sb = new StringBuilder("<script>");
        sb.append("SELECT MAX(CAST(NULLIF(r.data ->> #{numField}, '') AS numeric) ");
        sb.append("/ NULLIF(CAST(NULLIF(r.data ->> #{denField}, '') AS numeric), 0)) ");
        sb.append(from());
        sb.append("WHERE r.tenant_id = #{tenant} AND NOT r.delete_flag ");
        sb.append(monthFilter(false));
        sb.append("AND CAST(NULLIF(r.data ->> #{denField}, '') AS numeric) &gt; 0 ");
        sb.append("</script>");
        return sb.toString();
    }

    public static String groupMatrix(Map<String, Object> params) {
        StringBuilder sb = new StringBuilder("<script>");
        sb.append("SELECT r.data ->> #{rowField} AS rowKey, r.data ->> #{colField} AS colKey, ");
        sb.append("SUM(CASE WHEN r.data ->> #{numField} ~ '" + NUMERIC + "' THEN CAST(r.data ->> #{numField} AS numeric) END) ");
        sb.append("/ NULLIF(SUM(CASE WHEN r.data ->> #{denField} ~ '" + NUMERIC + "' THEN CAST(r.data ->> #{denField} AS numeric) END), 0) AS value ");
        sb.append(from());
        sb.append("WHERE r.tenant_id = #{tenant} AND NOT r.delete_flag ");
        sb.append(monthFilter(false));
        sb.append("GROUP BY 1, 2");
        sb.append("</script>");
        return sb.toString();
    }

    public static String customerProductMargin(Map<String, Object> params) {
        StringBuilder sb = new StringBuilder("<script>");
        sb.append("WITH oc AS (SELECT r.data AS data FROM insight_dataset_row r ");
        sb.append("JOIN insight_dataset_version v ON v.id = r.dataset_version_id AND v.tenant_id = r.tenant_id AND v.status = 'PUBLISHED' AND NOT v.delete_flag ");
        sb.append("JOIN insight_dataset d ON d.id = v.dataset_id AND d.tenant_id = v.tenant_id AND d.name = '订单贡献核算' AND NOT d.delete_flag ");
        sb.append("WHERE r.tenant_id = #{tenant} AND NOT r.delete_flag AND substring(r.data ->> '期间', 1, 7) = #{period}), ");
        sb.append("sod AS (SELECT r.data AS data FROM insight_dataset_row r ");
        sb.append("JOIN insight_dataset_version v ON v.id = r.dataset_version_id AND v.tenant_id = r.tenant_id AND v.status = 'PUBLISHED' AND NOT v.delete_flag ");
        sb.append("JOIN insight_dataset d ON d.id = v.dataset_id AND d.tenant_id = v.tenant_id AND d.name = '销售订单明细' AND NOT d.delete_flag ");
        sb.append("WHERE r.tenant_id = #{tenant} AND NOT r.delete_flag), ");
        sb.append("prod AS (SELECT r.data AS data FROM insight_dataset_row r ");
        sb.append("JOIN insight_dataset_version v ON v.id = r.dataset_version_id AND v.tenant_id = r.tenant_id AND v.status = 'PUBLISHED' AND NOT v.delete_flag ");
        sb.append("JOIN insight_dataset d ON d.id = v.dataset_id AND d.tenant_id = v.tenant_id AND d.name = '产品档案' AND NOT d.delete_flag ");
        sb.append("WHERE r.tenant_id = #{tenant} AND NOT r.delete_flag), ");
        sb.append("cust AS (SELECT r.data AS data FROM insight_dataset_row r ");
        sb.append("JOIN insight_dataset_version v ON v.id = r.dataset_version_id AND v.tenant_id = r.tenant_id AND v.status = 'PUBLISHED' AND NOT v.delete_flag ");
        sb.append("JOIN insight_dataset d ON d.id = v.dataset_id AND d.tenant_id = v.tenant_id AND d.name = '客户档案' AND NOT d.delete_flag ");
        sb.append("WHERE r.tenant_id = #{tenant} AND NOT r.delete_flag) ");
        sb.append("SELECT oc.data ->> '产品编码' AS rowKey, sod.data ->> '客户编码' AS colKey, ");
        sb.append("SUM(CAST(NULLIF(oc.data ->> '净收入_元', '') AS numeric) - CAST(NULLIF(oc.data ->> '销售成本_元', '') AS numeric)) ");
        sb.append("/ NULLIF(SUM(CAST(NULLIF(oc.data ->> '净收入_元', '') AS numeric)), 0) AS value, ");
        sb.append("MAX(prod.data ->> '产品名称') AS rowName, MAX(cust.data ->> '客户名称') AS colName ");
        sb.append("FROM oc JOIN sod ON sod.data ->> '订单行编码' = oc.data ->> '订单行编码' ");
        sb.append("LEFT JOIN prod ON prod.data ->> '产品编码' = oc.data ->> '产品编码' ");
        sb.append("LEFT JOIN cust ON cust.data ->> '客户编码' = sod.data ->> '客户编码' ");
        sb.append("GROUP BY oc.data ->> '产品编码', sod.data ->> '客户编码'");
        sb.append("</script>");
        return sb.toString();
    }

    public static String productBridge(Map<String, Object> params) {
        StringBuilder sb = new StringBuilder("<script>");
        sb.append("SELECT r.data ->> '产品编码' AS product, ");
        sb.append("COALESCE(SUM(CAST(NULLIF(r.data ->> '销售数量_台', '') AS numeric)), 0) AS qty, ");
        sb.append("COALESCE(SUM(CAST(NULLIF(r.data ->> '净收入_元', '') AS numeric)), 0) AS revenue, ");
        sb.append("COALESCE(SUM(CAST(NULLIF(r.data ->> '材料成本_元', '') AS numeric)), 0) AS material, ");
        sb.append("COALESCE(SUM(CAST(NULLIF(r.data ->> '人工成本_元', '') AS numeric)), 0) AS labor, ");
        sb.append("COALESCE(SUM(CAST(NULLIF(r.data ->> '制造费用_元', '') AS numeric)), 0) AS overhead ");
        sb.append(fromNamed("订单贡献核算"));
        sb.append("WHERE r.tenant_id = #{tenant} AND NOT r.delete_flag ");
        sb.append("AND substring(r.data ->> '期间', 1, 7) = #{period} ");
        sb.append("GROUP BY r.data ->> '产品编码'");
        sb.append("</script>");
        return sb.toString();
    }

    public static String drillRowsJoined(Map<String, Object> params) {
        String op = operator(params.get("filterOp"));
        StringBuilder sb = new StringBuilder("<script>");
        sb.append("SELECT r.data::text ");
        sb.append(from());
        sb.append("WHERE r.tenant_id = #{tenant} AND NOT r.delete_flag ");
        sb.append(monthFilter(false));
        sb.append(filter(params, op));
        sb.append("AND EXISTS (SELECT 1 FROM insight_dataset_row j ");
        sb.append("JOIN insight_dataset_version jv ON jv.id = j.dataset_version_id ");
        sb.append("AND jv.tenant_id = j.tenant_id AND jv.status = 'PUBLISHED' AND NOT jv.delete_flag ");
        sb.append("JOIN insight_dataset jd ON jd.id = jv.dataset_id AND jd.tenant_id = jv.tenant_id ");
        sb.append("AND jd.name = #{joinSheet} AND NOT jd.delete_flag ");
        sb.append("WHERE j.tenant_id = r.tenant_id AND NOT j.delete_flag ");
        sb.append("AND j.data ->> #{joinOn} = r.data ->> #{joinOn} ");
        sb.append("AND j.data ->> #{joinFilterColumn} = #{joinFilterValue}) ");
        sb.append("ORDER BY r.row_no");
        sb.append("</script>");
        return sb.toString();
    }

    public static String customerContribution(Map<String, Object> params) {
        StringBuilder sb = new StringBuilder("<script>");
        sb.append("WITH oc AS (SELECT r.data AS data FROM insight_dataset_row r ");
        sb.append("JOIN insight_dataset_version v ON v.id = r.dataset_version_id AND v.tenant_id = r.tenant_id AND v.status = 'PUBLISHED' AND NOT v.delete_flag ");
        sb.append("JOIN insight_dataset d ON d.id = v.dataset_id AND d.tenant_id = v.tenant_id AND d.name = '订单贡献核算' AND NOT d.delete_flag ");
        sb.append("WHERE r.tenant_id = #{tenant} AND NOT r.delete_flag AND substring(r.data ->> '期间', 1, 7) = #{period}), ");
        sb.append("sod AS (SELECT r.data AS data FROM insight_dataset_row r ");
        sb.append("JOIN insight_dataset_version v ON v.id = r.dataset_version_id AND v.tenant_id = r.tenant_id AND v.status = 'PUBLISHED' AND NOT v.delete_flag ");
        sb.append("JOIN insight_dataset d ON d.id = v.dataset_id AND d.tenant_id = v.tenant_id AND d.name = '销售订单明细' AND NOT d.delete_flag ");
        sb.append("WHERE r.tenant_id = #{tenant} AND NOT r.delete_flag), ");
        sb.append("cust AS (SELECT r.data AS data FROM insight_dataset_row r ");
        sb.append("JOIN insight_dataset_version v ON v.id = r.dataset_version_id AND v.tenant_id = r.tenant_id AND v.status = 'PUBLISHED' AND NOT v.delete_flag ");
        sb.append("JOIN insight_dataset d ON d.id = v.dataset_id AND d.tenant_id = v.tenant_id AND d.name = '客户档案' AND NOT d.delete_flag ");
        sb.append("WHERE r.tenant_id = #{tenant} AND NOT r.delete_flag) ");
        sb.append("SELECT sod.data ->> '客户编码' AS customer, MAX(cust.data ->> '客户名称') AS name, ");
        sb.append("COALESCE(SUM(CAST(NULLIF(oc.data ->> '毛利_元', '') AS numeric)), 0) AS margin, ");
        sb.append("COALESCE(SUM(COALESCE(CAST(NULLIF(oc.data ->> '平台费_元', '') AS numeric), 0) ");
        sb.append("+ COALESCE(CAST(NULLIF(oc.data ->> '推广费_元', '') AS numeric), 0) ");
        sb.append("+ COALESCE(CAST(NULLIF(oc.data ->> '普通运费_元', '') AS numeric), 0) ");
        sb.append("+ COALESCE(CAST(NULLIF(oc.data ->> '加急运费_元', '') AS numeric), 0) ");
        sb.append("+ COALESCE(CAST(NULLIF(oc.data ->> '售后费_元', '') AS numeric), 0)), 0) AS fee, ");
        sb.append("COALESCE(SUM(CAST(NULLIF(oc.data ->> '订单贡献_元', '') AS numeric)), 0) AS contribution ");
        sb.append("FROM oc JOIN sod ON sod.data ->> '订单行编码' = oc.data ->> '订单行编码' ");
        sb.append("LEFT JOIN cust ON cust.data ->> '客户编码' = sod.data ->> '客户编码' ");
        sb.append("GROUP BY sod.data ->> '客户编码' ORDER BY contribution DESC");
        sb.append("</script>");
        return sb.toString();
    }

    /** Per-customer signed net revenue for the sign-off month (order join). */
    public static String customerRevenue(Map<String, Object> params) {
        StringBuilder sb = new StringBuilder("<script>");
        sb.append("WITH oc AS (SELECT r.data AS data FROM insight_dataset_row r ");
        sb.append("JOIN insight_dataset_version v ON v.id = r.dataset_version_id AND v.tenant_id = r.tenant_id AND v.status = 'PUBLISHED' AND NOT v.delete_flag ");
        sb.append("JOIN insight_dataset d ON d.id = v.dataset_id AND d.tenant_id = v.tenant_id AND d.name = '订单贡献核算' AND NOT d.delete_flag ");
        sb.append("WHERE r.tenant_id = #{tenant} AND NOT r.delete_flag AND substring(r.data ->> '期间', 1, 7) = #{period}), ");
        sb.append("sod AS (SELECT r.data AS data FROM insight_dataset_row r ");
        sb.append("JOIN insight_dataset_version v ON v.id = r.dataset_version_id AND v.tenant_id = r.tenant_id AND v.status = 'PUBLISHED' AND NOT v.delete_flag ");
        sb.append("JOIN insight_dataset d ON d.id = v.dataset_id AND d.tenant_id = v.tenant_id AND d.name = '销售订单明细' AND NOT d.delete_flag ");
        sb.append("WHERE r.tenant_id = #{tenant} AND NOT r.delete_flag), ");
        sb.append("cust AS (SELECT r.data AS data FROM insight_dataset_row r ");
        sb.append("JOIN insight_dataset_version v ON v.id = r.dataset_version_id AND v.tenant_id = r.tenant_id AND v.status = 'PUBLISHED' AND NOT v.delete_flag ");
        sb.append("JOIN insight_dataset d ON d.id = v.dataset_id AND d.tenant_id = v.tenant_id AND d.name = '客户档案' AND NOT d.delete_flag ");
        sb.append("WHERE r.tenant_id = #{tenant} AND NOT r.delete_flag) ");
        sb.append("SELECT COALESCE(MAX(cust.data ->> '客户名称'), sod.data ->> '客户编码') AS name, ");
        sb.append("COALESCE(SUM(CAST(NULLIF(oc.data ->> '净收入_元', '') AS numeric)), 0) AS value ");
        sb.append("FROM oc JOIN sod ON sod.data ->> '订单行编码' = oc.data ->> '订单行编码' ");
        sb.append("LEFT JOIN cust ON cust.data ->> '客户编码' = sod.data ->> '客户编码' ");
        sb.append("GROUP BY sod.data ->> '客户编码' ORDER BY value DESC");
        sb.append("</script>");
        return sb.toString();
    }

    private static String from() {
        return "FROM insight_dataset_row r "
                + "JOIN insight_dataset_version v ON v.id = r.dataset_version_id "
                + "AND v.tenant_id = r.tenant_id AND v.status = 'PUBLISHED' AND NOT v.delete_flag "
                + "JOIN insight_dataset d ON d.id = v.dataset_id AND d.tenant_id = v.tenant_id "
                + "AND d.name = #{sheet} AND NOT d.delete_flag ";
    }

    private static String fromNamed(String sheet) {
        return "FROM insight_dataset_row r "
                + "JOIN insight_dataset_version v ON v.id = r.dataset_version_id "
                + "AND v.tenant_id = r.tenant_id AND v.status = 'PUBLISHED' AND NOT v.delete_flag "
                + "JOIN insight_dataset d ON d.id = v.dataset_id AND d.tenant_id = v.tenant_id "
                + "AND d.name = '" + sheet + "' AND NOT d.delete_flag ";
    }

    private static String monthFilter(boolean months) {
        if (months) {
            return "AND substring(r.data ->> #{monthColumn}, 1, 7) IN "
                    + "<foreach collection='months' item='m' open='(' separator=',' close=')'>#{m}</foreach> ";
        }
        return "AND substring(r.data ->> #{monthColumn}, 1, 7) = #{period} ";
    }

    private static String filter(Map<String, Object> params, String op) {
        Object column = params.get("filterColumn");
        if (column == null || column.toString().isBlank()) {
            return "";
        }
        return "AND r.data ->> #{filterColumn} " + op + " #{filterValue} ";
    }

    private static String operator(Object raw) {
        String op = raw == null ? EQ : raw.toString();
        return switch (op) {
            case EQ -> "=";
            case NE -> "&lt;&gt;";
            default -> throw new IllegalArgumentException("unsupported ledger filter operator: " + op);
        };
    }

    private static String fromVersions() {
        return "FROM insight_dataset_row r "
                + "WHERE r.tenant_id = #{tenant} AND NOT r.delete_flag "
                + "AND r.dataset_version_id IN "
                + "<foreach collection='versionIds' item='vid' open='(' separator=',' close=')'>#{vid}</foreach> ";
    }

    /** Sum/count/distinct of one field over frozen table versions (no month filter). */
    public static String aggregateVersions(Map<String, Object> params) {
        StringBuilder sb = new StringBuilder("<script>");
        sb.append("SELECT COUNT(*) AS rowCount, ");
        sb.append("COALESCE(SUM(CASE WHEN r.data ->> #{field} ~ '" + NUMERIC + "' ");
        sb.append("THEN CAST(r.data ->> #{field} AS numeric) END), 0) AS sum, ");
        sb.append("COUNT(DISTINCT NULLIF(r.data ->> #{field}, '')) AS distinctCount ");
        sb.append(fromVersions());
        sb.append(filter(params, "="));
        sb.append("</script>");
        return sb.toString();
    }

    /** Grouped sum over frozen table versions. */
    public static String groupSumVersions(Map<String, Object> params) {
        StringBuilder sb = new StringBuilder("<script>");
        sb.append("SELECT r.data ->> #{groupField} AS name, ");
        sb.append("COALESCE(SUM(CAST(NULLIF(r.data ->> #{valueField}, '') AS numeric)), 0) AS value ");
        sb.append(fromVersions());
        sb.append(filter(params, "="));
        sb.append("GROUP BY 1 ORDER BY 2 DESC");
        sb.append("</script>");
        return sb.toString();
    }

    /** Grouped sum of absolute differences over frozen table versions (WAPE numerator). */
    public static String groupAbsDiffVersions(Map<String, Object> params) {
        StringBuilder sb = new StringBuilder("<script>");
        sb.append("SELECT r.data ->> #{groupField} AS name, ");
        sb.append("COALESCE(SUM(ABS(CAST(NULLIF(r.data ->> #{leftField}, '') AS numeric) ");
        sb.append("- CAST(NULLIF(r.data ->> #{rightField}, '') AS numeric))), 0) AS value ");
        sb.append(fromVersions());
        sb.append(filter(params, "="));
        sb.append("GROUP BY 1 ORDER BY 2 DESC");
        sb.append("</script>");
        return sb.toString();
    }

    /** Raw rows of one frozen table version, as JSON text. */
    public static String rowsByVersion(Map<String, Object> params) {
        StringBuilder sb = new StringBuilder("<script>");
        sb.append("SELECT r.data::text ");
        sb.append("FROM insight_dataset_row r ");
        sb.append("WHERE r.tenant_id = #{tenant} AND NOT r.delete_flag ");
        sb.append("AND r.dataset_version_id = #{versionId} ");
        sb.append(filter(params, "="));
        sb.append("ORDER BY r.row_no");
        sb.append("</script>");
        return sb.toString();
    }
}
