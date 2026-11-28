import { useIntl } from '@umijs/max';
import { Alert, Card, Table } from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import { type DeliveryItem, getDeliveries } from '@/services/insight';
import { useShell } from '@/shell/context';

export default function DeliveriesPage() {
  const intl = useIntl();
  const shell = useShell();
  const token = shell.getToken();
  const [items, setItems] = useState<DeliveryItem[]>([]);
  const [failed, setFailed] = useState(false);
  const t = (id: string) => intl.formatMessage({ id });
  const raw = localStorage.getItem('insight.datasetVersionId');
  const datasetVersionId = raw ? Number(raw) : 0;

  useEffect(() => {
    if (!token || !datasetVersionId) return;
    let active = true;
    getDeliveries(token, datasetVersionId)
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
      title={t('menu.deliveries')}
      description={t('pages.deliveries.description')}
    >
      {failed ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 12 }}
          title={t('pages.deliveries.failed')}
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
            locale={{ emptyText: t('pages.deliveries.empty') }}
            columns={[
              { title: t('pages.deliveries.object'), dataIndex: 'objectKey' },
              {
                title: t('pages.deliveries.lineCount'),
                dataIndex: 'lineCount',
                width: 110,
              },
              {
                title: t('pages.deliveries.delivered'),
                dataIndex: 'delivered',
              },
              { title: t('pages.deliveries.onTime'), dataIndex: 'onTime' },
              {
                title: t('pages.deliveries.rate'),
                dataIndex: 'onTimeRate',
                width: 130,
                render: (value: number | null) =>
                  value === null ? '-' : `${(value * 100).toFixed(2)}%`,
              },
            ]}
          />
        </Card>
      )}
    </PageShell>
  );
}
