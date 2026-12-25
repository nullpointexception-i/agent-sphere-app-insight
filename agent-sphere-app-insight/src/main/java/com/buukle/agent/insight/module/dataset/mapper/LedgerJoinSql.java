package com.buukle.agent.insight.module.dataset.mapper;

import java.util.Map;

/** Parameterized cross-table statements for the order/delivery metric family. */
public final class LedgerJoinSql {

    private static final String ORDER_SHEET = "销售订单明细";
    private static final String DELIVERY_SHEET = "发货签收与物流费";
    private static final String REWORK_SHEET = "返工记录";
    private static final String WORK_ORDER_SHEET = "生产工单与成本";
    private static final String OEE_SHEET = "设备 OEE依据";
    private static final String BOTTLENECK_SHEET = "瓶颈工序负荷率依据";
    private static final String ABNORMAL_SHEET = "异常工时";
    private static final String RESOURCE_SHEET = "工厂产线与仓库";
    private static final String SUPPLIER_OTD_SHEET = "供应商整体准交率依据";
    private static final String PPV_SHEET = "采购价格差异额依据";
    private static final String SUPPLIER_SHEET = "供应商档案";
    private static final String CLAIM_SHEET = "售后索赔损失依据";
    private static final String QC_SHEET = "制程与成品检验";
    private static final String PRODUCT_SHEET = "产品档案";
    private static final String CUSTOMER_SHEET = "客户档案";
    private static final String RD_MILESTONE_SHEET = "研发里程碑按期达成率依据";
    private static final String INVENTORY_SHEET = "月末库存快照";
    private static final String SLOW_SHEET = "呆滞库存金额占比依据";
    private static final String ASSEMBLY = "装配";
    private static final String INSPECTION = "检测";

    private LedgerJoinSql() {
    }

    private static String published(String alias, String sheet) {
        return alias + " AS (SELECT r.data AS data FROM insight_dataset_row r "
                + "JOIN insight_dataset_version v ON v.id = r.dataset_version_id "
                + "AND v.tenant_id = r.tenant_id AND v.status = 'PUBLISHED' AND NOT v.delete_flag "
                + "JOIN insight_dataset d ON d.id = v.dataset_id AND d.tenant_id = v.tenant_id "
                + "AND d.name = '" + sheet + "' AND NOT d.delete_flag "
                + "WHERE r.tenant_id = #{tenant} AND NOT r.delete_flag)";
    }

    private static String orderCte() {
        return "sod AS (SELECT data ->> '订单行编码' AS line, data ->> '销售订单号' AS ord, "
                + "CAST(NULLIF(data ->> '数量_台', '') AS numeric) AS qty, "
                + "data ->> '承诺签收日期' AS promise, data ->> '订单状态' AS status FROM psod)";
    }

    private static String deliveryCte() {
        return "dlv AS (SELECT data ->> '订单行编码' AS line, data ->> '实际签收日期' AS sign, "
                + "CAST(NULLIF(data ->> '交付数量_台', '') AS numeric) AS qty, "
                + "data ->> '承诺签收日期' AS promise FROM pdlv)";
    }

    private static String orderDeliveryBase() {
        return "WITH " + published("psod", ORDER_SHEET) + ", "
                + published("pdlv", DELIVERY_SHEET) + ", " + orderCte() + ", " + deliveryCte();
    }

    public static String dueLineOtif(Map<String, Object> params) {
        return orderDeliveryBase() + ", "
                + "due AS (SELECT line, qty, promise FROM sod "
                + "WHERE substring(promise, 1, 7) = #{period} AND status <> '已取消'), "
                + "met AS (SELECT due.line FROM due WHERE (SELECT COALESCE(SUM(dlv.qty), 0) "
                + "FROM dlv WHERE dlv.line = due.line AND dlv.sign <= due.promise) >= due.qty) "
                + "SELECT (SELECT COUNT(*) FROM due) AS rowCount, "
                + "(SELECT COUNT(*) FROM met) AS sum, 0 AS distinctCount";
    }

    public static String signOtd(Map<String, Object> params) {
        return orderDeliveryBase() + " "
                + "SELECT COUNT(*) AS rowCount, "
                + "COUNT(*) FILTER (WHERE sign <= promise) AS sum, 0 AS distinctCount "
                + "FROM dlv WHERE substring(sign, 1, 7) = #{period}";
    }

