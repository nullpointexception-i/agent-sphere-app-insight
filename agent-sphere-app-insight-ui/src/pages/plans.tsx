import { useIntl } from '@umijs/max';
import { Alert, Card, Table, Tag } from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import { type ActionItem, getActions } from '@/services/insight';
import { useShell } from '@/shell/context';

export default function PlansPage() {
  const intl = useIntl();
  const shell = useShell();
  const token = shell.getToken();
  const [items, setItems] = useState<ActionItem[]>([]);
  const [failed, setFailed] = useState(false);
  const t = (id: string) => intl.formatMessage({ id });

  useEffect(() => {
    if (!token) return;
    getActions(token)
      .then((data) =>
        setItems(
          data.filter((item) =>
            ['OPEN', 'IN_PROGRESS', 'REOPENED'].includes(item.status),
          ),
        ),
      )
      .catch(() => setFailed(true));
  }, [token]);

  return (
    <PageShell
      title={t('menu.plans')}
      description={t('pages.plans.description')}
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
        title={t('pages.plans.hint')}
      />
      <Card size="small" title={t('pages.plans.openActions')}>
        <Table
          size="small"
          rowKey="id"
          pagination={false}
          dataSource={items}
          locale={{ emptyText: t('pages.plans.empty') }}
          columns={[
            { title: t('pages.actions.title'), dataIndex: 'title' },
            { title: t('pages.actions.owner'), dataIndex: 'owner', width: 120 },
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
            { title: t('pages.actions.measure'), dataIndex: 'measure' },
          ]}
        />
      </Card>
    </PageShell>
  );
}
