import { useIntl, useNavigate } from '@umijs/max';
import {
  Alert,
  Button,
  Card,
  Descriptions,
  Drawer,
  Segmented,
  Space,
  Table,
  Tabs,
  Tag,
  Typography,
} from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import { usePeriod } from '@/context/PeriodContext';
import {
  type ActionItem,
  type FindingItem,
  getActions,
  getFindings,
  getPlans,
  getProposals,
  type PlanItem,
  type ProposalItem,
} from '@/services/insight';
import { useShell } from '@/shell/context';

export default function WorklistPage() {
  const intl = useIntl();
  const navigate = useNavigate();
  const shell = useShell();
  const token = shell.getToken();
  const { datasetVersionId } = usePeriod();
  const [actions, setActions] = useState<ActionItem[]>([]);
  const [findings, setFindings] = useState<FindingItem[]>([]);
  const [proposals, setProposals] = useState<ProposalItem[]>([]);
  const [plans, setPlans] = useState<PlanItem[]>([]);
  const [failed, setFailed] = useState(false);
  const [selected, setSelected] = useState<ActionItem | null>(null);
  const t = (id: string) => intl.formatMessage({ id });
  const [stage, setStage] = useState('all');
  const stageOf = (status: string) => {
    if (status === 'CLOSED') return 'closed';
    if (status === 'PENDING_REVIEW') return 'review';
    if (status === 'IN_PROGRESS' || status === 'REOPENED') return 'progress';
    return 'decide';
  };
  const visibleActions =
    stage === 'all'
      ? actions
      : actions.filter((item) => stageOf(item.status) === stage);

  useEffect(() => {
    if (!token) return;
    let active = true;
    getActions(token)
      .then((items) => {
        if (active) setActions(items);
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
    getProposals(token)
      .then((items) => {
        if (active) setProposals(items);
      })
      .catch(() => {
        if (active) setProposals([]);
      });
    getPlans(token)
      .then((items) => {
        if (active) setPlans(items);
      })
      .catch(() => {
        if (active) setPlans([]);
      });
    return () => {
      active = false;
    };
  }, [token, datasetVersionId]);

  return (
    <PageShell
      title={t('menu.worklist')}
      description={t('pages.worklist.description')}
    >
      {failed ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 12 }}
          title={t('pages.worklist.failed')}
        />
      ) : null}
      <Space style={{ marginBottom: 12 }} wrap>
        <Button onClick={() => navigate('/opportunities')}>
          {t('menu.opportunities')}
        </Button>
        <Button onClick={() => navigate('/proposals')}>
          {t('menu.proposals')}
        </Button>
        <Button onClick={() => navigate('/plans')}>{t('menu.plans')}</Button>
        <Button onClick={() => navigate('/findings')}>
          {t('menu.findings')}
        </Button>
        <Button onClick={() => navigate('/reviews')}>
          {t('menu.reviews')}
        </Button>
      </Space>
      <Segmented
        style={{ marginBottom: 12 }}
        value={stage}
        onChange={(value) => setStage(String(value))}
        options={[
          { value: 'all', label: t('pages.worklist.stage.all') },
          { value: 'decide', label: t('pages.worklist.stage.decide') },
          { value: 'progress', label: t('pages.worklist.stage.progress') },
          { value: 'review', label: t('pages.worklist.stage.review') },
          { value: 'closed', label: t('pages.worklist.stage.closed') },
        ]}
      />
      <Tabs
        items={[
          {
            key: 'actions',
            label: `${t('menu.actions')} (${visibleActions.length})`,
            children: (
              <Card size="small">
                <Table
                  size="small"
                  rowKey="id"
                  pagination={false}
                  dataSource={visibleActions}
                  locale={{ emptyText: t('pages.worklist.empty') }}
                  columns={[
                    { title: t('pages.actions.title'), dataIndex: 'title' },
                    {
                      title: t('pages.actions.owner'),
                      dataIndex: 'owner',
                      width: 120,
                    },
                    {
                      title: t('pages.actions.dueDate'),
                      dataIndex: 'dueDate',
                      width: 120,
                    },
                    {
                      title: t('pages.actions.status'),
                      dataIndex: 'status',
                      width: 140,
                      render: (value: string) => <Tag>{value}</Tag>,
                    },
                    {
                      title: t('pages.actions.execution'),
                      dataIndex: 'executionStatus',
                      width: 140,
                      render: (value: string | null | undefined) => (
                        <Tag>{value ?? 'NOT_STARTED'}</Tag>
                      ),
                    },
                    {
                      title: t('pages.actions.effect'),
                      dataIndex: 'effectStatus',
                      width: 120,
                      render: (value: string | null | undefined) => (
                        <Tag>{value ?? 'UNVERIFIED'}</Tag>
                      ),
                    },
                    {
                      title: '',
                      width: 80,
                      render: (_, row) => (
                        <Button
                          type="link"
                          size="small"
                          onClick={() => setSelected(row)}
                        >
                          {t('pages.reports.view')}
                        </Button>
                      ),
                    },
                  ]}
                />
              </Card>
            ),
          },
          {
            key: 'findings',
            label: `${t('menu.findings')} (${findings.length})`,
            children: (
              <Card size="small">
                <Table
                  size="small"
                  rowKey={(row) => `${row.ruleId}-${row.objectKey}`}
                  pagination={false}
                  dataSource={findings}
                  locale={{ emptyText: t('pages.worklist.empty') }}
                  columns={[
                    {
                      title: t('pages.overview.table.rule'),
                      dataIndex: 'ruleId',
                      width: 90,
                    },
                    {
                      title: t('pages.overview.table.object'),
                      dataIndex: 'objectKey',
                    },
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
            ),
          },
          {
            key: 'proposals',
            label: `${t('menu.proposals')} (${proposals.length})`,
            children: (
              <Card size="small">
                <Table
                  size="small"
                  rowKey="id"
                  pagination={false}
                  dataSource={proposals}
                  locale={{ emptyText: t('pages.proposals.empty') }}
                  columns={[
                    { title: t('pages.actions.title'), dataIndex: 'title' },
                    {
                      title: t('pages.actions.owner'),
                      dataIndex: 'owner',
                      width: 120,
                    },
                    {
                      title: t('common.status'),
                      dataIndex: 'status',
                      width: 120,
                      render: (value: string) => <Tag>{value}</Tag>,
                    },
                    {
                      title: t('pages.actions.dueDate'),
                      dataIndex: 'dueDate',
                      width: 120,
                    },
                  ]}
                />
              </Card>
            ),
          },
          {
            key: 'plans',
            label: `${t('menu.plans')} (${plans.length})`,
            children: (
              <Card size="small">
                <Table
                  size="small"
                  rowKey="id"
                  pagination={false}
                  dataSource={plans}
                  locale={{ emptyText: t('pages.plans.empty') }}
                  columns={[
                    { title: t('pages.actions.title'), dataIndex: 'title' },
                    {
                      title: t('pages.actions.owner'),
                      dataIndex: 'owner',
                      width: 120,
                    },
                    {
                      title: t('pages.plans.period'),
                      dataIndex: 'period',
                      width: 110,
                    },
                    {
                      title: t('common.status'),
                      dataIndex: 'status',
                      width: 120,
                      render: (value: string) => <Tag>{value}</Tag>,
                    },
                    { title: t('pages.plans.target'), dataIndex: 'target' },
                    { title: t('pages.actions.measure'), dataIndex: 'measure' },
                  ]}
                />
              </Card>
            ),
          },
        ]}
      />
      <Drawer
        open={Boolean(selected)}
        size={520}
        title={selected?.title}
        onClose={() => setSelected(null)}
      >
        {selected ? (
          <Space orientation="vertical" size={16} style={{ width: '100%' }}>
            <Descriptions column={1} size="small">
              <Descriptions.Item label={t('pages.actions.owner')}>
                {selected.owner ?? '-'}
              </Descriptions.Item>
              <Descriptions.Item label={t('pages.actions.dueDate')}>
                {selected.dueDate ?? '-'}
              </Descriptions.Item>
              <Descriptions.Item label={t('pages.actions.status')}>
                {selected.status}
              </Descriptions.Item>
              <Descriptions.Item label={t('pages.actions.decision')}>
                {selected.decisionStatus ?? '-'}
              </Descriptions.Item>
              <Descriptions.Item label={t('pages.actions.execution')}>
                {selected.executionStatus ?? '-'}
              </Descriptions.Item>
              <Descriptions.Item label={t('pages.actions.effect')}>
                {selected.effectStatus ?? '-'}
              </Descriptions.Item>
              <Descriptions.Item label={t('pages.actions.measure')}>
                {selected.measure ?? '-'}
              </Descriptions.Item>
            </Descriptions>
            <Space wrap>
              <Button onClick={() => navigate('/findings')}>
                {t('menu.findings')}
              </Button>
              <Button onClick={() => navigate('/proposals')}>
                {t('menu.proposals')}
              </Button>
              <Button onClick={() => navigate('/plans')}>
                {t('menu.plans')}
              </Button>
            </Space>
            <Typography.Paragraph type="secondary">
              {selected.verification ?? selected.evidenceNote ?? ''}
            </Typography.Paragraph>
          </Space>
        ) : null}
      </Drawer>
    </PageShell>
  );
}
