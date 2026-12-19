import { useIntl } from '@umijs/max';
import type { TableColumnsType } from 'antd';
import { Alert, Card, Col, Row, Table, Tag, Typography } from 'antd';
import { useEffect, useMemo, useState } from 'react';
import { MetricCard } from '@/components/MetricCard';
import { PageShell } from '@/components/PageShell';
import { useMetricPeriod, usePeriod } from '@/context/PeriodContext';
import {
  type FindingItem,
  getFindings,
  getMetricPerformance,
  type PackMetricResult,
} from '@/services/insight';
import { useShell } from '@/shell/context';

const METRIC_CODES = [
  'SALES_REVENUE',
  'DIRECT_COST',
  'GROSS_MARGIN',
  'VARIABLE_COST',
  'EXPENSE_RATE',
  'OPERATING_PROFIT',
] as const;

const METRIC_LABEL_KEYS: Record<string, string> = {
  SALES_REVENUE: 'pages.profit.metric.revenue',
  DIRECT_COST: 'pages.metrics.summary.breakdown.directCost',
  GROSS_MARGIN: 'pages.profit.driver.grossMargin',
  VARIABLE_COST: 'pages.metrics.summary.breakdown.variableCost',
  EXPENSE_RATE: 'pages.profit.driver.opexRatio',
  OPERATING_PROFIT: 'pages.profit.metric.operatingProfit',
};

interface ProfitMetricRow {
  key: string;
  code: string;
  value: number | null;
  unit: string;
  datasetVersionId?: number;
}

function resultValue(
  metrics: PackMetricResult[],
  code: string,
  numerator = false,
) {
  const metric = metrics.find((item) => item.metricCode === code);
  return (numerator ? metric?.numerator : metric?.value) ?? null;
}

