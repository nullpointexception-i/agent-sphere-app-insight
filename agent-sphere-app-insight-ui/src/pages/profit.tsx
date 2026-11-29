import { useIntl } from '@umijs/max';
import type { TableColumnsType } from 'antd';
import { Alert, Card, Col, Row, Table, Tag, Typography } from 'antd';
import { useEffect, useState } from 'react';
import { MetricCard } from '@/components/MetricCard';
import { PageShell } from '@/components/PageShell';
import {
  executePackMetricAuto,
  type FindingItem,
  getFindings,
  type PackMetricResult,
} from '@/services/insight';
import { useShell } from '@/shell/context';

const DATASET_VERSION_KEY = 'insight.datasetVersionId';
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

export default function ProfitPage() {
  const intl = useIntl();
  const shell = useShell();
  const token = shell.getToken();
  const [metrics, setMetrics] = useState<PackMetricResult[]>([]);
  const [findings, setFindings] = useState<FindingItem[]>([]);
  const [failed, setFailed] = useState(false);
  const packCode = String(shell.appConfig?.packCode ?? 'manufacturing');
  const t = (id: string) => intl.formatMessage({ id });
  const raw = localStorage.getItem(DATASET_VERSION_KEY);
  const datasetVersionId = raw ? Number(raw) : 0;

  useEffect(() => {
    if (!token) return;
    let active = true;
    Promise.allSettled(
      METRIC_CODES.map((code) =>
        executePackMetricAuto(token, code, packCode, '2026-10'),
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
    }
    return () => {
      active = false;
    };
  }, [token, packCode, datasetVersionId]);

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
