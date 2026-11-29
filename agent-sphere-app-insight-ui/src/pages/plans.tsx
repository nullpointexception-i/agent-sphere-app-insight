import { useIntl } from '@umijs/max';
import { Alert, Card, Table, Tag } from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import { getPlans, type PlanItem } from '@/services/insight';
import { useShell } from '@/shell/context';

export default function PlansPage() {
  const intl = useIntl();
  const shell = useShell();
  const token = shell.getToken();
  const [items, setItems] = useState<PlanItem[]>([]);
  const [failed, setFailed] = useState(false);
  const t = (id: string) => intl.formatMessage({ id });

  useEffect(() => {
    if (!token) return;
    getPlans(token)
      .then(setItems)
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
      <Card size="small">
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
              title: t('pages.plans.period'),
              dataIndex: 'period',
              width: 120,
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
    </PageShell>
  );
}
