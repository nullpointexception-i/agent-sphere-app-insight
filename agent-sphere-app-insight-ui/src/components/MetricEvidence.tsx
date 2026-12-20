import { useIntl } from '@umijs/max';
import { Alert, Button, Descriptions, Modal, Space, Spin, Table } from 'antd';
import { type ReactNode, useEffect, useState } from 'react';
import {
  getMetricResult,
  type PackMetricResult,
  type ReportComparisonPoint,
  type ReportMetricSnapshot,
} from '@/services/insight';
import { useShell } from '@/shell/context';

import { CostEvidence } from './CostEvidence';
import {
  ExpenseEvidence,
  expenseLabel,
  isExpenseMetric,
  showsExpenseInput,
} from './ExpenseEvidence';

const COST_METRICS = new Set([
  'DIRECT_COST',
  'GROSS_MARGIN',
  'OPERATING_PROFIT',
]);
const DAY = 'DAY';
const MONEY_INPUTS = new Map([
  ['opening_inventory', 'pages.datasources.sales.field.opening_inventory'],
  ['closing_inventory', 'pages.datasources.sales.field.closing_inventory'],
  ['average_inventory', 'pages.metrics.fulfillment.averageInventory'],
  ['material_cost', 'pages.datasources.sales.field.material_cost'],
  ['labor_cost', 'pages.datasources.sales.field.labor_cost'],
  [
    'manufacturing_overhead',
    'pages.datasources.sales.field.manufacturing_overhead',
  ],
  ['metric(DIRECT_COST)', 'pages.metrics.cost.direct'],
  ['metric(SALES_REVENUE)', 'pages.metrics.cost.revenue'],
  ['target(SALES_REVENUE)', 'pages.metrics.budget.salesTarget'],
  ['target(OPERATING_PROFIT)', 'pages.metrics.budget.profitTarget'],
]);
const SKU_UNIT = 'CNY/SKU';
const SKU_PRECISION = 2;
const fulfillmentRules = new Map([
  ['INVENTORY_TURNOVER_DAYS', 'pages.metrics.fulfillment.turnoverRule'],
  ['PICKING_ACCURACY', 'pages.metrics.fulfillment.pickingRule'],
]);
const salesRules = new Map([
  ['REPURCHASE_RATE', 'pages.metrics.sales.buyerRule'],
  ['SKU_AVG_CONTRIBUTION', 'pages.metrics.sales.skuRule'],
]);
const BUDGET_REASONS = new Map([
  ['BUDGET_MISSING', 'pages.metrics.budget.missing'],
  ['BUDGET_TARGET_MISSING', 'pages.metrics.budget.targetMissing'],
  ['BUDGET_TARGET_CONFLICT', 'pages.metrics.budget.targetConflict'],
  ['BUDGET_TARGET_NON_POSITIVE', 'pages.metrics.budget.targetNonPositive'],
]);
const missingFields = new Map([
  ['countDistinctPaid(user_id)', 'pages.datasources.sales.field.user_id'],
  [
    'countDistinctPaid(product_code)',
    'pages.datasources.sales.field.product_code',
  ],
]);
const PICKING_INPUTS = new Map([
  ['picking_lines', 'pages.datasources.sales.field.picking_lines'],
  ['picking_error_lines', 'pages.datasources.sales.field.picking_error_lines'],
]);
const inputLabels = new Map([
  ...MONEY_INPUTS,
  ...PICKING_INPUTS,
  ['month_days', 'pages.metrics.fulfillment.monthDays'],
  ['inventory', 'pages.datasources.sales.inventory'],
  ['picking', 'pages.datasources.sales.picking'],
  ['cost', 'pages.datasources.sales.cost'],
  ['sales', 'pages.datasources.sales.sales'],
  ['paidRows', 'pages.metrics.sales.paidRows'],
  ['countDistinctPaid(order_no)', 'pages.metrics.sales.orders'],
  ['countDistinctPaid(user_id)', 'pages.metrics.sales.users'],
  ['countRepeatBuyers()', 'pages.metrics.sales.repeatBuyers'],
  ['countDistinctPaid(product_code)', 'pages.metrics.sales.skus'],
  ['gross_gmv', 'pages.datasources.sales.field.gross_gmv'],
  ['refund_amount', 'pages.datasources.sales.field.refund_amount'],
]);

