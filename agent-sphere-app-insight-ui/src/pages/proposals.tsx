import { useIntl } from '@umijs/max';
import { Alert, Card, Table, Tag } from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import { getProposals, type ProposalItem } from '@/services/insight';
import { useShell } from '@/shell/context';

export default function ProposalsPage() {
  const intl = useIntl();
  const shell = useShell();
  const token = shell.getToken();
  const [items, setItems] = useState<ProposalItem[]>([]);
  const [failed, setFailed] = useState(false);
  const t = (id: string) => intl.formatMessage({ id });

  useEffect(() => {
    if (!token) return;
    getProposals(token)
      .then(setItems)
      .catch(() => setFailed(true));
  }, [token]);

  return (
    <PageShell
      title={t('menu.proposals')}
      description={t('pages.proposals.description')}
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
          locale={{ emptyText: t('pages.proposals.empty') }}
          columns={[
            { title: t('pages.proposals.source'), dataIndex: 'title' },
            { title: t('pages.actions.owner'), dataIndex: 'owner', width: 120 },
            {
              title: t('common.status'),
              dataIndex: 'status',
              width: 120,
              render: (value: string) => <Tag>{value}</Tag>,
            },
            {
              title: t('pages.actions.dueDate'),
              dataIndex: 'dueDate',
              width: 130,
            },
            {
              title: t('common.createdAt'),
              dataIndex: 'createdAt',
              width: 180,
            },
          ]}
        />
      </Card>
    </PageShell>
  );
}
