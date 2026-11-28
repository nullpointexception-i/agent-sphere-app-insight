import { useIntl } from '@umijs/max';
import { Alert, Card, Table } from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import { type CashflowItem, getCashflow } from '@/services/insight';
import { useShell } from '@/shell/context';

const MONEY = (value: number | null | undefined) =>
  value === null || value === undefined ? '-' : value.toLocaleString();

export default function CashflowPage() {
  const intl = useIntl();
  const shell = useShell();
  const token = shell.getToken();
  const [items, setItems] = useState<CashflowItem[]>([]);
  const [failed, setFailed] = useState(false);
  const t = (id: string) => intl.formatMessage({ id });
  const raw = localStorage.getItem('insight.datasetVersionId');
  const datasetVersionId = raw ? Number(raw) : 0;

  useEffect(() => {
    if (!token || !datasetVersionId) return;
    let active = true;
    getCashflow(token, datasetVersionId)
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
      title={t('menu.cashflow')}
      description={t('pages.cashflow.description')}
    >
      {failed ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 12 }}
          title={t('pages.cashflow.failed')}
        />
      ) : null}
      {!datasetVersionId ? (
        <Alert type="info" showIcon title={t('common.noDataset')} />
      ) : (
        <Card size="small">
          <Table
            size="small"
            rowKey="objectKey"
            pagination={false}
            dataSource={items}
            locale={{ emptyText: t('pages.cashflow.empty') }}
            columns={[
              { title: t('pages.cashflow.object'), dataIndex: 'objectKey' },
              {
                title: t('pages.cashflow.receivable'),
                dataIndex: 'receivable',
                render: MONEY,
              },
              {
                title: t('pages.cashflow.current'),
                dataIndex: 'current',
                render: MONEY,
              },
              {
                title: t('pages.cashflow.days1To30'),
                dataIndex: 'days1To30',
                render: MONEY,
              },
              {
                title: t('pages.cashflow.days31To60'),
                dataIndex: 'days31To60',
                render: MONEY,
              },
              {
                title: t('pages.cashflow.daysOver60'),
                dataIndex: 'daysOver60',
                render: MONEY,
              },
            ]}
          />
        </Card>
      )}
    </PageShell>
  );
}