    public static String dueOrderOtif(Map<String, Object> params) {
        return orderDeliveryBase() + ", "
                + "line_met AS (SELECT sod.ord AS ord, sod.promise AS promise, "
                + "CASE WHEN (SELECT COALESCE(SUM(dlv.qty), 0) FROM dlv "
                + "WHERE dlv.line = sod.line AND dlv.sign <= sod.promise) >= sod.qty "
                + "THEN 1 ELSE 0 END AS met FROM sod WHERE status <> '已取消'), "
                + "orders AS (SELECT ord, MAX(promise) AS maxp, MIN(met) AS allmet "
                + "FROM line_met GROUP BY ord) "
                + "SELECT COUNT(*) AS rowCount, "
                + "COUNT(*) FILTER (WHERE allmet = 1) AS sum, 0 AS distinctCount "
                + "FROM orders WHERE substring(maxp, 1, 7) = #{period}";
    }

    public static String overdueUnsignedQty(Map<String, Object> params) {
        return orderDeliveryBase() + " "
                + "SELECT COALESCE(SUM(GREATEST(sod.qty - (SELECT COALESCE(SUM(dlv.qty), 0) "
                + "FROM dlv WHERE dlv.line = sod.line), 0)), 0) "
                + "FROM sod WHERE sod.status <> '已取消' AND sod.promise < #{monthEnd}";
    }

    public static String distinctSignedOrders(Map<String, Object> params) {
        return orderDeliveryBase() + " "
                + "SELECT COUNT(DISTINCT sod.ord) FROM sod JOIN dlv ON dlv.line = sod.line "
                + "WHERE sod.status <> '已取消' AND substring(dlv.sign, 1, 7) = #{period}";
    }

    public static String reworkLabor(Map<String, Object> params) {
        return "WITH " + published("prw", REWORK_SHEET) + ", "
                + published("pwoc", WORK_ORDER_SHEET) + ", "
                + "rw AS (SELECT data ->> '生产工单号' AS wo, "
                + "CAST(NULLIF(data ->> '返工人工_元', '') AS numeric) AS cost FROM prw), "
                + "woc AS (SELECT data ->> '生产工单号' AS wo, data ->> '期间' AS month FROM pwoc) "
                + "SELECT COALESCE(SUM(rw.cost), 0) FROM rw JOIN woc ON woc.wo = rw.wo "
                + "WHERE woc.month = #{period}";
    }

    /** Distinct production-line code -> name pairs from the factory resource master. */
    private static String lineNames() {
        return "ln AS (SELECT DISTINCT data ->> '资源编码' AS code, data ->> '资源名称' AS name "
                + "FROM pline WHERE data ->> '资源类型' = '产线')";
    }

    public static String oeeRows(Map<String, Object> params) {
        return "WITH " + published("poee", OEE_SHEET) + ", " + published("pline", RESOURCE_SHEET) + ", "
                + "agg AS (SELECT data ->> '设备编码' AS equip, data ->> '产线编码' AS line, "
                + "SUM(CAST(NULLIF(data ->> '计划小时', '') AS numeric)) AS plan, "
                + "SUM(CAST(NULLIF(data ->> '运行小时', '') AS numeric)) AS run, "
                + "SUM(CAST(NULLIF(data ->> '理论小时', '') AS numeric)) AS theory, "
                + "SUM(CAST(NULLIF(data ->> '良品理想小时', '') AS numeric)) AS ideal "
                + "FROM poee WHERE substring(data ->> '业务月', 1, 7) = #{period} GROUP BY 1, 2), "
                + lineNames() + " "
                + "SELECT #{drillPrefix} || '-' || agg.equip AS drill, "
                + "COALESCE(ln.name || ' · ', '') || agg.equip AS name, "
                + "agg.run / NULLIF(agg.plan, 0) AS detailA, "
                + "agg.theory / NULLIF(agg.run, 0) AS detailB, "
                + "agg.ideal / NULLIF(agg.theory, 0) AS detailC, "
                + "agg.ideal / NULLIF(agg.plan, 0) AS value "
                + "FROM agg LEFT JOIN ln ON ln.code = agg.line ORDER BY 6 ASC";
    }

