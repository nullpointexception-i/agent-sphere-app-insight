import { useIntl, useNavigate } from '@umijs/max';
import type { TableColumnsType } from 'antd';
import {
  Alert,
  Button,
  Col,
  Input,
  Row,
  Space,
  Table,
  Tag,
  Typography,
} from 'antd';
import { useEffect, useState } from 'react';
import { MetricCard } from '@/components/MetricCard';
import { PageShell } from '@/components/PageShell';
import { usePeriod } from '@/context/PeriodContext';
import {
  getOverview,
  getPackMetricResults,
  type OverviewFinding,
  type OverviewVO,
  type PackMetricResult,
} from '@/services/insight';
import { useShell } from '@/shell/context';

interface FindingRow {
  key: string;
  rule: string;
  object: string;
  amount: number;
  status: string;
}

const METRIC_LABEL_KEYS: Record<string, string> = {
  REV: 'pages.overview.metric.revenue',
  GM: 'pages.overview.metric.grossProfit',
  CONTRIB: 'pages.overview.metric.contribution',
  OTD: 'pages.overview.metric.onTimeRate',
  AR: 'pages.overview.metric.receivable',
};

const METRIC_UNITS: Record<string, 'CNY' | 'RATIO'> = {
  REV: 'CNY',
  GM: 'CNY',
  CONTRIB: 'CNY',
  OTD: 'RATIO',
  AR: 'CNY',
};

const DATA_NATURE_IMPORTED = 'IMPORTED';
const DATA_NATURE_EMPTY = 'EMPTY';

