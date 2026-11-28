import { useIntl } from '@umijs/max';
import { Alert, Card, Space, Table, Tag } from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import { type ActionItem, getActions } from '@/services/insight';
import { useShell } from '@/shell/context';

export default function ReviewsPage() {
  const intl = useIntl();
  const shell = useShell();
  const token = shell.getToken();
  const [items, setItems] = useState<ActionItem[]>([]);
  const [failed, setFailed] = useState(false);
  const t = (id: string) => intl.formatMessage({ id });

  useEffect(() => {
    if (!token) return;
    getActions(token)
      .then(setItems)
      .catch(() => setFailed(true));
  }, [token]);

  const pending = items.filter((item) => item.status === 'PENDING_REVIEW');
  const closed = items.filter((item) => item.status === 'CLOSED');

  const table = (data: ActionItem[]) => (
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
          {table(pending)}
        </Card>
        <Card size="small" title={t('pages.reviews.closed')}>
          {table(closed)}
        </Card>
      </Space>
    </PageShell>
  );
}