function inputLabel(key: string, t: (id: string) => string) {
  const id = inputLabels.get(key) ?? expenseLabel(key);
  return id ? t(id) : key;
}

export function resultUnit(
  unit: string | null | undefined,
  t: (id: string) => string,
) {
  if (unit === SKU_UNIT) return t('pages.metrics.sales.unitPerSku');
  if (unit === DAY) return t('common.unit.day');
  return unit ?? '-';
}

export function resultValue(
  result: PackMetricResult | undefined,
  t: (id: string) => string,
) {
  if (!result) return t('pages.metrics.notExecuted');
  if (result.value == null) {
    if (result.reason === 'ZERO_DENOMINATOR')
      return t('pages.metrics.zeroDenominator');
    const budgetReason = result.reason
      ? BUDGET_REASONS.get(result.reason)
      : undefined;
    if (budgetReason) return t(budgetReason);
    if (result.status === 'MISSING_INPUT') {
      const missing = result.reason?.split(', ').map((key) => {
        const id = missingFields.get(key);
        return id ? t(id) : inputLabel(key, t);
      });
      return [t('pages.metrics.missingInput'), missing?.join(', ')]
        .filter(Boolean)
        .join(': ');
    }
    return t('pages.metrics.noData');
  }
  if (result.unit === 'RATIO') return `${(result.value * 100).toFixed(2)}%`;
  if (result.unit === DAY)
    return `${result.value.toFixed(1)} ${resultUnit(DAY, t)}`;
  if (result.unit === SKU_UNIT) {
    const amount = result.value.toLocaleString(undefined, {
      minimumFractionDigits: SKU_PRECISION,
      maximumFractionDigits: SKU_PRECISION,
    });
    return `${amount} ${t('pages.metrics.sales.unitPerSku')}`;
  }
  return [
    result.value.toLocaleString(undefined, { maximumFractionDigits: 6 }),
    result.unit,
  ]
    .filter(Boolean)
    .join(' ');
}