export default function ProfitPage() {
  const intl = useIntl();
  const shell = useShell();
  const token = shell.getToken();
  const [metrics, setMetrics] = useState<PackMetricResult[]>([]);
  const [findings, setFindings] = useState<FindingItem[]>([]);
  const [failed, setFailed] = useState(false);
  const packCode = String(shell.appConfig?.packCode ?? 'manufacturing');
  const t = (id: string) => intl.formatMessage({ id });
  const { period, datasetVersionId } = usePeriod();
  const { version } = useMetricPeriod();

  useEffect(() => {
    if (!token || !period || !version) {
      setMetrics([]);
      return;
    }
    let active = true;
    getMetricPerformance(token, packCode, period, version)
      .then((items) => {
        if (active) {
          setMetrics(items);
          setFailed(false);
        }
      })
      .catch(() => {
        if (active) {
          setMetrics([]);
          setFailed(true);
        }
      });
    if (datasetVersionId > 0) {
      getFindings(token, datasetVersionId)
        .then((items) => {
          if (active) setFindings(items);
        })
        .catch(() => {
          if (active) setFindings([]);
        });
    }
    return () => {
      active = false;
    };
  }, [datasetVersionId, packCode, period, token, version]);

  const rows: ProfitMetricRow[] = METRIC_CODES.map((code) => {
    const metric = metrics.find((item) => item.metricCode === code);
    return {
      key: code,
      code,
      value: metric?.value ?? null,
      unit: metric?.unit ?? '',
      datasetVersionId: metric?.datasetVersionId,
    };
  });

  const revenue = resultValue(metrics, 'SALES_REVENUE');
  const directCost = resultValue(metrics, 'DIRECT_COST');
  const grossProfit = resultValue(metrics, 'GROSS_MARGIN', true);
  const variableCost = resultValue(metrics, 'VARIABLE_COST');
  const operatingProfit = resultValue(metrics, 'OPERATING_PROFIT');
  const grossMargin = resultValue(metrics, 'GROSS_MARGIN');
  const expenseRate = resultValue(metrics, 'EXPENSE_RATE');
  const managementExpense =
    metrics.find((item) => item.metricCode === 'OPERATING_PROFIT')?.basis
      ?.inputs?.management_expense ?? null;

  const bridgeRows = useMemo(
    () => [
      {
        key: 'SALES_REVENUE',
        labelKey: 'pages.profit.metric.revenue',
        value: revenue,
        negative: false,
      },
      {
        key: 'DIRECT_COST',
        labelKey: 'pages.metrics.summary.breakdown.directCost',
        value: directCost,
        negative: true,
      },
      {
        key: 'GROSS_PROFIT',
        labelKey: 'pages.profit.metric.grossProfit',
        value: grossProfit,
        negative: false,
      },
      {
        key: 'VARIABLE_COST',
        labelKey: 'pages.metrics.summary.breakdown.variableCost',
        value: variableCost,
        negative: true,
      },
      {
        key: 'MANAGEMENT_EXPENSE',
        labelKey: 'pages.metrics.summary.breakdown.managementExpense',
        value: managementExpense,
        negative: true,
      },
      {
        key: 'OPERATING_PROFIT',
        labelKey: 'pages.profit.metric.operatingProfit',
        value: operatingProfit,
        negative: false,
      },
    ],
    [
      directCost,
      grossProfit,
      managementExpense,
      operatingProfit,
      revenue,
      variableCost,
    ],
  );

  const columns: TableColumnsType<ProfitMetricRow> = [
    { title: t('pages.metrics.code'), dataIndex: 'code', width: 180 },
    {
      title: t('pages.metrics.name'),
      dataIndex: 'code',
      render: (code: string) =>
        t(METRIC_LABEL_KEYS[code] ?? 'pages.metrics.name'),
    },
    { title: t('pages.metrics.unit'), dataIndex: 'unit', width: 100 },
    {
      title: t('pages.metrics.value'),
      dataIndex: 'value',
      width: 180,
      render: (value: number | null) =>
        value === null ? '-' : value.toLocaleString(),
    },
    {
      title: t('pages.trusted.datasetVersion'),
      dataIndex: 'datasetVersionId',
      width: 140,
    },
  ];

  return (
    <PageShell
      title={t('pages.profit.title')}
      description={t('pages.profit.description')}
    >
      {failed ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 16 }}
          title={t('pages.profit.failed')}
        />
      ) : null}
      <Row gutter={[16, 16]} style={{ marginBottom: 16 }}>
        {METRIC_CODES.map((code) => {
          const metric = metrics.find((item) => item.metricCode === code);
          return (
            <Col span={8} key={code}>
              <MetricCard
                title={t(METRIC_LABEL_KEYS[code])}
                value={metric?.value ?? null}
                suffix={metric?.unit ?? undefined}
                precision={2}
              />
            </Col>
          );
        })}
      </Row>
      <Card
        size="small"
        title={t('pages.profit.bridgeTitle')}
        style={{ marginBottom: 16 }}
      >
        <Table
          size="small"
          rowKey="key"
          pagination={false}
          dataSource={bridgeRows}
          columns={[
            {
              title: t('pages.profit.bridge.item'),
              dataIndex: 'labelKey',
              render: (key: string) => t(key),
            },
            {
              title: t('pages.profit.bridge.amount'),
              dataIndex: 'value',
              width: 180,
              render: (value: number | null, row) =>
                value == null
                  ? '-'
                  : `${row.negative ? '-' : ''}${value.toLocaleString()}`,
            },
            {
              title: t('pages.profit.bridge.ratio'),
              key: 'ratio',
              width: 120,
              render: (_: unknown, row) => {
                const percent =
                  row.value != null && revenue ? row.value / revenue : null;
                return percent == null ? '-' : `${(percent * 100).toFixed(1)}%`;
              },
            },
          ]}
        />
      </Card>
      <Card
        size="small"
        title={t('pages.profit.driverTitle')}
        style={{ marginBottom: 16 }}
      >
        <Table
          size="small"
          rowKey="key"
          pagination={false}
          dataSource={[
            {
              key: 'GROSS_MARGIN',
              labelKey: 'pages.profit.driver.grossMargin',
              formula: 'GROSS_MARGIN',
              value: grossMargin,
            },
            {
              key: 'EXPENSE_RATE',
              labelKey: 'pages.profit.driver.opexRatio',
              formula: 'EXPENSE_RATE',
              value: expenseRate,
            },
            {
              key: 'OPERATING_PROFIT',
              labelKey: 'pages.profit.driver.operatingMargin',
              formula: 'OPERATING_PROFIT / SALES_REVENUE',
              value:
                revenue && operatingProfit != null
                  ? operatingProfit / revenue
                  : null,
            },
          ]}
          columns={[
            {
              title: t('pages.profit.driver.name'),
              dataIndex: 'labelKey',
              render: (key: string) => t(key),
            },
            {
              title: t('pages.profit.driver.formula'),
              dataIndex: 'formula',
              width: 260,
            },
            {
              title: t('pages.profit.driver.value'),
              key: 'value',
              width: 140,
              render: (_: unknown, row) =>
                row.value == null ? '-' : `${(row.value * 100).toFixed(1)}%`,
            },
          ]}
        />
      </Card>
      <Card size="small" title={t('pages.profit.metricsTitle')}>
        <Table
          size="small"
          rowKey="key"
          columns={columns}
          dataSource={rows}
          pagination={false}
        />
      </Card>
      <Card
        size="small"
        style={{ marginTop: 16 }}
        title={t('pages.profit.findingsTitle')}
      >
        <Table
          size="small"
          rowKey={(row) => `${row.ruleId}-${row.objectKey}`}
          dataSource={findings}
          pagination={false}
          locale={{ emptyText: t('pages.profit.empty') }}
          columns={[
            {
              title: t('pages.overview.table.rule'),
              dataIndex: 'ruleId',
              width: 90,
            },
            { title: t('pages.overview.table.object'), dataIndex: 'objectKey' },
            {
              title: t('pages.overview.table.amount'),
              dataIndex: 'amount',
              width: 140,
              render: (value: number) => value?.toLocaleString() ?? '-',
            },
            {
              title: t('common.status'),
              dataIndex: 'status',
              width: 120,
              render: (value: string) => <Tag>{value}</Tag>,
            },
          ]}
        />
      </Card>
      <Typography.Paragraph type="secondary" style={{ marginTop: 12 }}>
        {t('pages.profit.note')}
      </Typography.Paragraph>
    </PageShell>
  );
}
