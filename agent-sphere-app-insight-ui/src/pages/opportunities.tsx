import { useIntl, useNavigate } from '@umijs/max';
import { Alert, Button, Card, Space, Table, Tag } from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import { type FindingItem, getFindings } from '@/services/insight';
import { useShell } from '@/shell/context';

const DATASET_VERSION_KEY = 'insight.datasetVersionId';

export default function OpportunitiesPage() {
  const intl = useIntl();
  const navigate = useNavigate();
  const shell = useShell();
  const token = shell.getToken();
  const [items, setItems] = useState<FindingItem[]>([]);
  const [failed, setFailed] = useState(false);
  const t = (id: string) => intl.formatMessage({ id });
  const raw = localStorage.getItem(DATASET_VERSION_KEY);
  const datasetVersionId = raw ? Number(raw) : 0;

  useEffect(() => {
    if (!token || !datasetVersionId) return;
    let active = true;
    getFindings(token, datasetVersionId)
      .then((data) => {
        if (active) {
          setItems(data);
          setFailed(false);
        }
      })
      .catch(() => {
        if (active) setFailed(true);
      });
    return () => {
      active = false;
    };
  }, [token, datasetVersionId]);

  return (
    <PageShell
      title={t('menu.opportunities')}
      description={t('pages.opportunities.description')}
    >
      {failed ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 12 }}
          title={t('pages.opportunities.failed')}
        />
      ) : null}
      <Space style={{ marginBottom: 12 }} wrap>
        <Button onClick={() => navigate('/findings')}>
          {t('menu.findings')}
        </Button>
        <Button onClick={() => navigate('/proposals')}>
          {t('menu.proposals')}
        </Button>
        <Button onClick={() => navigate('/plans')}>{t('menu.plans')}</Button>
      </Space>
      <Card size="small">
        <Table
          size="small"
          rowKey={(row) => `${row.ruleId}-${row.objectKey}`}
          dataSource={items}
          pagination={false}
          locale={{ emptyText: t('pages.opportunities.empty') }}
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
    </PageShell>
  );
}
