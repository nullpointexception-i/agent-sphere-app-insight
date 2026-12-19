-- Materialize sales metric definitions for already-active manufacturing pack bindings.
INSERT INTO insight_metric_definition (
    tenant_id, pack_code, metric_code, name, unit, aggregation, formula,
    grain, time_basis, kind, version, status, delete_flag, department,
    definition, limitations, tags
)
SELECT pack_binding.tenant_id,
       'manufacturing',
       metric.metric_code,
       metric.name,
       metric.unit,
       metric.aggregation,
       metric.formula,
       metric.grain,
       metric.time_basis,
       'REGISTERED',
       '1.0.0',
       'ACTIVE',
       FALSE,
       '销售板块',
       metric.definition,
       metric.limitations,
       metric.tags::jsonb
FROM insight_pack_binding pack_binding
CROSS JOIN (VALUES
    ('SALES_REVENUE', '营业收入', 'CNY', 'SUM',
     'round((sumPaid(gross_gmv) - sumPaid(refund_amount)) / 1.13, 0)',
     'order_line', 'business_date',
     '支付订单含税 GMV 减退款后合计去税并四舍五入到元',
     '仅采用支付订单；按业务日期归属业务月', '["收入", "销售"]'),
    ('AOV', '客单价', 'CNY/ORDER', 'RATIO',
     'ratio((sumPaid(gross_gmv) - sumPaid(refund_amount)), countDistinctPaid(order_no))',
     'order', 'business_date',
     '含税净 GMV 除以去重支付订单数',
     '同一订单多行只计一单；全额退款仍计一次支付', '["销售", "订单"]'),
    ('REFUND_RATE', '退款率（金额）', 'RATIO', 'RATIO',
     'ratio(sumPaid(refund_amount), sumPaid(gross_gmv))',
     'summary', 'business_date',
     '退款金额合计除以含税 GMV 合计',
     '含税 GMV 为零时不可计算；不按退款订单数计算', '["退款", "销售"]')
) AS metric(metric_code, name, unit, aggregation, formula, grain, time_basis,
            definition, limitations, tags)
WHERE pack_binding.pack_code = 'manufacturing'
  AND pack_binding.status = 'ACTIVE'
  AND pack_binding.delete_flag = FALSE
  AND NOT EXISTS (
      SELECT 1
      FROM insight_metric_definition existing
      WHERE existing.tenant_id = pack_binding.tenant_id
        AND existing.pack_code = pack_binding.pack_code
        AND existing.metric_code = metric.metric_code
        AND existing.version = '1.0.0'
        AND existing.delete_flag = FALSE
  );