export function MetricEvidence({
  id,
  matches,
  children,
}: {
  id: number;
  matches?: (result: PackMetricResult) => boolean;
  children?: (result: PackMetricResult) => ReactNode;
}) {
  const token = useShell().getToken();
  const intl = useIntl();
  const t = (key: string) => intl.formatMessage({ id: key });
  const [result, setResult] = useState<PackMetricResult | null>();
  useEffect(() => {
    let active = true;
    setResult(undefined);
    if (!token) return;
    getMetricResult(token, id)
      .then((item) => {
        if (active) setResult(item?.id === id ? item : null);
      })
      .catch(() => {
        if (active) setResult(null);
      });
    return () => {
      active = false;
    };
  }, [token, id]);
  if (!token || result === null) {
    return <Alert type="warning" title={t('pages.metrics.evidenceFailed')} />;
  }
  if (result?.id !== id) return <Spin />;
  if (matches && !matches(result)) {
    return <Alert type="warning" title={t('pages.metrics.conflict')} />;
  }
  const source = result.basis?.source;
  const salesRule = salesRules.get(result.metricCode);
  const rule = salesRule ?? fulfillmentRules.get(result.metricCode);
  const costVersion = COST_METRICS.has(result.metricCode)
    ? result.basis?.sourceVersionIds?.cost
    : undefined;
  const finance = isExpenseMetric(result.metricCode);
  const showSales =
    salesRule || result.metricCode === 'GROSS_MARGIN' || finance;
  const inputValue = (key: string, value: number | null) => {
    if (value == null) return t('pages.metrics.missingInput');
    if (key === 'month_days') return `${value} ${t('common.unit.day')}`;
    if (PICKING_INPUTS.has(key))
      return `${value.toLocaleString(intl.locale)} ${t('common.unit.line')}`;
    if (!MONEY_INPUTS.has(key)) return value;
    return `${value.toLocaleString(intl.locale, { maximumFractionDigits: 6 })} ${t('common.unit.yuan')}`;
  };
  return (
    <Descriptions column={2} size="small" title={t('pages.metrics.inputs')}>
      <Descriptions.Item label={t('pages.metrics.resultId')}>
        #{result.id}
      </Descriptions.Item>
      <Descriptions.Item label={t('pages.metrics.code')}>
        {result.metricCode}
      </Descriptions.Item>
      <Descriptions.Item label={t('pages.metrics.value')}>
        {resultValue(result, t)}
      </Descriptions.Item>
      <Descriptions.Item label={t('pages.metrics.unit')}>
        {resultUnit(result.unit, t)}
      </Descriptions.Item>
      <Descriptions.Item label={t('common.period')}>
        {result.period}
      </Descriptions.Item>
      <Descriptions.Item label={t('pages.metrics.asOf')}>
        {result.asOf}
      </Descriptions.Item>
      <Descriptions.Item label={t('pages.metrics.scope')}>
        {result.scopeType === 'ALL'
          ? t('pages.reports.scopeAll')
          : result.scopeType}{' '}
        {result.scopeKey}
      </Descriptions.Item>
      <Descriptions.Item label={t('pages.metrics.resultVersion')}>
        #{result.datasetVersionId}
      </Descriptions.Item>
      {children && result.value != null && (
        <Descriptions.Item span={2}>{children(result)}</Descriptions.Item>
      )}
      {Object.entries(result.basis?.sourceVersionIds ?? {})
        .filter(([tableType]) => {
          if (tableType === 'cost' && costVersion != null) return false;
          if (tableType === 'sales' && showSales) return false;
          return true;
        })
        .map(([tableType, versionId]) => (
          <Descriptions.Item
            key={tableType}
            label={inputLabel(tableType, t)}
            span={2}
          >
            #{versionId}
          </Descriptions.Item>
        ))}
      <Descriptions.Item label={t('common.version')}>
        {result.packCode} · {result.metricVersion}
      </Descriptions.Item>
      <Descriptions.Item label={t('pages.metrics.rowCount')}>
        {result.basis?.rowCount ?? '-'}
      </Descriptions.Item>
      {costVersion != null && (
        <Descriptions.Item label={t('pages.datasources.sales.cost')} span={2}>
          <Space wrap>
            <span>#{costVersion}</span>
            <CostEvidence key={result.id} token={token} result={result} />
          </Space>
        </Descriptions.Item>
      )}
      {showSales && result.basis?.sourceVersionIds?.sales != null && (
        <Descriptions.Item label={t('pages.datasources.sales.sales')} span={2}>
          #{result.basis.sourceVersionIds.sales}
        </Descriptions.Item>
      )}
      {source?.fileName && (
        <Descriptions.Item
          label={t('pages.datasources.batch.fileName')}
          span={2}
        >
          {source.fileName}
        </Descriptions.Item>
      )}
      {source?.sheetName && (
        <Descriptions.Item label={t('pages.datasources.sales.sheet')} span={2}>
          {source.sheetName}
        </Descriptions.Item>
      )}
      {rule && <Descriptions.Item span={2}>{t(rule)}</Descriptions.Item>}
      <Descriptions.Item label={t('pages.metrics.formula')} span={2}>
        {result.formulaSnapshot ?? '-'}
      </Descriptions.Item>
      {result.numerator != null && (
        <Descriptions.Item label={t('pages.metrics.numerator')}>
          {result.numerator}
        </Descriptions.Item>
      )}
      {result.denominator != null && (
        <Descriptions.Item label={t('pages.metrics.denominator')}>
          {result.denominator}
        </Descriptions.Item>
      )}
      {finance && (
        <Descriptions.Item span={2}>
          <ExpenseEvidence key={result.id} result={result} token={token} />
        </Descriptions.Item>
      )}
      {Object.entries(result.basis?.inputs ?? {})
        .filter(([key]) => !finance || !showsExpenseInput(key))
        .map(([key, value]) => (
          <Descriptions.Item
            key={key}
            span={2}
          >{`${inputLabel(key, t)}: ${inputValue(key, value)}`}</Descriptions.Item>
        ))}
    </Descriptions>
  );
}

function references(body: string | null | undefined) {
  if (!body) return [];
  try {
    const { metrics } = JSON.parse(body);
    if (!Array.isArray(metrics)) return [];
    return metrics.filter(
      (item): item is ReportMetricSnapshot => typeof item?.code === 'string',
    );
  } catch {
    return [];
  }
}

