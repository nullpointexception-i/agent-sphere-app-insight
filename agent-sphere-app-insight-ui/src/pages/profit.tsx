import { useIntl } from '@umijs/max';
import type { TableColumnsType } from 'antd';
import { Alert, Card, Col, Row, Table, Tag, Typography } from 'antd';
import { useEffect, useState } from 'react';
import { MetricCard } from '@/components/MetricCard';
import { PageShell } from '@/components/PageShell';
import { usePeriod } from '@/context/PeriodContext';
import {
  executePackMetricAuto,
  type FindingItem,
  getFindings,
  getMetricBreakdown,
  type MetricBreakdownItem,
  type PackMetricResult,
} from '@/services/insight';
import { useShell } from '@/shell/context';

const METRIC_CODES = ['REV', 'GM', 'CONTRIB', 'OP'] as const;
const METRIC_LABEL_KEYS: Record<string, string> = {
  REV: 'pages.profit.metric.revenue',
  GM: 'pages.profit.metric.grossProfit',
  CONTRIB: 'pages.profit.metric.contribution',
  OP: 'pages.profit.metric.operatingProfit',
};

interface ProfitMetricRow {
  key: string;
  code: string;
  value: number | null;
  unit: string;
  datasetVersionId?: number;
}

const CONTRIBUTION_LIMIT = 10;

function topRows(items: MetricBreakdownItem[]) {
  return [...items]
    .sort((left, right) => (right.value ?? 0) - (left.value ?? 0))
    .slice(0, CONTRIBUTION_LIMIT);
}

export default function ProfitPage() {
  const intl = useIntl();
  const shell = useShell();
  const token = shell.getToken();
  const [metrics, setMetrics] = useState<PackMetricResult[]>([]);
  const [findings, setFindings] = useState<FindingItem[]>([]);
  const [productRows, setProductRows] = useState<MetricBreakdownItem[]>([]);
  const [customerRows, setCustomerRows] = useState<MetricBreakdownItem[]>([]);
  const [failed, setFailed] = useState(false);
  const packCode = String(shell.appConfig?.packCode ?? 'manufacturing');
  const t = (id: string) => intl.formatMessage({ id });
  const { period, datasetVersionId } = usePeriod();

  useEffect(() => {
    if (!token) return;
    let active = true;
    Promise.allSettled(
      METRIC_CODES.map((code) =>
        executePackMetricAuto(token, code, packCode, period),
      ),
    )
      .then((results) => {
        if (!active) return;
        const values = results
          .filter(
            (result): result is PromiseFulfilledResult<PackMetricResult> =>
              result.status === 'fulfilled',
          )
          .map((result) => result.value);
        setMetrics(values);
        setFailed(values.length === 0);
      })
      .catch(() => {
        if (active) setFailed(true);
      });
    if (datasetVersionId > 0) {
      getFindings(token, datasetVersionId)
        .then((items) => {
          if (active) setFindings(items);
        })
        .catch(() => {
          if (active) setFindings([]);
        });
      getMetricBreakdown(token, 'REV', datasetVersionId, 'product')
        .then((data) => {
          if (active) setProductRows(data.items);
        })
        .catch(() => {
          if (active) setProductRows([]);
        });
      getMetricBreakdown(token, 'REV', datasetVersionId, 'customer')
        .then((data) => {
          if (active) setCustomerRows(data.items);
        })
        .catch(() => {
          if (active) setCustomerRows([]);
        });
    }
    return () => {
      active = false;
    };
  }, [token, packCode, period, datasetVersionId]);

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

  const metricValue = (code: string) => {
    const metric = metrics.find((item) => item.metricCode === code);
    return metric?.value ?? null;
  };
  const revenue = metricValue('REV');
  const grossProfit = metricValue('GM');
  const operatingProfit = metricValue('OP');
  const costOfSales =
    revenue != null && grossProfit != null ? revenue - grossProfit : null;
  const operatingExpense =
    grossProfit != null && operatingProfit != null
      ? grossProfit - operatingProfit
      : null;
  const ratio = (value: number | null) =>
    value != null && revenue ? value / revenue : null;
  const grossMargin = ratio(grossProfit);
  const operatingExpenseRatio = ratio(operatingExpense);
  const operatingMargin = ratio(operatingProfit);
  const driverRows = [
    {
      key: 'GM_RATIO',
      labelKey: 'pages.profit.driver.grossMargin',
      formula: 'GM / REV',
      value: grossMargin,
    },
    {
      key: 'OPEX_RATIO',
      labelKey: 'pages.profit.driver.opexRatio',
      formula: '(GM - OP) / REV',
      value: operatingExpenseRatio,
    },
    {
      key: 'OP_RATIO',
      labelKey: 'pages.profit.driver.operatingMargin',
      formula: 'GM / REV - (GM - OP) / REV',
      value: operatingMargin,
    },
  ];
  const bridgeRows = [
    {
      key: 'REV',
      labelKey: 'pages.profit.metric.revenue',
      value: revenue,
      negative: false,
    },
    {
      key: 'COGS',
      labelKey: 'pages.profit.bridge.cogs',
      value: costOfSales,
      negative: true,
    },
    {
      key: 'GM',
      labelKey: 'pages.profit.metric.grossProfit',
      value: grossProfit,
      negative: false,
    },
    {
      key: 'OPEX',
      labelKey: 'pages.profit.bridge.opex',
      value: operatingExpense,
      negative: true,
    },
    {
      key: 'OP',
      labelKey: 'pages.profit.metric.operatingProfit',
      value: operatingProfit,
      negative: false,
    },
  ];

  const columns: TableColumnsType<ProfitMetricRow> = [
    { title: t('pages.metrics.code'), dataIndex: 'code', width: 100 },
    {
      title: t('pages.metrics.name'),
      dataIndex: 'code',
      render: (code: string) =>
        t(METRIC_LABEL_KEYS[code] ?? 'pages.metrics.name'),
    },
    { title: t('pages.metrics.unit'), dataIndex: 'unit', width: 90 },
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
            <Col span={6} key={code}>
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
                const percent = ratio(row.value);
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
          dataSource={driverRows}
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
      <Row gutter={[16, 16]} style={{ marginTop: 16 }}>
        <Col span={12}>
          <Card size="small" title={t('pages.profit.productContribution')}>
            <Table
              size="small"
              rowKey="objectKey"
              pagination={false}
              dataSource={topRows(productRows)}
              locale={{ emptyText: t('pages.profit.contributionEmpty') }}
              columns={[
                {
                  title: t('pages.profit.contributionName'),
                  dataIndex: 'objectKey',
                },
                {
                  title: t('pages.profit.contributionValue'),
                  dataIndex: 'value',
                  width: 160,
                  render: (value: number | null) =>
                    value == null ? '-' : value.toLocaleString(),
                },
              ]}
            />
          </Card>
        </Col>
        <Col span={12}>
          <Card size="small" title={t('pages.profit.customerContribution')}>
            <Table
              size="small"
              rowKey="objectKey"
              pagination={false}
              dataSource={topRows(customerRows)}
              locale={{ emptyText: t('pages.profit.contributionEmpty') }}
              columns={[
                {
                  title: t('pages.profit.contributionName'),
                  dataIndex: 'objectKey',
                },
                {
                  title: t('pages.profit.contributionValue'),
                  dataIndex: 'value',
                  width: 160,
                  render: (value: number | null) =>
                    value == null ? '-' : value.toLocaleString(),
                },
              ]}
            />
          </Card>
        </Col>
      </Row>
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
