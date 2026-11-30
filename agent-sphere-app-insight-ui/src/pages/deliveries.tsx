import { useIntl, useNavigate } from '@umijs/max';
import { Alert, Button, Card, Descriptions, Input, Space, Table } from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import { type DeliveryItem, getDeliveries } from '@/services/insight';
import { useShell } from '@/shell/context';

export default function DeliveriesPage() {
  const intl = useIntl();
  const navigate = useNavigate();
  const shell = useShell();
  const token = shell.getToken();
  const [items, setItems] = useState<DeliveryItem[]>([]);
  const [keyword, setKeyword] = useState('');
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

  const filtered = items.filter((item) =>
    keyword ? item.objectKey.includes(keyword) : true,
  );
  const totalLines = items.reduce((sum, item) => sum + item.lineCount, 0);
  const totalDelivered = items.reduce((sum, item) => sum + item.delivered, 0);
  const totalOnTime = items.reduce((sum, item) => sum + item.onTime, 0);
  const onTimeRate = totalDelivered > 0 ? totalOnTime / totalDelivered : null;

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
        <Space orientation="vertical" size={16} style={{ width: '100%' }}>
          <Card size="small">
            <Descriptions size="small" column={4}>
              <Descriptions.Item label={t('pages.deliveries.objects')}>
                {items.length}
              </Descriptions.Item>
              <Descriptions.Item label={t('pages.deliveries.lineCount')}>
                {totalLines}
              </Descriptions.Item>
              <Descriptions.Item label={t('pages.deliveries.delivered')}>
                {totalDelivered}
              </Descriptions.Item>
              <Descriptions.Item label={t('pages.deliveries.rate')}>
                {onTimeRate === null
                  ? '-'
                  : `${(onTimeRate * 100).toFixed(2)}%`}
              </Descriptions.Item>
            </Descriptions>
          </Card>
          <Space style={{ marginBottom: 8 }}>
            <Input
              value={keyword}
              onChange={(event) => setKeyword(event.target.value)}
              placeholder={t('pages.deliveries.search')}
              style={{ width: 280 }}
              allowClear
            />
          </Space>
          <Card size="small">
            <Table
              size="small"
              rowKey="objectKey"
              pagination={false}
              dataSource={filtered}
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
                  sorter: (left: DeliveryItem, right: DeliveryItem) =>
                    (left.onTimeRate ?? 1) - (right.onTimeRate ?? 1),
                  render: (value: number | null) =>
                    value === null ? '-' : `${(value * 100).toFixed(2)}%`,
                },
                {
                  title: '',
                  width: 100,
                  render: (_, row) => (
                    <Button
                      type="link"
                      size="small"
                      onClick={() => {
                        localStorage.setItem(
                          'insight.traceKeyword',
                          row.objectKey,
                        );
                        navigate('/trace');
                      }}
                    >
                      {t('pages.deliveries.trace')}
                    </Button>
                  ),
                },
              ]}
            />
          </Card>
        </Space>
      )}
    </PageShell>
  );
}