    public static String capacityRows(Map<String, Object> params) {
        return "WITH " + published("pbn", BOTTLENECK_SHEET) + ", "
                + "agg AS (SELECT data ->> '工序' AS process, "
                + "SUM(CAST(NULLIF(data ->> '需求小时', '') AS numeric)) AS demand, "
                + "SUM(CAST(NULLIF(data ->> '可用小时', '') AS numeric)) AS available "
                + "FROM pbn WHERE substring(data ->> '业务月', 1, 7) = #{period} GROUP BY 1) "
                + "SELECT #{drillPrefix} || '-' || replace(replace(process, '" + ASSEMBLY + "', ''), '"
                + INSPECTION + "', '') || CASE WHEN process LIKE '%" + ASSEMBLY + "' THEN '-a' ELSE '-q' END AS drill, "
                + "process AS name, demand AS detailA, available AS detailB, "
                + "CAST(NULL AS numeric) AS detailC, demand / NULLIF(available, 0) AS value "
                + "FROM agg ORDER BY replace(replace(process, '" + ASSEMBLY + "', ''), '" + INSPECTION + "', ''), "
                + "CASE WHEN process LIKE '%" + ASSEMBLY + "' THEN 0 ELSE 1 END";
    }

    public static String efficiencyRows(Map<String, Object> params) {
        return "WITH " + published("pwo", WORK_ORDER_SHEET) + ", " + published("pline", RESOURCE_SHEET) + ", "
                + "agg AS (SELECT data ->> '产线编码' AS line, "
                + "SUM(CAST(NULLIF(data ->> '标准人工工时_小时', '') AS numeric)) AS std, "
                + "SUM(CAST(NULLIF(data ->> '实际普通工时_小时', '') AS numeric)) "
                + "+ SUM(CAST(NULLIF(data ->> '实际加班工时_小时', '') AS numeric)) AS act "
                + "FROM pwo WHERE substring(data ->> '期间', 1, 7) = #{period} GROUP BY 1), "
                + lineNames() + " "
                + "SELECT #{drillPrefix} || '-' || agg.line AS drill, "
                + "agg.line || COALESCE(' · ' || ln.name, '') AS name, "
                + "agg.std AS detailA, agg.act AS detailB, agg.act - agg.std AS detailC, "
                + "agg.std / NULLIF(agg.act, 0) AS value "
                + "FROM agg LEFT JOIN ln ON ln.code = agg.line ORDER BY agg.line";
    }

    public static String abnormalMatrix(Map<String, Object> params) {
        return "WITH " + published("pab", ABNORMAL_SHEET) + ", " + published("pwo", WORK_ORDER_SHEET) + ", "
                + "wo AS (SELECT DISTINCT data ->> '生产工单号' AS wo, data ->> '产线编码' AS line FROM pwo), "
                + "ab AS (SELECT data ->> '生产工单号' AS wo, data ->> '工时类型' AS kind, "
                + "CAST(NULLIF(data ->> '异常工时_小时', '') AS numeric) AS hours "
                + "FROM pab WHERE substring(data ->> '发生日期', 1, 7) = #{period}) "
                + "SELECT wo.line AS rowKey, ab.kind AS colKey, SUM(ab.hours) AS value, "
                + "CAST(NULL AS varchar) AS rowName, CAST(NULL AS varchar) AS colName "
                + "FROM ab JOIN wo ON wo.wo = ab.wo GROUP BY 1, 2 ORDER BY 1, 2";
    }

    /** Per-supplier on-time-in-full rows, worst rate first; drill = prefix-supplier. */
    public static String supplierOtifRows(Map<String, Object> params) {
        return "WITH " + published("potd", SUPPLIER_OTD_SHEET) + ", " + published("psup", SUPPLIER_SHEET) + ", "
                + "agg AS (SELECT data ->> '供应商编码' AS supplier, "
                + "COUNT(*) FILTER (WHERE data ->> '准交' = '1') AS onTime, COUNT(*) AS total "
                + "FROM potd WHERE substring(data ->> '业务月', 1, 7) = #{period} GROUP BY 1), "
                + "sup AS (SELECT DISTINCT data ->> '供应商编码' AS code, data ->> '供应商名称' AS name FROM psup) "
                + "SELECT #{drillPrefix} || '-' || agg.supplier AS drill, "
                + "COALESCE(sup.name, agg.supplier) AS name, "
                + "agg.onTime AS detailA, agg.total AS detailB, CAST(NULL AS numeric) AS detailC, "
                + "CAST(agg.onTime AS numeric) / NULLIF(agg.total, 0) AS value "
                + "FROM agg LEFT JOIN sup ON sup.code = agg.supplier "
                + "ORDER BY 6 ASC NULLS LAST, agg.supplier ASC";
    }

