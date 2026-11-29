import { Line } from '@ant-design/plots';
import { useIntl, useNavigate } from '@umijs/max';
import type { TableColumnsType } from 'antd';
import {
  Alert,
  Button,
  Card,
  Col,
  Descriptions,
  Drawer,
  Row,
  Select,
  Table,
  Tag,
} from 'antd';
import { useEffect, useState } from 'react';
import { MetricCard } from '@/components/MetricCard';
import { PageCapabilityAlert } from '@/components/PageCapabilityAlert';
import { PageShell } from '@/components/PageShell';
import { usePeriod } from '@/context/PeriodContext';
import { usePageCapability } from '@/hooks/usePageCapability';
import {
  executePackMetricAuto,
  getMetricBreakdown,
  getMetricDefinitions,
  getMetricSeries,
  getOverview,
  getPackMetricDefinitions,
  type MetricBreakdown,
  type MetricDefinition,
  type MetricSeries,
  type OverviewVO,
  type PackMetricDefinition,
  type PackMetricResult,
} from '@/services/insight';
import { useShell } from '@/shell/context';

interface MetricRow {
  key: string;
  code: string;
  unit: string;
  value: number | null;
}

const METRIC_NAMES: Record<string, string> = {
  REV: 'pages.metrics.name.revenue',
  GM: 'pages.metrics.name.grossProfit',
  CONTRIB: 'pages.metrics.name.contribution',
  OTD: 'pages.metrics.name.onTimeRate',
  AR: 'pages.metrics.name.receivable',
};

const METRIC_UNITS: Record<string, string> = {
  REV: 'CNY',
  GM: 'CNY',
  CONTRIB: 'CNY',
  OTD: 'RATIO',
  AR: 'CNY',
};

