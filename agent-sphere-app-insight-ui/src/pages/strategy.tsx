import { useIntl, useNavigate } from '@umijs/max';
import { Alert, Button, Card, Space, Table, Tag } from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import { getStrategy, type StrategyResult } from '@/services/insight';
import { useShell } from '@/shell/context';

export default function StrategyPage() {
  const intl = useIntl();
  const navigate = useNavigate();
  const shell = useShell();
  const token = shell.getToken();
  const [data, setData] = useState<StrategyResult | null>(null);
  const [failed, setFailed] = useState(false);
  const t = (id: string) => intl.formatMessage({ id });
  const raw = localStorage.getItem('insight.datasetVersionId');
  const datasetVersionId = raw ? Number(raw) : 0;

  useEffect(() => {
    if (!token || !datasetVersionId) return;
    let active = true;
    getStrategy(token, datasetVersionId)
      .then((value) => {
        if (active) {
          setData(value);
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
      title={t('menu.strategy')}
      description={t('pages.strategy.description')}
    >
      {failed ? (
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 12 }}
          title={t('pages.strategy.failed')}
        />
      ) : null}
      {!datasetVersionId ? (
        <Alert type="info" showIcon title={t('common.noDataset')} />
      ) : (
        <>
          <Space style={{ marginBottom: 12 }} wrap>
            <Button onClick={() => navigate('/deliveries')}>
              {t('menu.deliveries')}
            </Button>
            <Button onClick={() => navigate('/cashflow')}>
              {t('menu.cashflow')}
            </Button>
            <Button onClick={() => navigate('/proposals')}>
              {t('menu.proposals')}
            </Button>
          </Space>
          <Card size="small">
            <Table
              size="small"
              rowKey={(row) =>
                `${row.code}-${row.objectKey ?? ''}-${row.amount ?? ''}`
              }
              pagination={false}
              dataSource={data?.signals ?? []}
              locale={{ emptyText: t('pages.strategy.empty') }}
              columns={[
                {
                  title: t('pages.strategy.severity'),
                  dataIndex: 'severity',
                  width: 110,
                  render: (value: string) => (
                    <Tag
                      color={
                        value === 'HIGH'
                          ? 'red'
                          : value === 'MEDIUM'
                            ? 'gold'
                            : 'blue'
                      }
                    >
                      {value}
                    </Tag>
                  ),
                },
                {
                  title: t('pages.strategy.code'),
                  dataIndex: 'code',
                  render: (value: string) =>
                    t(`pages.strategy.signal.${value}`),
                },
                {
                  title: t('pages.strategy.object'),
                  dataIndex: 'objectKey',
                  render: (value: string | null) => value ?? '-',
                },
                {
                  title: t('pages.strategy.amount'),
                  dataIndex: 'amount',
                  render: (value: number | null) =>
                    value === null || value === undefined
                      ? '-'
                      : value.toLocaleString(),
                },
              ]}
            />
          </Card>
        </>
      )}
    </PageShell>
  );
}
