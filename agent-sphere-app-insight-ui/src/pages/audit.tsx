import { useIntl } from '@umijs/max';
import type { TableColumnsType } from 'antd';
import { Alert, Card, Table } from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import { type AuditItem, getAudit } from '@/services/insight';
import { useShell } from '@/shell/context';

export default function AuditPage() {
  const intl = useIntl();
  const shell = useShell();
  const token = shell.getToken();
  const [items, setItems] = useState<AuditItem[]>([]);
  const [failed, setFailed] = useState(false);
  const t = (id: string) => intl.formatMessage({ id });

  useEffect(() => {
    if (!token) return;
    let active = true;
    getAudit(token)
      .then((data) => {
        if (active) setItems(data);
      })
      .catch(() => {
        if (active) setFailed(true);
      });
    return () => {
      active = false;
    };
  }, [token]);

  const columns: TableColumnsType<AuditItem> = [
    { title: t('pages.audit.action'), dataIndex: 'action', width: 180 },
    { title: t('pages.audit.object'), dataIndex: 'objectType', width: 160 },
    { title: t('pages.audit.objectId'), dataIndex: 'objectId', width: 100 },
    { title: t('pages.audit.detail'), dataIndex: 'detail', ellipsis: true },
    { title: t('pages.audit.user'), dataIndex: 'username', width: 140 },
    { title: t('pages.audit.createdAt'), dataIndex: 'createdAt', width: 200 },
  ];

  return (
    <PageShell
      title={t('pages.audit.title')}
      description={t('pages.audit.description')}
    >
      {failed ? (
        <Alert type="warning" showIcon title={t('pages.audit.failed')} />
      ) : null}
      <Card size="small">
        <Table
          size="small"
          rowKey="id"
          columns={columns}
          dataSource={items}
          pagination={false}
          locale={{ emptyText: t('pages.audit.empty') }}
        />
      </Card>
    </PageShell>
  );
}