    /** Per-supplier purchase price variance rows, largest amount first; drill = prefix-supplier. */
    public static String supplierPriceDiffRows(Map<String, Object> params) {
        return "WITH " + published("ppv", PPV_SHEET) + ", " + published("psup", SUPPLIER_SHEET) + ", "
                + "agg AS (SELECT data ->> '供应商编码' AS supplier, "
                + "COUNT(*) FILTER (WHERE CAST(NULLIF(data ->> '价差额', '') AS numeric) <> 0) AS diffRows, "
                + "COUNT(*) AS total, "
                + "COALESCE(SUM(CAST(NULLIF(data ->> '价差额', '') AS numeric)), 0) AS amount "
                + "FROM ppv WHERE substring(data ->> '业务月', 1, 7) = #{period} GROUP BY 1), "
                + "sup AS (SELECT DISTINCT data ->> '供应商编码' AS code, data ->> '供应商名称' AS name FROM psup) "
                + "SELECT #{drillPrefix} || '-' || agg.supplier AS drill, "
                + "COALESCE(sup.name || ' · ', '') || agg.supplier AS name, "
                + "agg.diffRows AS detailA, agg.total AS detailB, CAST(NULL AS numeric) AS detailC, "
                + "agg.amount AS value "
                + "FROM agg LEFT JOIN sup ON sup.code = agg.supplier "
                + "ORDER BY 6 DESC, agg.supplier ASC";
    }

    /** Per-product release-plan rows (plan/actual dates as YYYYMMDD, on-time flag); drill = prefix-index. */
    public static String rdPlanRows(Map<String, Object> params) {
        return "WITH " + published("prd", RD_MILESTONE_SHEET) + ", " + published("pprod", PRODUCT_SHEET) + ", "
                + "agg AS (SELECT data ->> '产品编码' AS product, "
                + "MIN(data ->> '计划放行日') AS plan, MAX(NULLIF(data ->> '实际放行日', '')) AS actual, "
                + "MAX(CASE WHEN data ->> '实际放行日' ~ '^[0-9]{4}-[0-9]{2}-[0-9]{2}$' "
                + "AND data ->> '实际放行日' <= data ->> '计划放行日' THEN 1 ELSE 0 END) AS onTime "
                + "FROM prd WHERE substring(data ->> '业务月', 1, 7) = #{period} GROUP BY 1), "
                + "prod AS (SELECT DISTINCT data ->> '产品编码' AS code, data ->> '产品名称' AS name FROM pprod) "
                + "SELECT #{drillPrefix} || '-' || (ROW_NUMBER() OVER (ORDER BY agg.product) - 1) AS drill, "
                + "COALESCE(prod.name, agg.product) AS name, "
                + "CAST(REPLACE(agg.plan, '-', '') AS numeric) AS detailA, "
                + "CASE WHEN agg.actual ~ '^[0-9]{4}-[0-9]{2}-[0-9]{2}$' "
                + "THEN CAST(REPLACE(agg.actual, '-', '') AS numeric) ELSE NULL END AS detailB, "
                + "CAST(NULL AS numeric) AS detailC, "
                + "agg.onTime AS value "
                + "FROM agg LEFT JOIN prod ON prod.code = agg.product "
                + "ORDER BY agg.product ASC";
    }

    public static String bottleneckProcess(Map<String, Object> params) {
        return "WITH " + published("pbn", BOTTLENECK_SHEET) + " "
                + "SELECT data ->> '工序' FROM pbn WHERE substring(data ->> '业务月', 1, 7) = #{period} "
                + "AND CAST(NULLIF(data ->> '可用小时', '') AS numeric) > 0 "
                + "ORDER BY CAST(NULLIF(data ->> '需求小时', '') AS numeric) "
                + "/ CAST(NULLIF(data ->> '可用小时', '') AS numeric) DESC LIMIT 1";
    }

    /** Per-customer approved claim vs original after-sales fee; drill = prefix-customer. */
    public static String customerClaimShare(Map<String, Object> params) {
        return "WITH " + published("pcl", CLAIM_SHEET) + ", " + published("pcus", CUSTOMER_SHEET) + ", "
                + "agg AS (SELECT data ->> '客户编码' AS customer, "
                + "COALESCE(SUM(CAST(NULLIF(data ->> '核准损失', '') AS numeric)), 0) AS claim, "
                + "COALESCE(SUM(CAST(NULLIF(data ->> '原售后费', '') AS numeric)), 0) AS fee "
                + "FROM pcl WHERE substring(data ->> '业务月', 1, 7) = #{period} GROUP BY 1), "
                + "cus AS (SELECT DISTINCT data ->> '客户编码' AS code, data ->> '客户名称' AS name FROM pcus) "
                + "SELECT #{drillPrefix} || '-' || agg.customer AS drill, "
                + "COALESCE(cus.name, agg.customer) AS name, "
                + "agg.claim AS detailA, agg.fee AS detailB, CAST(NULL AS numeric) AS detailC, "
                + "agg.claim / NULLIF(agg.fee, 0) AS value "
                + "FROM agg LEFT JOIN cus ON cus.code = agg.customer "
                + "ORDER BY agg.claim DESC, agg.customer ASC";
    }