function comparisonRows(
  items: ReportMetricSnapshot[],
  t: (key: string) => string,
) {
  return items.flatMap((item) => {
    const comparison = item.comparison;
    if (!comparison) return [];
    const points: Array<[string, ReportComparisonPoint | null | undefined]> = [
      [
        'current',
        item.value == null
          ? null
          : {
              value: item.value,
              unit: item.unit,
              status: item.status,
              reason: item.reason,
              resultId: item.resultId,
            },
      ],
      ['previous', comparison.previous],
      ['yearAgo', comparison.yearAgo],
      ['benchmark', comparison.benchmark],
      ['target', comparison.target],
    ];
    const benchmarkRows = (comparison.benchmarks ?? [])
      .slice(1)
      .map((point) => ['benchmark', point] as [string, ReportComparisonPoint]);
    return [...points, ...benchmarkRows]
      .filter(([, point]) => point != null)
      .map(([kind, point]) => ({
        key: `${item.code}-${kind}-${point?.benchmarkId ?? point?.resultId ?? point?.period ?? 'current'}`,
        code: item.code,
        kind: t(`pages.reports.comparison.${kind}`),
        value: displayComparisonValue(point),
        source: comparisonSource(point),
        change: comparisonChange(point, t),
      }));
  });
}

function displayComparisonValue(
  point: ReportComparisonPoint | null | undefined,
) {
  if (!point || point.value == null) return point?.reason ?? '-';
  const value =
    point.unit === 'RATIO'
      ? `${(point.value * 100).toFixed(2)}%`
      : point.value.toLocaleString(undefined, { maximumFractionDigits: 6 });
  return [value, point.unit && point.unit !== 'RATIO' ? point.unit : undefined]
    .filter(Boolean)
    .join(' ');
}

function comparisonSource(point: ReportComparisonPoint | null | undefined) {
  if (!point) return '-';
  return (
    [
      point.asOf,
      point.datasetVersionId ? `#${point.datasetVersionId}` : undefined,
      point.resultId ? `result #${point.resultId}` : undefined,
      point.source,
      point.version ? `v${point.version}` : undefined,
    ]
      .filter(Boolean)
      .join(' · ') || '-'
  );
}

function comparisonChange(
  point: ReportComparisonPoint | null | undefined,
  t: (key: string) => string,
) {
  if (!point) return '-';
  const values = [
    point.delta == null
      ? undefined
      : `${t('pages.reports.comparison.delta')}: ${point.delta}`,
    point.relativeChange == null
      ? undefined
      : `${t('pages.reports.comparison.rate')}: ${(point.relativeChange * 100).toFixed(2)}%`,
    point.percentagePoints == null
      ? undefined
      : `${t('pages.reports.comparison.points')}: ${point.percentagePoints.toFixed(2)}`,
    point.changeReason
      ? `${t('pages.reports.comparison.changeReason')}: ${point.changeReason}`
      : undefined,
  ];
  return values.filter(Boolean).join(' · ') || '-';
}

export function ReportEvidence({ body }: { body?: string | null }) {
  const [selected, setSelected] = useState<number>();
  const intl = useIntl();
  const t = (key: string) => intl.formatMessage({ id: key });
  const items = references(body);
  if (!items.length) return null;
  const rows = comparisonRows(items, t);
  const title = intl.formatMessage({ id: 'pages.metrics.inputs' });
  return (
    <Space orientation="vertical" style={{ width: '100%' }}>
      {rows.length ? (
        <Table
          size="small"
          pagination={false}
          rowKey="key"
          dataSource={rows}
          columns={[
            { title: t('pages.reports.comparison.metric'), dataIndex: 'code' },
            { title: t('pages.reports.comparison.kind'), dataIndex: 'kind' },
            { title: t('pages.reports.comparison.value'), dataIndex: 'value' },
            {
              title: t('pages.reports.comparison.source'),
              dataIndex: 'source',
            },
            {
              title: t('pages.reports.comparison.change'),
              dataIndex: 'change',
            },
          ]}
        />
      ) : null}
      <Space wrap>
        {title}
        {items
          .filter(
            (item): item is ReportMetricSnapshot & { resultId: number } =>
              typeof item.resultId === 'number' &&
              Number.isSafeInteger(item.resultId) &&
              item.resultId > 0,
          )
          .map((item) => (
            <Button
              key={item.resultId}
              type="link"
              onClick={() => setSelected(item.resultId ?? undefined)}
            >
              {item.code} · #{item.resultId}
            </Button>
          ))}
      </Space>
      <Modal
        title={title}
        footer={null}
        open={Boolean(selected)}
        onCancel={() => setSelected(undefined)}
      >
        {selected && <MetricEvidence id={selected} />}
      </Modal>
    </Space>
  );
}