export default function OverviewPage() {
  const intl = useIntl();
  const navigate = useNavigate();
  const shell = useShell();
  const user = shell.getUser();
  const token = shell.getToken();
  const { datasetVersionId, period } = usePeriod();
  const packCode = String(shell.appConfig?.packCode ?? 'manufacturing');
  const [overview, setOverview] = useState<OverviewVO | null>(null);
  const [packResults, setPackResults] = useState<
    Record<string, PackMetricResult>
  >({});
  const [loadFailed, setLoadFailed] = useState(false);
  const [question, setQuestion] = useState('');
  const t = (id: string) => intl.formatMessage({ id });

  const ask = () => {
    if (!question.trim()) return;
    localStorage.setItem('insight.pendingQuestion', question.trim());
    setQuestion('');
    navigate('/ask');
  };

  useEffect(() => {
    if (!token) {
      return;
    }
    let active = true;
    getOverview(
      token,
      Number.isFinite(datasetVersionId) && datasetVersionId > 0
        ? datasetVersionId
        : undefined,
    )
      .then((data: OverviewVO) => {
        if (active) {
          setOverview(data);
          setLoadFailed(false);
        }
      })
      .catch(() => {
        if (active) {
          setLoadFailed(true);
        }
      });
    return () => {
      active = false;
    };
  }, [token, datasetVersionId]);

  useEffect(() => {
    if (!token || !period) return;
    let active = true;
    getPackMetricResults(token, packCode, undefined, period)
      .then((items) => {
        if (!active) return;
        const map: Record<string, PackMetricResult> = {};
        for (const item of items) {
          const existing = map[item.metricCode];
          if (!existing || item.id > existing.id) {
            map[item.metricCode] = item;
          }
        }
        setPackResults(map);
      })
      .catch(() => {
        if (active) setPackResults({});
      });
    return () => {
      active = false;
    };
  }, [token, packCode, period]);

  const metricValue = (code: string) =>
    packResults[code]?.value ??
    overview?.metrics?.find((item) => item.code === code)?.value ??
    null;

  const findings = overview?.findings ?? [];
  const rows: FindingRow[] = findings.map((item: OverviewFinding, index) => ({
    key: `${item.ruleId}-${index}`,
    rule: item.ruleId,
    object: item.objectKey,
    amount: item.amount,
    status: item.status,
  }));

  const columns: TableColumnsType<FindingRow> = [
    { title: t('pages.overview.table.rule'), dataIndex: 'rule', width: 80 },
    { title: t('pages.overview.table.object'), dataIndex: 'object' },
    {
      title: t('pages.overview.table.amount'),
      dataIndex: 'amount',
      width: 140,
      render: (value: number) => (value ? value.toLocaleString() : '-'),
    },
    {
      title: t('pages.overview.table.status'),
      dataIndex: 'status',
      width: 140,
      render: (value: string) => (
        <Tag>
          {value === 'PENDING' ? t('pages.overview.status.pending') : value}
        </Tag>
      ),
    },
  ];

  const dataNature = overview?.dataNature ?? DATA_NATURE_EMPTY;

  return (
    <PageShell
      title={t('pages.overview.title')}
      description={t('pages.overview.description')}
    >
      <Alert
        type="info"
        showIcon
        style={{ marginBottom: 16 }}
        title={`${t('pages.overview.tenant')} #${user.tenantId} / ${user.name}`}
        description={t('pages.overview.tenantDescription')}
      />

      <Space.Compact style={{ width: '100%', marginBottom: 16 }}>
        <Input
          value={question}
          onChange={(event) => setQuestion(event.target.value)}
          onPressEnter={ask}
          placeholder={t('pages.overview.quickAsk')}
        />
        <Button type="primary" onClick={ask}>
          {t('pages.overview.askNow')}
        </Button>
      </Space.Compact>

      {loadFailed ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 16 }}
          title={t('pages.overview.loadFailed')}
          description={t('pages.overview.loadFailedDesc')}
        />
      ) : null}

      {dataNature === DATA_NATURE_EMPTY ? (
        <Alert
          type="info"
          showIcon
          style={{ marginBottom: 16 }}
          title={t('pages.overview.noDatasetTitle')}
          description={t('pages.overview.noDataset')}
          action={
            <Button size="small" onClick={() => navigate('/datasources')}>
              {t('pages.overview.action.datasources')}
            </Button>
          }
        />
      ) : null}

      <Space style={{ marginBottom: 12 }}>
        {dataNature === DATA_NATURE_IMPORTED ? (
          <Tag color="green">{t('pages.overview.dataNature.imported')}</Tag>
        ) : null}
        {overview?.period ? (
          <Typography.Text type="secondary">{overview.period}</Typography.Text>
        ) : null}
      </Space>

      <Row gutter={[16, 16]} style={{ marginBottom: 16 }}>
        {Object.keys(METRIC_LABEL_KEYS).map((code) => {
          const unit = METRIC_UNITS[code];
          return (
            <Col span={6} key={code}>
              <MetricCard
                title={t(METRIC_LABEL_KEYS[code])}
                value={metricValue(code)}
                suffix={unit === 'CNY' ? t('common.unit.yuan') : undefined}
                precision={2}
              />
            </Col>
          );
        })}
      </Row>

      <Space style={{ marginBottom: 12 }}>
        <Button type="primary" onClick={() => navigate('/findings')}>
          {t('pages.overview.action.findings')}
        </Button>
        <Button onClick={() => navigate('/reports')}>
          {t('pages.overview.action.reports')}
        </Button>
        <Button onClick={() => navigate('/datasources')}>
          {t('pages.overview.action.datasources')}
        </Button>
        <Button onClick={() => navigate('/chat')}>
          {t('pages.overview.action.chat')}
        </Button>
        <Button onClick={() => navigate('/jobs')}>
          {t('pages.overview.action.jobs')}
        </Button>
        <Button onClick={() => navigate('/settings')}>
          {t('pages.overview.action.settings')}
        </Button>
      </Space>

      <Typography.Title level={5}>
        {t('pages.overview.findings.title')}
      </Typography.Title>
      <Table
        size="small"
        rowKey="key"
        columns={columns}
        dataSource={rows}
        pagination={false}
        locale={{ emptyText: t('pages.overview.findings.empty') }}
      />
    </PageShell>
  );
}
