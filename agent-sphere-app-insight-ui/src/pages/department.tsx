import { useIntl, useNavigate } from '@umijs/max';
import {
  Alert,
  Button,
  Card,
  Col,
  Row,
  Space,
  Table,
  Tag,
  Typography,
} from 'antd';
import { useEffect, useState } from 'react';
import { MetricCard } from '@/components/MetricCard';
import { PageShell } from '@/components/PageShell';
import {
  type ActionItem,
  getActions,
  getOverview,
  getStrategy,
  type OverviewVO,
  type StrategyResult,
} from '@/services/insight';
import { useShell } from '@/shell/context';

const METRIC_NAMES: Record<string, string> = {
  SALES_REVENUE: 'pages.overview.metric.revenue',
  DIRECT_COST: 'pages.metrics.summary.breakdown.directCost',
  GROSS_MARGIN: 'pages.profit.driver.grossMargin',
  OPERATING_PROFIT: 'pages.profit.metric.operatingProfit',
  EXPENSE_RATE: 'pages.profit.driver.opexRatio',
};

const RATIO_METRICS = new Set(['GROSS_MARGIN', 'EXPENSE_RATE']);

export default function DepartmentPage() {
  const intl = useIntl();
  const navigate = useNavigate();
  const shell = useShell();
  const token = shell.getToken();
  const user = shell.getUser();
  const [overview, setOverview] = useState<OverviewVO | null>(null);
  const [actions, setActions] = useState<ActionItem[]>([]);
  const [strategy, setStrategy] = useState<StrategyResult | null>(null);
  const [failed, setFailed] = useState(false);
  const t = (id: string) => intl.formatMessage({ id });
  const raw = localStorage.getItem('insight.datasetVersionId');
  const datasetVersionId = raw ? Number(raw) : 0;

  useEffect(() => {
    if (!token) return;
    let active = true;
    getOverview(token, datasetVersionId || undefined)
      .then((data) => {
        if (active) setOverview(data);
      })
      .catch(() => setFailed(true));
    getActions(token)
      .then((data) => {
        if (!active) return;
        const mine = data.filter(
          (item) => !item.owner || item.owner === user.name,
        );
        setActions(mine);
      })
      .catch(() => setFailed(true));
    if (datasetVersionId) {
      getStrategy(token, datasetVersionId)
        .then((data) => {
          if (active) setStrategy(data);
        })
        .catch(() => setFailed(true));
    }
    return () => {
      active = false;
    };
  }, [token, datasetVersionId, user.name]);

  return (
    <PageShell
      title={t('menu.department')}
      description={t('pages.department.description')}
    >
      {failed ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 12 }}
          title={t('common.loadFailed')}
        />
      ) : null}
      <Typography.Paragraph type="secondary">
        {`${t('pages.actions.owner')}: ${user.name || '-'}`}
      </Typography.Paragraph>
      <Space style={{ marginBottom: 12 }} wrap>
        <Button onClick={() => navigate('/deliveries')}>
          {t('menu.deliveries')}
        </Button>
        <Button onClick={() => navigate('/budgets')}>
          {t('menu.budgets')}
        </Button>
        <Button onClick={() => navigate('/cashflow')}>
          {t('menu.cashflow')}
        </Button>
      </Space>
      <Row gutter={[16, 16]} style={{ marginBottom: 16 }}>
        {Object.keys(METRIC_NAMES).map((code) => (
          <Col span={6} key={code}>
            <MetricCard
              title={t(METRIC_NAMES[code])}
              value={
                overview?.metrics?.find((item) => item.code === code)?.value ??
                null
              }
              suffix={
                RATIO_METRICS.has(code) ? undefined : t('common.unit.yuan')
              }
            />
          </Col>
        ))}
      </Row>
      <Space orientation="vertical" size={16} style={{ width: '100%' }}>
        <Card size="small" title={t('pages.reviews.pending')}>
          <Table
            size="small"
            rowKey="id"
            pagination={false}
            dataSource={actions}
            locale={{ emptyText: t('pages.plans.empty') }}
            columns={[
              { title: t('pages.actions.title'), dataIndex: 'title' },
              {
                title: t('pages.actions.dueDate'),
                dataIndex: 'dueDate',
                width: 130,
              },
              {
                title: t('common.status'),
                dataIndex: 'status',
                width: 130,
                render: (value: string) => <Tag color="blue">{value}</Tag>,
              },
            ]}
          />
        </Card>
        <Card size="small" title={t('menu.strategy')}>
          <Table
            size="small"
            rowKey={(row) => `${row.code}-${row.objectKey ?? ''}`}
            pagination={false}
            dataSource={strategy?.signals ?? []}
            locale={{ emptyText: t('pages.strategy.empty') }}
            columns={[
              {
                title: t('pages.strategy.severity'),
                dataIndex: 'severity',
                width: 110,
                render: (value: string) => <Tag>{value}</Tag>,
              },
              {
                title: t('pages.strategy.code'),
                dataIndex: 'code',
                render: (value: string) => t(`pages.strategy.signal.${value}`),
              },
              {
                title: t('pages.strategy.object'),
                dataIndex: 'objectKey',
                render: (value: string | null) => value ?? '-',
              },
            ]}
          />
        </Card>
      </Space>
    </PageShell>
  );
}