    /** Per-product first-pass yield rows, lowest rate first; drill = prefix-product. */
    public static String productFpyRows(Map<String, Object> params) {
        return "WITH " + published("pqc", QC_SHEET) + ", " + published("pprod", PRODUCT_SHEET) + ", "
                + "agg AS (SELECT data ->> '产品编码' AS product, "
                + "COALESCE(SUM(CAST(NULLIF(data ->> '首次合格数量_台', '') AS numeric)), 0) AS pass, "
                + "COALESCE(SUM(CAST(NULLIF(data ->> '投检数量_台', '') AS numeric)), 0) AS inspected "
                + "FROM pqc WHERE substring(data ->> '检验日期', 1, 7) = #{period} GROUP BY 1), "
                + "prod AS (SELECT DISTINCT data ->> '产品编码' AS code, data ->> '产品名称' AS name FROM pprod) "
                + "SELECT #{drillPrefix} || '-' || agg.product AS drill, "
                + "agg.product || COALESCE(' · ' || prod.name, '') AS name, "
                + "agg.pass AS detailA, agg.inspected AS detailB, CAST(NULL AS numeric) AS detailC, "
                + "agg.pass / NULLIF(agg.inspected, 0) AS value "
                + "FROM agg LEFT JOIN prod ON prod.code = agg.product "
                + "ORDER BY 6 ASC NULLS LAST, agg.product ASC";
    }

    /** Per-month month-end inventory total and slow subset over a month spine (yuan). */
    public static String monthlyStock(Map<String, Object> params) {
        return "<script>WITH " + published("pinv", INVENTORY_SHEET) + ", "
                + published("pslow", SLOW_SHEET) + ", "
                + "ms(m) AS (VALUES <foreach collection='months' item='m' separator=','>(#{m})</foreach>), "
                + "inv AS (SELECT substring(data ->> '期间', 1, 7) AS pm, "
                + "SUM(CAST(NULLIF(data ->> '结存金额_元', '') AS numeric)) AS amt FROM pinv GROUP BY 1), "
                + "slow AS (SELECT substring(data ->> '业务月', 1, 7) AS pm, "
                + "SUM(CAST(NULLIF(data ->> '结存金额', '') AS numeric)) AS amt FROM pslow GROUP BY 1) "
                + "SELECT ms.m AS month, COALESCE(inv.amt, 0) AS inventory, COALESCE(slow.amt, 0) AS slow "
                + "FROM ms LEFT JOIN inv ON inv.pm = ms.m LEFT JOIN slow ON slow.pm = ms.m "
                + "ORDER BY ms.m</script>";
    }

    /** Per-product ordered vs on-time signed quantity for the promise month; worst rate first. */
    public static String signRows(Map<String, Object> params) {
        return orderDeliveryBase() + ", " + published("pprod", PRODUCT_SHEET) + ", "
                + "prod AS (SELECT DISTINCT data ->> '产品编码' AS code, data ->> '产品名称' AS name FROM pprod), "
                + "due AS (SELECT data ->> '订单行编码' AS line, data ->> '产品编码' AS product, "
                + "CAST(NULLIF(data ->> '数量_台', '') AS numeric) AS qty, data ->> '承诺签收日期' AS promise "
                + "FROM psod WHERE substring(data ->> '承诺签收日期', 1, 7) = #{period} "
                + "AND data ->> '订单状态' <> '已取消'), "
                + "agg AS (SELECT due.product AS product, SUM(due.qty) AS ordered, "
                + "SUM((SELECT COALESCE(SUM(dlv.qty), 0) FROM dlv "
                + "WHERE dlv.line = due.line AND dlv.sign <= due.promise)) AS ontime "
                + "FROM due GROUP BY due.product) "
                + "SELECT #{drillPrefix} || '-' || agg.product AS drill, "
                + "agg.product || COALESCE(' · ' || prod.name, '') AS name, "
                + "agg.ordered AS detailA, agg.ontime AS detailB, agg.ordered - agg.ontime AS detailC, "
                + "agg.ontime / NULLIF(agg.ordered, 0) AS value "
                + "FROM agg LEFT JOIN prod ON prod.code = agg.product "
                + "ORDER BY 6 ASC NULLS FIRST, agg.product ASC";
    }
}
