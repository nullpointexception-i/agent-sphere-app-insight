import { useIntl } from '@umijs/max';
import { Alert, Button, Card, Space, Table, Tag } from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import {
  type ActionItem,
  getActions,
  updateActionStatus,
} from '@/services/insight';
import { useShell } from '@/shell/context';

export default function ReviewsPage() {
  const intl = useIntl();
  const shell = useShell();
  const token = shell.getToken();
  const [items, setItems] = useState<ActionItem[]>([]);
  const [failed, setFailed] = useState(false);
  const t = (id: string) => intl.formatMessage({ id });

  const load = () => {
    if (!token) return;
    getActions(token)
      .then(setItems)
      .catch(() => setFailed(true));
  };

  useEffect(() => {
    load();
  }, [token]);

  const review = async (id: number, status: string) => {
    if (!token) return;
    try {
      await updateActionStatus(token, id, status);
      load();
    } catch {
      setFailed(true);
    }
  };

  const pending = items.filter((item) => item.status === 'PENDING_REVIEW');
  const closed = items.filter((item) => item.status === 'CLOSED');

  const table = (data: ActionItem[], actionable = false) => (
    <Table
      size="small"
      rowKey="id"
      pagination={false}
      dataSource={data}
      locale={{ emptyText: t('pages.reviews.empty') }}
      columns={[
        { title: t('pages.actions.title'), dataIndex: 'title' },
        { title: t('pages.actions.owner'), dataIndex: 'owner', width: 120 },
        { title: t('pages.actions.dueDate'), dataIndex: 'dueDate', width: 130 },
        {
          title: t('common.status'),
          dataIndex: 'status',
          width: 140,
          render: (value: string) => <Tag color="gold">{value}</Tag>,
        },
        {
          title: t('pages.actions.measure'),
          dataIndex: 'verification',
          render: (value: string | null, row) => value ?? row.measure ?? '-',
        },
        ...(actionable
          ? [
              {
                title: '',
                width: 150,
                render: (_: unknown, row: ActionItem) => (
                  <Space size={0}>
                    <Button
                      type="link"
                      size="small"
                      onClick={() => void review(row.id, 'CLOSED')}
                    >
                      {t('pages.reviews.approve')}
                    </Button>
                    <Button
                      type="link"
                      size="small"
                      onClick={() => void review(row.id, 'REOPENED')}
                    >
                      {t('pages.reviews.reopen')}
                    </Button>
                  </Space>
                ),
              },
            ]
          : []),
      ]}
    />
  );

  return (
    <PageShell
      title={t('menu.reviews')}
      description={t('pages.reviews.description')}
    >
      {failed ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 12 }}
          title={t('common.loadFailed')}
        />
      ) : null}
      <Alert
        type="info"
        showIcon
        style={{ marginBottom: 12 }}
        title={t('pages.reviews.hint')}
      />
      <Space orientation="vertical" size={16} style={{ width: '100%' }}>
        <Card size="small" title={t('pages.reviews.pending')}>
          {table(pending, true)}
        </Card>
        <Card size="small" title={t('pages.reviews.closed')}>
          {table(closed)}
        </Card>
      </Space>
    </PageShell>
  );
}
