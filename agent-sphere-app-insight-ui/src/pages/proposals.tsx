import { useIntl, useNavigate } from '@umijs/max';
import { Alert, Button, Card, Descriptions, Space, Table } from 'antd';
import { useEffect, useState } from 'react';
import { PageShell } from '@/components/PageShell';
import { getScenarios, type ScenarioItem } from '@/services/insight';
import { useShell } from '@/shell/context';

export default function ProposalsPage() {
  const intl = useIntl();
  const navigate = useNavigate();
  const shell = useShell();
  const token = shell.getToken();
  const [items, setItems] = useState<ScenarioItem[]>([]);
  const [failed, setFailed] = useState(false);
  const t = (id: string) => intl.formatMessage({ id });

  useEffect(() => {
    if (!token) return;
    getScenarios(token)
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
      <Space style={{ marginBottom: 12 }}>
        <Button onClick={() => navigate('/scenarios')}>
          {t('menu.scenarios')}
        </Button>
      </Space>
      <Card size="small">
        <Table
          size="small"
          rowKey="id"
          pagination={false}
          dataSource={items}
          locale={{ emptyText: t('pages.proposals.empty') }}
          expandable={{
            expandedRowRender: (row) => (
              <Descriptions size="small" column={2}>
                <Descriptions.Item label={t('pages.scenarios.baseRevenue')}>
                  {row.result.baseRevenue.toLocaleString()}
                </Descriptions.Item>
                <Descriptions.Item label={t('pages.scenarios.scenarioRevenue')}>
                  {row.result.scenarioRevenue.toLocaleString()}
                </Descriptions.Item>
                <Descriptions.Item
                  label={t('pages.scenarios.grossProfitDelta')}
                >
                  {row.result.grossProfitDelta.toLocaleString()}
                </Descriptions.Item>
                <Descriptions.Item label={t('pages.scenarios.margin')}>
                  {row.result.scenarioMargin === null
                    ? '-'
                    : `${(row.result.scenarioMargin * 100).toFixed(2)}%`}
                </Descriptions.Item>
              </Descriptions>
            ),
          }}
          columns={[
            { title: t('pages.proposals.source'), dataIndex: 'name' },
            {
              title: t('pages.scenarios.price'),
              dataIndex: ['assumptions', 'priceChangePct'],
            },
            {
              title: t('pages.scenarios.volume'),
              dataIndex: ['assumptions', 'volumeChangePct'],
            },
            {
              title: t('pages.scenarios.cost'),
              dataIndex: ['assumptions', 'costChangePct'],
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