export default function MetricsPage() {
  const intl = useIntl();
  const navigate = useNavigate();
  const shell = useShell();
  const token = shell.getToken();
  const [overview, setOverview] = useState<OverviewVO | null>(null);
  const [definitions, setDefinitions] = useState<MetricDefinition[]>([]);
  const [failed, setFailed] = useState(false);
  const [seriesCode, setSeriesCode] = useState('REV');
  const [series, setSeries] = useState<MetricSeries | null>(null);
  const [breakdown, setBreakdown] = useState<MetricBreakdown | null>(null);
  const [detail, setDetail] = useState<MetricDefinition | null>(null);
  const [packDefinitions, setPackDefinitions] = useState<
    PackMetricDefinition[]
  >([]);
  const [packResult, setPackResult] = useState<PackMetricResult | null>(null);
  const [packBusy, setPackBusy] = useState<string | null>(null);
  const [packFailed, setPackFailed] = useState(false);
  const packCode = String(shell.appConfig?.packCode ?? 'manufacturing');
  const t = (id: string) => intl.formatMessage({ id });
  const { period, datasetVersionId } = usePeriod();
  const capability = usePageCapability('metrics');

  useEffect(() => {
    if (!token) return;
    const versionId = datasetVersionId;
    let active = true;
    getOverview(
      token,
      Number.isFinite(versionId) && versionId > 0 ? versionId : undefined,
    )
      .then((data) => {
        if (active) {
          setOverview(data);
          setFailed(false);
        }
      })
      .catch(() => {
        if (active) setFailed(true);
      });
    getMetricDefinitions(token)
      .then((data) => {
        if (active) setDefinitions(data);
      })
      .catch(() => {
        // Definitions are optional for the cards; the table keeps its labels.
      });
    return () => {
      active = false;
    };
  }, [token, datasetVersionId]);

  useEffect(() => {
    if (!token) return;
    let active = true;
    getPackMetricDefinitions(token, packCode)
      .then((data) => {
        if (active) setPackDefinitions(data);
      })
      .catch(() => {
        if (active) setPackDefinitions([]);
      });
    return () => {
      active = false;
    };
  }, [token, packCode]);

  useEffect(() => {
    if (!token || !datasetVersionId) return;
    let active = true;
    getMetricSeries(token, seriesCode, datasetVersionId)
      .then((data) => {
        if (active) setSeries(data);
      })
      .catch(() => {
        if (active) setSeries(null);
      });
    getMetricBreakdown(token, seriesCode, datasetVersionId)
      .then((data) => {
        if (active) setBreakdown(data);
      })
      .catch(() => {
        if (active) setBreakdown(null);
      });
    return () => {
      active = false;
    };
  }, [token, seriesCode, datasetVersionId]);

  const metricValue = (code: string) =>
    overview?.metrics?.find((item) => item.code === code)?.value ?? null;

  const runPackMetric = async (code: string) => {
    if (!token) return;
    setPackBusy(code);
    try {
      setPackResult(await executePackMetricAuto(token, code, packCode, period));
      setPackFailed(false);
    } catch {
      setPackFailed(true);
    } finally {
      setPackBusy(null);
    }
  };

  const rows: MetricRow[] = Object.keys(METRIC_NAMES).map((code) => ({
    key: code,
    code,
    unit: METRIC_UNITS[code],
    value: metricValue(code),
  }));

  const definitionFor = (code: string) =>
    definitions.find((item) => item.code === code);

  const columns: TableColumnsType<MetricRow> = [
    { title: t('pages.metrics.code'), dataIndex: 'code', width: 110 },
    {
      title: t('pages.metrics.name'),
      dataIndex: 'code',
      render: (code: string) => t(METRIC_NAMES[code]),
    },
    { title: t('pages.metrics.unit'), dataIndex: 'unit', width: 90 },
    {
      title: t('pages.metrics.value'),
      dataIndex: 'value',
      width: 170,
      render: (value: number | null) =>
        value === null ? '-' : value.toLocaleString(),
    },
    {
      title: t('pages.metrics.definition'),
      dataIndex: 'code',
      render: (code: string) =>
        t(`pages.metrics.definition.${code.toLowerCase()}`),
    },
    {
      title: '',
      width: 110,
      render: (_, row) => (
        <Button
          type="link"
          size="small"
          onClick={() => setDetail(definitionFor(row.code) ?? null)}
        >
          {t('pages.metrics.detail')}
        </Button>
      ),
    },
  ];

  const chartData = (series?.points ?? []).filter(
    (point) => point.value !== null,
  );

  return (
    <PageShell
      title={t('menu.metrics')}
      description={t('pages.metrics.description')}
    >
      <PageCapabilityAlert capability={capability} />
      {failed ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 16 }}
          title={t('pages.metrics.loadFailed')}
        />
      ) : null}
      <Row gutter={[16, 16]} style={{ marginBottom: 16 }}>
        {Object.keys(METRIC_NAMES).map((code) => (
          <Col span={6} key={code}>
            <MetricCard
              title={t(METRIC_NAMES[code])}
              value={metricValue(code)}
              suffix={
                METRIC_UNITS[code] === 'CNY' ? t('common.unit.yuan') : undefined
              }
              precision={2}
            />
          </Col>
        ))}
      </Row>
      <Card size="small" title={t('pages.metrics.tableTitle')}>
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
        title={t('pages.metrics.seriesTitle')}
        extra={
          <Select
            size="small"
            value={seriesCode}
            options={Object.keys(METRIC_NAMES).map((code) => ({
              value: code,
              label: code,
            }))}
            onChange={setSeriesCode}
            style={{ width: 120 }}
          />
        }
      >
        {chartData.length ? (
          <Line
            data={chartData.map((point) => ({
              version: point.datasetVersion,
              value: point.value,
            }))}
            xField="version"
            yField="value"
            height={240}
            point={{ size: 3 }}
          />
        ) : null}
        <Table
          size="small"
          rowKey="datasetVersion"
          pagination={false}
          dataSource={series?.points ?? []}
          locale={{ emptyText: t('pages.metrics.seriesEmpty') }}
          columns={[
            {
              title: t('pages.trusted.asOf'),
              dataIndex: 'asOf',
              width: 140,
            },
            {
              title: t('pages.trusted.datasetVersion'),
              dataIndex: 'datasetVersion',
            },
            {
              title: t('pages.metrics.value'),
              dataIndex: 'value',
              width: 180,
              render: (value: number | null) =>
                value === null ? '-' : value.toLocaleString(),
            },
          ]}
        />
      </Card>
      <Card
        size="small"
        style={{ marginTop: 16 }}
        title={t('pages.metrics.breakdownTitle')}
        extra={
          <Button size="small" onClick={() => navigate('/strategy')}>
            {t('menu.strategy')}
          </Button>
        }
      >
        <Table
          size="small"
          rowKey="objectKey"
          pagination={false}
          dataSource={breakdown?.items ?? []}
          locale={{ emptyText: t('pages.metrics.breakdownEmpty') }}
          columns={[
            { title: t('pages.metrics.dimension'), dataIndex: 'objectKey' },
            {
              title: t('pages.metrics.value'),
              dataIndex: 'value',
              width: 180,
              render: (value: number | null) =>
                value === null ? '-' : value.toLocaleString(),
            },
          ]}
        />
      </Card>

      <Card
        size="small"
        style={{ marginTop: 16 }}
        title={t('pages.metrics.packTitle')}
      >
        {packFailed ? (
          <Alert
            type="warning"
            showIcon
            style={{ marginBottom: 12 }}
            title={t('pages.metrics.packFailed')}
          />
        ) : null}
        <Table<PackMetricDefinition>
          size="small"
          rowKey="code"
          pagination={false}
          dataSource={packDefinitions}
          locale={{ emptyText: t('pages.metrics.packEmpty') }}
          columns={[
            { title: t('pages.metrics.code'), dataIndex: 'code', width: 100 },
            { title: t('pages.metrics.name'), dataIndex: 'name' },
            { title: t('pages.metrics.unit'), dataIndex: 'unit', width: 90 },
            {
              title: t('pages.metrics.packFormula'),
              dataIndex: 'formula',
              ellipsis: true,
            },
            {
              title: '',
              width: 100,
              render: (_, record) => (
                <Button
                  size="small"
                  loading={packBusy === record.code}
                  onClick={() => void runPackMetric(record.code)}
                >
                  {t('pages.metrics.packExecute')}
                </Button>
              ),
            },
          ]}
        />
        {packResult ? (
          <Alert
            type="success"
            showIcon
            style={{ marginTop: 12 }}
            title={`${packResult.metricCode}: ${packResult.value ?? '-'} ${
              packResult.unit ?? ''
            }`}
            description={`${t('pages.metrics.packResult')} · dataset ${
              packResult.datasetVersionId
            }`}
          />
        ) : null}
      </Card>

      <Drawer
        open={Boolean(detail)}
        title={t('pages.metrics.detailTitle')}
        size={420}
        onClose={() => setDetail(null)}
      >
        <Descriptions column={1} size="small">
          <Descriptions.Item label={t('pages.metrics.code')}>
            {detail?.code}
          </Descriptions.Item>
          <Descriptions.Item label={t('pages.metrics.name')}>
            {detail?.name}
          </Descriptions.Item>
          <Descriptions.Item label={t('pages.metrics.unit')}>
            {detail?.unit}
          </Descriptions.Item>
          <Descriptions.Item label={t('pages.metrics.definition')}>
            {detail?.definition ?? '-'}
          </Descriptions.Item>
          <Descriptions.Item label={t('pages.metrics.limitations')}>
            {detail?.limitations ?? '-'}
          </Descriptions.Item>
          <Descriptions.Item label={t('common.version')}>
            <Tag>{detail?.version ?? '-'}</Tag>
          </Descriptions.Item>
        </Descriptions>
      </Drawer>
    </PageShell>
  );
}
