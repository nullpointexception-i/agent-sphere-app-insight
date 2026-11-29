import { useIntl, useNavigate } from '@umijs/max';
import { Alert, Button, Card, Space, Table, Tabs, Tag } from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import {
  type ActionItem,
  type FindingItem,
  getActions,
  getFindings,
} from '@/services/insight';
import { useShell } from '@/shell/context';

const DATASET_VERSION_KEY = 'insight.datasetVersionId';

export default function WorklistPage() {
  const intl = useIntl();
  const navigate = useNavigate();
  const shell = useShell();
  const token = shell.getToken();
  const [actions, setActions] = useState<ActionItem[]>([]);
  const [findings, setFindings] = useState<FindingItem[]>([]);
  const [failed, setFailed] = useState(false);
  const t = (id: string) => intl.formatMessage({ id });
  const raw = localStorage.getItem(DATASET_VERSION_KEY);
  const datasetVersionId = raw ? Number(raw) : 0;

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
        <Button onClick={() => navigate('/actions')}>
          {t('menu.actions')}
        </Button>
        <Button onClick={() => navigate('/findings')}>
          {t('menu.findings')}
        </Button>
        <Button onClick={() => navigate('/reviews')}>
          {t('menu.reviews')}
        </Button>
      </Space>
      <Tabs
        items={[
          {
            key: 'actions',
            label: `${t('menu.actions')} (${actions.length})`,
            children: (
              <Card size="small">
                <Table
                  size="small"
                  rowKey="id"
                  pagination={false}
                  dataSource={actions}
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
        ]}
      />
    </PageShell>
  );
}
